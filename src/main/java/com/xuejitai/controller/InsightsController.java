package com.xuejitai.controller;

import com.xuejitai.common.*;
import com.xuejitai.algo.AcademicRisk;
import com.xuejitai.config.AuthContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import java.util.*;
import static com.xuejitai.common.ApiResponse.map;

@RestController
@RequestMapping("/api/insights")
public class InsightsController {
    private final JdbcTemplate db;
    public InsightsController(JdbcTemplate db) { this.db=db; }

    private static final String BASE=" from t_grade g join t_batch b on b.id=g.batch_id join t_course c on c.id=b.course_id ";
    private String filter() {
        boolean student="student".equals(AuthContext.role());
        if (!student) Guards.teacher();
        return " where b.status='confirmed' and g.score is not null and "+(student?"g.student_no":"c.teacher_no")+"=? ";
    }

    @GetMapping
    @Transactional(readOnly = true)
    public ApiResponse insights() {
        String user=AuthContext.username(), scope=filter();
        List<Map<String,Object>> trends=db.queryForList(
            "select b.semester_id,count(*) as total,round(avg(g.score*1.0),1) as mean_score,"
            +"sum(case when g.score<60 then 1 else 0 end) as failed"+BASE+scope
            +"group by b.semester_id order by b.semester_id desc",user);
        List<Map<String,Object>> anomalies=Collections.emptyList();
        if (!"student".equals(AuthContext.role())) {
            anomalies=db.queryForList("select b.semester_id,c.name,b.class_name,count(*) as total,"
                +"case when min(g.score)=max(g.score) then '全班同分' else '至少半数不及格' end as reason"
                +BASE+scope+" group by b.id,b.semester_id,c.name,b.class_name having count(*)>=3 and "
                +"(min(g.score)=max(g.score) or 2*sum(case when g.score<60 then 1 else 0 end)>=count(*))",user);
        }
        List<Map<String,Object>> cases = db.queryForList(
            "select concat('',g.id) as gid,concat('',b.id) as bid,b.semester_id,b.class_name,c.code,c.name,"
            +"g.student_no,g.student_name,g.score,h.plan_text,h.feedback,h.outcome"
            +BASE+"left join t_support h on h.grade_id=g.id"+scope
            +"and (g.score<60 or h.grade_id is not null) order by b.semester_id desc,g.score,g.id", user);
        if (!cases.isEmpty()) enrichCases(cases, scope, user);
        return ApiResponse.ok(map("terms",trends,"anomalies",anomalies,"cases",cases));
    }

    // 只汇总当前账号可见的正式成绩。教师不能通过风险指标推断其他教师的成绩。
    // 两次批量查询，不逐个学生查库。保留字符串批次号，避免浏览器丢失 BIGINT 精度。
    private void enrichCases(List<Map<String,Object>> cases, String scope, String user) {
        Map<String,History> histories = new HashMap<>();
        Map<String,List<Map<String,Object>>> byEnrollment = new HashMap<>();
        for (Map<String,Object> item : cases) {
            String no = (String)item.get("student_no");
            histories.computeIfAbsent(no, key -> new History());
            List<Map<String,Object>> records = new ArrayList<>();
            byEnrollment.put(item.get("bid") + ":" + no, records);
            item.put("exams", records);
        }
        List<Map<String,Object>> terms = db.queryForList(
            "select g.student_no,b.semester_id,avg(g.score*1.0) as mean_score,count(*) as total,"
            +"sum(case when g.score<60 then 1 else 0 end) as failed"+BASE+scope
            +"group by g.student_no,b.semester_id order by b.semester_id", user);
        for (Map<String,Object> term : terms) {
            History history = histories.get(term.get("student_no"));
            if (history != null) history.add(term);
        }
        Map<String,Map<String,Object>> assessments = new HashMap<>();
        histories.forEach((no, history) -> assessments.put(no, history.assessment()));
        for (Map<String,Object> item : cases) {
            item.put("assessment", assessments.get(item.get("student_no")));
        }

        // 不跨表比较学号字符串，兼容旧 MySQL 库中不同的字符排序规则。
        boolean student = "student".equals(AuthContext.role());
        List<Map<String,Object>> exams = db.queryForList(
            "select concat('',b.id) as bid,e.student_no,e.kind,e.original_score,e.result_score "
            +"from t_exam e join t_batch b on b.id=e.batch_id join t_course c on c.id=b.course_id "
            +"where b.status='confirmed' and "+(student?"e.student_no":"c.teacher_no")+"=? order by e.kind", user);
        for (Map<String,Object> exam : exams) {
            List<Map<String,Object>> list = byEnrollment.get(exam.get("bid") + ":" + exam.get("student_no"));
            if (list == null) continue;
            list.add(map("kind",exam.get("kind"),"original_score",exam.get("original_score"),
                    "result_score",exam.get("result_score")));
        }
    }

    private static final class History {
        final List<Double> means = new ArrayList<>();
        int total, failed;

        void add(Map<String,Object> term) {
            means.add(((Number)term.get("mean_score")).doubleValue());
            total += ((Number)term.get("total")).intValue();
            failed += ((Number)term.get("failed")).intValue();
        }

        Map<String,Object> assessment() {
            Map<String,Object> result = AcademicRisk.assess(means, failed, total);
            result.put("termCount", means.size());
            result.put("total", total);
            result.put("failed", failed);
            return result;
        }
    }

    @PostMapping("/{id}")
    @Transactional
    public ApiResponse follow(@PathVariable long id, @RequestBody Map<String,String> body) {
        String note=Objects.toString(body.get("note"),"").trim(), action=body.get("action");
        if (note.isEmpty() || note.length()>300) throw ApiException.badRequest("请填写 1 至 300 字");
        List<Integer> scores=db.queryForList("select g.score"+BASE+filter()+"and g.id=? for update",
            Integer.class,AuthContext.username(),id);
        if (scores.isEmpty()) throw ApiException.notFound("未找到可见成绩");
        int affected;
        if ("plan".equals(action)) {
            Guards.teacher();
            if (scores.get(0)>=60) throw ApiException.badRequest("成绩未触发预警");
            if (db.queryForObject("select count(*) from t_support where grade_id=?",Integer.class,id)>0)
                throw ApiException.conflict("EXISTS","已有帮扶方案");
            affected=db.update("insert into t_support(grade_id,plan_text) values(?,?)",id,note);
        } else if ("reply".equals(action)) {
            Guards.student();
            affected=db.update("update t_support set feedback=?,updated_at=current_timestamp where grade_id=? and feedback is null",note,id);
        } else if ("close".equals(action)) {
            Guards.teacher();
            affected=db.update("update t_support set outcome=?,updated_at=current_timestamp where grade_id=? and feedback is not null and outcome is null",note,id);
        } else throw ApiException.badRequest("操作无效");
        if (affected!=1) throw ApiException.conflict("STATE","进度已变化，请刷新");
        return ApiResponse.ok(map("saved",true));
    }
}

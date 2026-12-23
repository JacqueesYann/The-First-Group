package com.xuejitai.controller;

import com.xuejitai.common.*;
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
    public ApiResponse insights() {
        String user=AuthContext.username(), scope=filter();
        List<Map<String,Object>> trends=db.queryForList(
            "select b.semester_id,count(*) as total,round(avg(g.score*1.0),1) as mean_score,"
            +"sum(case when g.score<60 then 1 else 0 end) as failed"+BASE+scope
            +"group by b.semester_id order by b.semester_id desc",user);
        List<Map<String,Object>> anomalies=Collections.emptyList();
        List<Map<String,Object>> comparisons=Collections.emptyList();
        if (!"student".equals(AuthContext.role())) {
            comparisons = compareBatches(user);
            anomalies=db.queryForList("select b.semester_id,c.name,b.class_name,count(*) as total,"
                +"case when min(g.score)=max(g.score) then '全班同分' else '至少半数不及格' end as reason"
                +BASE+scope+" group by b.id,b.semester_id,c.name,b.class_name having count(*)>=3 and "
                +"(min(g.score)=max(g.score) or 2*sum(case when g.score<60 then 1 else 0 end)>=count(*))",user);
        }
        return ApiResponse.ok(map("terms",trends,"anomalies",anomalies,"comparisons",comparisons,"cases",db.queryForList(
            "select concat('',g.id) as gid,b.semester_id,c.name,g.student_no,g.score,h.plan_text,h.feedback,h.outcome"
            +BASE+"left join t_support h on h.grade_id=g.id"+scope
            +"and (g.score<60 or h.grade_id is not null) order by b.semester_id desc,g.score",user)));
    }

    // 同一教师、同一课程、同一学期。用其他批次的总分和人数计算加权参照，排除本批次。
    private List<Map<String,Object>> compareBatches(String user) {
        List<Map<String,Object>> batches = db.queryForList(
                "select b.course_id,b.semester_id,c.code,c.name,b.class_name,concat('',b.id) as batch_ref," +
                "count(*) as total,sum(g.score) as points" + BASE + filter() +
                "group by b.course_id,b.semester_id,c.code,c.name,b.class_name,b.id " +
                "having count(*)>=5 order by b.semester_id desc,c.code,b.id", user);
        Map<String,IntSummaryStatistics> groups = new HashMap<>();
        Map<String,Long> sums = new HashMap<>();
        for (Map<String,Object> row : batches) {
            String key = row.get("course_id") + "/" + row.get("semester_id");
            groups.computeIfAbsent(key, k -> new IntSummaryStatistics()).accept(((Number)row.get("total")).intValue());
            sums.merge(key, ((Number)row.get("points")).longValue(), Long::sum);
        }
        List<Map<String,Object>> results = new ArrayList<>();
        for (Map<String,Object> row : batches) {
            String key = row.get("course_id") + "/" + row.get("semester_id");
            long count = ((Number)row.get("total")).longValue();
            long others = groups.get(key).getSum() - count;
            if (others == 0) continue;
            long points = ((Number)row.remove("points")).longValue();
            double mean = (double)points / count;
            double reference = (double)(sums.get(key) - points) / others;
            row.remove("course_id");
            row.put("mean", Math.round(mean * 10) / 10.0);
            row.put("reference", Math.round(reference * 10) / 10.0);
            row.put("peers", others);
            row.put("difference", Math.round((mean - reference) * 10) / 10.0);
            row.put("flagged", Math.abs(mean - reference) >= 15);
            results.add(row);
        }
        return results;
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

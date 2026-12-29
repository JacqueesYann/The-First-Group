package com.xuejitai.controller;

import com.xuejitai.common.*;
import com.xuejitai.config.AuthContext;
import com.xuejitai.mapper.GradeMapper;
import com.xuejitai.entity.Grade;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import java.util.*;
import static com.xuejitai.common.ApiResponse.map;

@RestController
@RequestMapping("/api/registration")
public class RegistrationController {
    private final JdbcTemplate db;
    private final GradeMapper grades;
    public RegistrationController(JdbcTemplate db,GradeMapper grades) {
        this.db=db;
        this.grades=grades;
    }

    @GetMapping
    public ApiResponse list() {
        String user=AuthContext.username();
        boolean student="student".equals(AuthContext.role());
        if (!student) Guards.teacher();
        String base=" from t_batch b join t_course c on c.id=b.course_id ";
        return ApiResponse.ok(map("courses",db.queryForList(
            "select concat('',b.id) as bid,c.name,b.class_name,b.semester_id,o.capacity,"
            +"(select count(*) from t_grade where batch_id=b.id) as used_count,"
            +"(select count(*) from t_grade where batch_id=b.id and student_no=?) as joined_count,"
            +"(select count(*) from t_elective e join t_grade g on e.grade_id=g.id where e.batch_id=b.id and e.student_no=? and g.score is null and (g.remark is null or g.remark='')) as removable"
            +base+"left join t_offering o on o.batch_id=b.id where b.status<>'confirmed' and "
            +(student ? "o.capacity>0 and exists(select 1 from t_student where student_no=? and class_id=b.class_id and status='enrolled')" : "c.teacher_no=?"),user,user,user),
            "failures",db.queryForList("select concat('',b.id) as bid,c.name,g.student_no,g.score,b.semester_id"+base+
            "join t_grade g on g.batch_id=b.id where b.status='confirmed' and g.score<60 and "+(student?"g.student_no":"c.teacher_no")+"=?",user),
            "exams",db.queryForList("select concat('',b.id) as bid,c.name,e.kind,e.student_no,e.original_score,e.result_score"+base+
            "join t_exam e on e.batch_id=b.id where "+(student?"e.student_no":"c.teacher_no")+"=?",user)));
    }

    private int count(long id) {
        return db.queryForObject("select count(*) from t_grade where batch_id=?",Integer.class,id);
    }

    @PostMapping("/{id}")
    @Transactional
    public ApiResponse change(@PathVariable long id,@RequestBody Map<String,String> body) {
        String user=AuthContext.username(), op=body.get("op");
        List<Map<String,Object>> rows=db.queryForList("select b.*,c.teacher_no from t_batch b join t_course c on b.course_id=c.id where b.id=? for update",id);
        if (rows.isEmpty()) throw ApiException.notFound("无此批次");
        Map<String,Object> batch=rows.get(0);
        boolean confirmed="confirmed".equals(batch.get("status"));
        if ("capacity".equals(op) || "result".equals(op)) {
            Guards.teacher();
            if (!user.equals(batch.get("teacher_no"))) throw ApiException.notFound("无此批次");
            String raw=body.get("value");
            if (raw==null || !raw.matches("[0-9]{1,4}")) throw ApiException.badRequest("请输入有效整数");
            int value=Integer.parseInt(raw);
            if ("capacity".equals(op)) {
                if (confirmed || (value>0 && value<count(id))) throw ApiException.badRequest("容量不能小于现有人数");
                db.update("insert into t_offering(batch_id,capacity) values(?,?) on duplicate key update capacity=values(capacity)",id,value);
            } else if (!confirmed || value>100 || db.update("update t_exam set result_score=? where batch_id=? and student_no=? and kind=? and result_score is null",
                    value,id,body.get("no"),body.get("kind"))!=1) throw ApiException.badRequest("请检查补考记录和分值");
        } else {
            Guards.student();
            if ("makeup".equals(op) || "retake".equals(op)) {
                if (!confirmed || db.update("insert into t_exam(batch_id,student_no,kind,original_score) select batch_id,student_no,?,score from t_grade where batch_id=? and student_no=? and score<60 and not exists (select 1 from t_exam where batch_id=? and student_no=? and kind=?)",
                        op,id,user,id,user,op)!=1) throw ApiException.badRequest("已报名或不符合条件");
            } else {
                if (confirmed) throw ApiException.badRequest("成绩已发布");
                if ("join".equals(op)) {
                    List<String> names=db.queryForList("select name from t_student where student_no=? and class_id=? and status='enrolled'",String.class,user,batch.get("class_id"));
                    List<Integer> seats=db.queryForList("select capacity from t_offering where batch_id=?",Integer.class,id);
                    if (names.isEmpty() || seats.isEmpty() || seats.get(0)<=count(id)
                            || db.queryForObject("select count(*) from t_grade where batch_id=? and student_no=?",Integer.class,id,user)>0)
                        throw ApiException.conflict("UNAVAILABLE","不可选、名额已满或已选课");
                    Grade g=new Grade();
                    g.setBatchId(id);
                    g.setStudentName(names.get(0));
                    g.setStudentNo(user);
                    grades.insert(g);
                    db.update("delete from t_elective where batch_id=? and student_no=?",id,user);
                    db.update("insert into t_elective values(?,?,?)",id,user,g.getId());
                } else if ("drop".equals(op)) {
                    if (db.update("delete from t_grade where batch_id=? and student_no=? and score is null and (remark is null or remark='') and id in (select grade_id from t_elective where batch_id=? and student_no=?)",id,user,id,user)!=1)
                        throw ApiException.badRequest("只能退出自己选修且未录入成绩和备注的课程");
                    db.update("delete from t_elective where batch_id=? and student_no=?",id,user);
                } else throw ApiException.badRequest("操作无效");
                db.update("update t_batch set version=version+1,status=? where id=?",count(id)==0?"empty":"draft",id);
            }
        }
        return ApiResponse.ok(map("saved",true));
    }
}

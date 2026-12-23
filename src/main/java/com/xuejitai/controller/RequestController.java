package com.xuejitai.controller;

import com.xuejitai.common.*;
import com.xuejitai.config.AuthContext;
import com.xuejitai.service.*;
import com.xuejitai.dto.EnrollmentRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import java.util.*;
import static com.xuejitai.common.ApiResponse.map;

@RestController
@RequestMapping("/api/requests")
public class RequestController {
    private final JdbcTemplate db;
    private final ClassService classes;
    private final GradeReviewService reviews;
    public RequestController(JdbcTemplate db, ClassService classes, GradeReviewService reviews) {
        this.db=db;
        this.classes=classes;
        this.reviews=reviews;
    }

    private boolean student() { return "student".equals(AuthContext.role()); }
    private String user() { return AuthContext.username(); }

    @GetMapping
    public ApiResponse list() {
        String scope = Guards.isAdmin() ? "(handler=? or kind<>'review')" : "handler=?";
        List<Map<String,Object>> records = db.queryForList(
            "select r.*,concat('',r.batch_id) as batch_ref from t_request r where applicant=? or "+scope+" order by created_at desc",
            user(),user());
        if (Guards.isAdmin()) {
            for (Map<String,Object> r:records) {
                if ("correction".equals(r.get("kind"))) {
                    r.put("correction", db.queryForMap("select student_no,student_name,score_before,new_score,semester_id,klass_name " +
                            "from t_grade_review where id=?", Long.valueOf(r.get("id").toString().substring(1))));
                }
                if ("publish".equals(r.get("kind")) && "pending".equals(r.get("state")))
                    r.put("preview",db.queryForList("select g.student_no,g.score from t_grade g join t_batch b on b.id=g.batch_id where g.batch_id=? and b.version=? order by g.student_no",
                        r.get("batch_id"),r.get("revision")));
            }
        }
        String filter = student() ? "join t_grade g on g.batch_id=b.id where g.student_no=? and b.status='confirmed'"
            : "where c.teacher_no=? and b.status='draft'";
        return ApiResponse.ok(map("admin",Guards.isAdmin(),"records",records,"options",db.queryForList(
            "select concat('',b.id) as id,c.name,b.class_name,b.semester_id from t_batch b join t_course c on c.id=b.course_id "+filter,user())));
    }

    private String text(Map<String,String> body,String field) {
        String value=Objects.toString(body.get(field),"").trim();
        if (value.isEmpty() || value.length()>300) throw ApiException.badRequest("请填写 1 至 300 字说明");
        return value;
    }

    @PostMapping
    @Transactional
    public ApiResponse submit(@RequestBody Map<String,String> body) {
        String kind=text(body,"kind"), reason=text(body,"reason"), subject, handler=null;
        Long batch=null;
        Integer version=null;
        if ("suspended".equals(kind) || "enrolled".equals(kind)) {
            Guards.student();
            subject="suspended".equals(kind) ? "休学" : "复学";
            String status=db.queryForObject("select status from t_student where student_no=?",String.class,user());
            if (!("suspended".equals(kind)?"enrolled":"suspended").equals(status))
                throw ApiException.badRequest("当前学籍不适用");
        } else {
            if ("review".equals(kind)) {
                Guards.student();
                Map<String,Object> review = reviews.submit(user(), text(body,"batch"), reason);
                return ApiResponse.ok(map("id","R" + review.get("id")));
            }
            if (!"publish".equals(kind)) throw ApiException.badRequest("申请类型无效");
            Guards.teacher();
            String filter="b.status='draft' and c.teacher_no=?";
            List<Map<String,Object>> rows=db.queryForList(
                "select c.teacher_no,c.name,b.id,b.version from t_batch b join t_course c on c.id=b.course_id where b.id=? and "+filter,
                text(body,"batch"),user());
            if (rows.isEmpty()) throw ApiException.notFound("无可申请的批次");
            Map<String,Object> row=rows.get(0);
            batch=((Number)row.get("id")).longValue();
            if (Guards.isAdmin()) throw ApiException.badRequest("请由授课教师发起送审");
            Integer locked=db.queryForObject("select version from t_batch where id=? for update",Integer.class,batch);
            if (!locked.equals(row.get("version"))) throw ApiException.conflict("STALE","请刷新批次");
            version=((Number)row.get("version")).intValue();
            subject=row.get("name").toString();
        }
        String id=UUID.randomUUID().toString();
        try {
            db.update("insert into t_request(id,kind,applicant,handler,batch_id,revision,subject,reason,state,pending_key) values(?,?,?,?,?,?,?,?,'pending',?)",
                id,kind,user(),handler,batch,version,subject,reason,kind+":"+user()+":"+batch);
        } catch (org.springframework.dao.DuplicateKeyException e) {
            throw ApiException.conflict("PENDING","请勿重复申请");
        }
        return ApiResponse.ok(map("id",id));
    }

    @PostMapping("/{id}/decision")
    @Transactional
    public ApiResponse decide(@PathVariable String id,@RequestBody Map<String,String> body) {
        String answer=text(body,"answer"), state=text(body,"state");
        if (!Arrays.asList("approved","rejected").contains(state)) throw ApiException.badRequest("审核结果无效");
        List<Map<String,Object>> rows=db.queryForList("select * from t_request where id=? for update",id);
        if (rows.isEmpty()) throw ApiException.notFound("申请不存在");
        Map<String,Object> r=rows.get(0);
        String kind=r.get("kind").toString(), applicant=r.get("applicant").toString();
        if ("review".equals(kind)) {
            Guards.teacher();
            if (!user().equals(r.get("handler"))) throw ApiException.notFound("申请不存在");
        } else Guards.admin();
        if (applicant.equals(user())) throw ApiException.forbidden("FORBIDDEN","不可审批本人提交的申请");
        if (!"pending".equals(r.get("state"))) throw ApiException.conflict("CLOSED","已处理");
        boolean approve = "approved".equals(state);
        if ("correction".equals(kind)) {
            reviews.finishCorrection(id, applicant, ((Number)r.get("revision")).intValue(), approve, answer);
        } else if ("review".equals(kind)) {
            if (id.startsWith("R") || approve) {
                com.xuejitai.dto.ReviewDecisionRequest decision = new com.xuejitai.dto.ReviewDecisionRequest();
                decision.setReply(answer);
                if (approve) {
                    String score = text(body, "newScore");
                    if (!score.matches("[0-9]{1,3}")) throw ApiException.badRequest("请输入整数成绩");
                    decision.setNewScore(new java.math.BigDecimal(score));
                }
                Long reviewId;
                if (id.startsWith("R")) {
                    reviewId = Long.valueOf(id.substring(1));
                } else {
                    Integer current = db.queryForObject("select version from t_batch where id=? for update",
                            Integer.class, r.get("batch_id"));
                    if (!current.equals(r.get("revision"))) throw ApiException.conflict("STALE","批次已变化");
                    String reason = r.get("reason").toString();
                    if (reason.length() < 5) reason = "历史复核：" + reason;
                    reviewId = Long.valueOf(reviews.submit(applicant,r.get("batch_id").toString(),reason).get("id").toString());
                }
                reviews.decide(user(),reviewId,approve,decision);
                if (id.startsWith("R")) return ApiResponse.ok(map("state",approve ? "proposed" : "rejected"));
                if (approve) answer = "已转入更正审核";
            }
        } else if (approve) {
            if (r.get("batch_id")==null) {
                EnrollmentRequest change=new EnrollmentRequest();
                change.setReason(answer);
                change.setStatus(kind);
                classes.updateEnrollment(applicant,change);
            } else {
                Map<String,Object> current=db.queryForMap("select c.code,b.version,c.teacher_no from t_batch b join t_course c on c.id=b.course_id where b.id=? for update",r.get("batch_id"));
                if (!current.get("version").equals(r.get("revision")) ||
                        !current.get("teacher_no").equals(applicant))
                    throw ApiException.conflict("STALE","批次已变化，请驳回后重新申请");
            }
        }
        db.update("update t_request set state=?,answer=?,handler=?,handled_at=current_timestamp,pending_key=null where id=?",state,answer,user(),id);
        return ApiResponse.ok(map("state",state));
    }
}

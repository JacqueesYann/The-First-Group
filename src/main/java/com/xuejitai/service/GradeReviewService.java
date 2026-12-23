package com.xuejitai.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.xuejitai.common.ApiException;
import com.xuejitai.common.ApiResponse;
import com.xuejitai.common.ScoreUtil;
import com.xuejitai.dto.ReviewDecisionRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import com.xuejitai.entity.Batch;
import com.xuejitai.entity.Course;
import com.xuejitai.entity.Grade;
import com.xuejitai.entity.GradeReview;
import com.xuejitai.entity.User;
import com.xuejitai.mapper.BatchMapper;
import com.xuejitai.mapper.CourseMapper;
import com.xuejitai.mapper.GradeMapper;
import com.xuejitai.mapper.GradeReviewMapper;
import com.xuejitai.mapper.UserMapper;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/** 教师提议更正，管理员审批后原子发布。 */
@Service
public class GradeReviewService {

    private final GradeReviewMapper reviewMapper;
    private final BatchMapper batchMapper;
    private final GradeMapper gradeMapper;
    private final CourseMapper courseMapper;
    private final UserMapper userMapper;
    @org.springframework.beans.factory.annotation.Autowired
    private GradeHistory history;
    private final JdbcTemplate db;
    private final ChangeService changeService;

    public GradeReviewService(GradeReviewMapper reviewMapper, BatchMapper batchMapper, GradeMapper gradeMapper,
                              CourseMapper courseMapper, UserMapper userMapper, JdbcTemplate db,
                              ChangeService changeService) {
        this.reviewMapper = reviewMapper;
        this.batchMapper = batchMapper;
        this.gradeMapper = gradeMapper;
        this.courseMapper = courseMapper;
        this.userMapper = userMapper;
        this.db = db;
        this.changeService = changeService;
    }

    @Transactional
    public Map<String, Object> submit(String studentNo, String batchId, String reason) {
        String text = reason == null ? "" : reason.trim();
        if (text.length() < 5 || text.length() > 300) {
            throw ApiException.badRequest("复核理由需 5–300 个字");
        }
        long id;
        try {
            id = Long.parseLong(batchId == null ? "" : batchId.trim());
        } catch (NumberFormatException ex) {
            throw ApiException.badRequest("批次编号无效");
        }
        Batch batch = batchMapper.selectOne(new QueryWrapper<Batch>().eq("id", id).last("FOR UPDATE"));
        if (batch == null || !"confirmed".equals(batch.getStatus())) {
            throw ApiException.badRequest("REVIEW_NOT_ALLOWED", "只能对已公布的成绩申请复核");
        }
        Grade grade = gradeMapper.selectOne(new QueryWrapper<Grade>()
                .eq("batch_id", id).eq("student_no", studentNo));
        if (grade == null || !com.xuejitai.common.ScoreUtil.isValid(grade.getScore())) {
            throw ApiException.badRequest("REVIEW_NOT_ALLOWED", "该课程没有可复核的已公布成绩");
        }
        Long active = reviewMapper.selectCount(new QueryWrapper<GradeReview>()
                .eq("student_no", studentNo).eq("batch_id", id).in("status", "pending", "approved", "proposed"));
        if (active != null && active > 0) {
            throw ApiException.conflict("REVIEW_EXISTS", "同一门课程已有待处理或已核准的复核申请");
        }
        Course course = courseMapper.selectById(batch.getCourseId());
        if (course == null) {
            throw new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "课程不存在");
        }

        GradeReview row = new GradeReview();
        row.setStudentNo(studentNo);
        row.setStudentName(grade.getStudentName());
        row.setCourseCode(course.getCode());
        row.setCourseName(course.getName());
        row.setBatchId(batch.getId());
        row.setKlassName(batch.getClassName());
        row.setSemesterId(batch.getSemesterId());
        row.setScoreBefore(grade.getScore());
        row.setReason(text);
        row.setStatus("pending");
        row.setCreatedAt(ScoreUtil.now());
        reviewMapper.insert(row);
        db.update("insert into t_request(id,kind,applicant,handler,batch_id,revision,subject,reason,state) " +
                "values(?,'review',?,?,?,?,?,?,'pending')", "R" + row.getId(), studentNo,
                course.getTeacherNo(), id, batch.getVersion(), course.getName(), text);
        changeService.logForCourse(course.getCode(), course.getTeacherNo(),
                course.getCode() + " × " + batch.getClassName(),
                "学生提交成绩复核申请", String.valueOf(grade.getScore()), "待处理",
                text, "sky", "review");
        return view(row);
    }

    public List<Map<String, Object>> mine(String studentNo) {
        List<GradeReview> rows = reviewMapper.selectList(new QueryWrapper<GradeReview>()
                .eq("student_no", studentNo).orderByDesc("created_at"));
        List<Map<String, Object>> result = views(rows);
        for (Map<String, Object> row : result) {
            if (!"completed".equals(row.get("status"))) row.put("newScore", null);
            if ("proposed".equals(row.get("status"))) {
                row.put("reply", null);
            }
        }
        return result;
    }

    public List<Map<String, Object>> teacherList(String username, String status) {
        List<Course> courses = courseMapper.selectList(new QueryWrapper<Course>().eq("teacher_no", username));
        if (courses.isEmpty()) {
            return Collections.emptyList();
        }
        List<String> codes = new ArrayList<String>();
        for (Course course : courses) {
            codes.add(course.getCode());
        }
        QueryWrapper<GradeReview> query = new QueryWrapper<GradeReview>().in("course_code", codes)
                .orderByDesc("created_at");
        if (status != null && !status.trim().isEmpty()) {
            query.eq("status", status.trim());
        }
        return views(reviewMapper.selectList(query));
    }

    @Transactional
    public Map<String, Object> decide(String username, Long id, boolean approve, ReviewDecisionRequest req) {
        if (req == null || req.getReply() == null || req.getReply().trim().length() < 2
                || req.getReply().trim().length() > 300) {
            throw ApiException.badRequest("处理意见需 2–300 个字");
        }
        List<Integer> revisions = db.queryForList("select revision from t_request where id=? for update",
                Integer.class, "R" + id);
        GradeReview review = reviewMapper.selectOne(new QueryWrapper<GradeReview>().eq("id", id).last("FOR UPDATE"));
        if (review == null) {
            throw new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "复核申请不存在");
        }
        Course course = courseMapper.selectOne(new QueryWrapper<Course>().eq("code", review.getCourseCode()));
        if (course == null || !username.equals(course.getTeacherNo())) {
            throw new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "复核申请不存在");
        }
        if (!"pending".equals(review.getStatus())) {
            throw ApiException.badRequest("REVIEW_ALREADY_HANDLED", "该申请已处理，不能重复操作");
        }

        String reply = req.getReply().trim();
        User handler = userMapper.selectOne(new QueryWrapper<User>().eq("username", username));
        String handlerName = handler == null ? username : handler.getDisplayName();
        if (approve) {
            Integer next = req.getNewScore();
            if (next == null || next < 0 || next > 100) {
                throw ApiException.badRequest("NEW_SCORE_INVALID", "请填写 0–100 的核准成绩");
            }
            Batch batch = batchMapper.selectOne(new QueryWrapper<Batch>()
                    .eq("id", review.getBatchId()).last("FOR UPDATE"));
            if (batch == null || !"confirmed".equals(batch.getStatus()) ||
                    !course.getId().equals(batch.getCourseId()) ||
                    (!revisions.isEmpty() && !batch.getVersion().equals(revisions.get(0)))) {
                throw ApiException.conflict("STALE", "原公布版本已变化，请驳回后重新申请");
            }
            Integer current = db.queryForObject("select score from t_grade where batch_id=? and student_no=?",
                    Integer.class, batch.getId(), review.getStudentNo());
            if (!review.getScoreBefore().equals(current)) {
                throw ApiException.conflict("STALE", "原成绩已变化，请重新核对");
            }
            if (next.equals(current)) throw ApiException.badRequest("成绩无变化，请驳回并说明原因");
            db.update("insert into t_request(id,kind,applicant,batch_id,revision,subject,reason,state) " +
                    "values(?,'correction',?,?,?,?,?,'pending')", "C" + id, username, batch.getId(),
                    batch.getVersion(), course.getName(), reply);
            review.setStatus("proposed");
            review.setNewScore(next);
        } else {
            review.setStatus("rejected");
        }
        review.setReply(reply);
        review.setHandler(handlerName);
        review.setHandledAt(ScoreUtil.now());
        reviewMapper.updateById(review);
        db.update("update t_request set state=?, answer=?, handled_at=current_timestamp where id=?",
                review.getStatus(), approve ? "已送交管理员审核" : reply, "R" + id);
        changeService.logForCourse(review.getCourseCode(), course.getTeacherNo(),
                review.getStudentNo() + " " + review.getStudentName(),
                approve ? "提交成绩更正审核" : "驳回成绩复核申请",
                String.valueOf(review.getScoreBefore()),
                approve ? String.valueOf(review.getNewScore()) : "维持原成绩",
                reply, approve ? "mint" : "amber", "review");
        return view(review);
    }

    /** 调用方已锁定审批单并校验管理员身份及自审限制。 */
    @Transactional
    public void finishCorrection(String requestId, String teacher, int version, boolean approve, String answer) {
        Long id = Long.valueOf(requestId.substring(1));
        GradeReview row = reviewMapper.selectOne(new QueryWrapper<GradeReview>().eq("id", id).last("FOR UPDATE"));
        if (row == null || !"proposed".equals(row.getStatus())) {
            throw ApiException.conflict("CLOSED", "更正已处理");
        }
        if (approve) {
            int updated = db.update("update t_batch set version=version+1, confirmed_at=?, saved_at=? " +
                    "where id=? and status='confirmed' and version=? and course_id in " +
                    "(select id from t_course where code=? and teacher_no=?)",
                    ScoreUtil.now(), ScoreUtil.now(), row.getBatchId(), version, row.getCourseCode(), teacher);
            if (updated != 1) throw ApiException.conflict("STALE", "公布版本已变化，请驳回并重新申请");
            history.capture(row.getBatchId(), version);
            if (db.update("update t_grade set score=? where batch_id=? and student_no=? and score=?",
                    row.getNewScore(), row.getBatchId(), row.getStudentNo(), row.getScoreBefore()) != 1) {
                throw ApiException.conflict("STALE", "公布版本或原成绩已变化，请驳回并重新申请");
            }
        } else {
            row.setReply(answer);
            // 保留送审值供管理员审计，学生端仅展示已经发布的结果。
        }
        row.setStatus(approve ? "completed" : "rejected");
        row.setHandledAt(ScoreUtil.now());
        reviewMapper.updateById(row);
        db.update("update t_request set state=?,answer=?,handled_at=current_timestamp where id=?",
                row.getStatus(), answer, "R" + id);
        changeService.logForCourse(row.getCourseCode(), teacher, row.getStudentNo() + " " + row.getStudentName(),
                approve ? "成绩更正已公布" : "管理员驳回更正", String.valueOf(row.getScoreBefore()),
                String.valueOf(approve ? row.getNewScore() : row.getScoreBefore()), answer,
                approve ? "mint" : "amber", "review");
    }

    private List<Map<String, Object>> views(List<GradeReview> rows) {
        List<Map<String, Object>> out = new ArrayList<Map<String, Object>>();
        for (GradeReview row : rows) {
            out.add(view(row));
        }
        return out;
    }

    private Map<String, Object> view(GradeReview row) {
        return ApiResponse.map(
                "id", String.valueOf(row.getId()),
                "studentNo", row.getStudentNo(), "studentName", row.getStudentName(),
                "courseCode", row.getCourseCode(), "courseName", row.getCourseName(),
                "batchId", String.valueOf(row.getBatchId()), "klass", row.getKlassName(),
                "semesterId", row.getSemesterId(),
                "scoreBefore", row.getScoreBefore(), "newScore", row.getNewScore(),
                "reason", row.getReason(), "reply", row.getReply(),
                "status", row.getStatus(), "handler", row.getHandler(),
                "createdAt", row.getCreatedAt(), "handledAt", row.getHandledAt());
    }
}

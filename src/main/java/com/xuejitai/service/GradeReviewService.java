package com.xuejitai.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.xuejitai.common.ApiException;
import com.xuejitai.common.ApiResponse;
import com.xuejitai.common.ScoreUtil;
import com.xuejitai.dto.GradeItem;
import com.xuejitai.dto.ReviewDecisionRequest;
import com.xuejitai.dto.SaveGradesRequest;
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

/** 学生成绩复核申请：提交 → 教师核准/驳回 → 重新确认后自动完成。 */
@Service
public class GradeReviewService {

    private final GradeReviewMapper reviewMapper;
    private final BatchMapper batchMapper;
    private final GradeMapper gradeMapper;
    private final CourseMapper courseMapper;
    private final UserMapper userMapper;
    private final BatchService batchService;
    private final ChangeService changeService;

    public GradeReviewService(GradeReviewMapper reviewMapper, BatchMapper batchMapper, GradeMapper gradeMapper,
                              CourseMapper courseMapper, UserMapper userMapper, BatchService batchService,
                              ChangeService changeService) {
        this.reviewMapper = reviewMapper;
        this.batchMapper = batchMapper;
        this.gradeMapper = gradeMapper;
        this.courseMapper = courseMapper;
        this.userMapper = userMapper;
        this.batchService = batchService;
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
        Batch batch = batchMapper.selectById(id);
        if (batch == null || !"confirmed".equals(batch.getStatus())) {
            throw ApiException.badRequest("REVIEW_NOT_ALLOWED", "只能对已公布的成绩申请复核");
        }
        Grade grade = gradeMapper.selectOne(new QueryWrapper<Grade>()
                .eq("batch_id", id).eq("student_no", studentNo));
        if (grade == null || !com.xuejitai.common.ScoreUtil.isValid(grade.getScore())) {
            throw ApiException.badRequest("REVIEW_NOT_ALLOWED", "该课程没有可复核的已公布成绩");
        }
        Long active = reviewMapper.selectCount(new QueryWrapper<GradeReview>()
                .eq("student_no", studentNo).eq("batch_id", id).in("status", "pending", "approved"));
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
        changeService.logForCourse(course.getCode(), course.getTeacherNo(),
                course.getCode() + " × " + batch.getClassName(),
                "学生提交成绩复核申请", String.valueOf(grade.getScore()), "待处理",
                text, "sky", "review");
        return view(row);
    }

    public List<Map<String, Object>> mine(String studentNo) {
        List<GradeReview> rows = reviewMapper.selectList(new QueryWrapper<GradeReview>()
                .eq("student_no", studentNo).orderByDesc("created_at"));
        return views(rows);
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
        GradeReview review = reviewMapper.selectById(id);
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
            String segment = "id-" + review.getBatchId();
            Batch batch = batchService.requireBatch(review.getCourseCode(), segment);
            if ("confirmed".equals(batch.getStatus())) {
                batchService.reopen(review.getCourseCode(), segment, batch.getVersion());
                batch = batchMapper.selectById(review.getBatchId());
            }
            SaveGradesRequest save = new SaveGradesRequest();
            save.setVersion(batch.getVersion());
            GradeItem item = new GradeItem();
            item.setNo(review.getStudentNo());
            item.setScore(next.doubleValue());
            save.setGrades(Collections.singletonList(item));
            batchService.saveGrades(review.getCourseCode(), segment, save,
                    "根据成绩复核申请更正：" + reply);
            review.setStatus("approved");
            review.setNewScore(next);
        } else {
            review.setStatus("rejected");
        }
        review.setReply(reply);
        review.setHandler(handlerName);
        review.setHandledAt(ScoreUtil.now());
        reviewMapper.updateById(review);
        changeService.logForCourse(review.getCourseCode(), course.getTeacherNo(),
                review.getStudentNo() + " " + review.getStudentName(),
                approve ? "核准成绩复核申请" : "驳回成绩复核申请",
                String.valueOf(review.getScoreBefore()),
                approve ? String.valueOf(review.getNewScore()) : "维持原成绩",
                reply, approve ? "mint" : "amber", "review");
        return view(review);
    }

    /** 批次重新确认后，把已核准但未完成的申请标记为 completed。 */
    @Transactional
    public void completeApproved(Long batchId, String courseCode, String teacherNo) {
        List<GradeReview> rows = reviewMapper.selectList(new QueryWrapper<GradeReview>()
                .eq("batch_id", batchId).eq("status", "approved"));
        for (GradeReview review : rows) {
            review.setStatus("completed");
            review.setHandledAt(ScoreUtil.now());
            reviewMapper.updateById(review);
            changeService.logForCourse(courseCode, teacherNo,
                    review.getStudentNo() + " " + review.getStudentName(),
                    "复核更正成绩已重新公布", String.valueOf(review.getNewScore()), "已公布",
                    "复核申请随批次重新确认完成", "mint", "review");
        }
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
                "id", row.getId(),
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

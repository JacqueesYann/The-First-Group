package com.xuejitai.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.xuejitai.common.ApiException;
import com.xuejitai.common.ApiResponse;
import com.xuejitai.common.ScoreUtil;
import com.xuejitai.entity.Batch;
import com.xuejitai.entity.Course;
import com.xuejitai.entity.Grade;
import com.xuejitai.entity.Semester;
import com.xuejitai.entity.Student;
import com.xuejitai.entity.StudentCourse;
import com.xuejitai.entity.User;
import com.xuejitai.mapper.BatchMapper;
import com.xuejitai.mapper.CourseMapper;
import com.xuejitai.mapper.GradeMapper;
import com.xuejitai.mapper.SemesterMapper;
import com.xuejitai.mapper.StudentCourseMapper;
import com.xuejitai.mapper.StudentMapper;
import com.xuejitai.mapper.UserMapper;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 学生成绩。
 *
 * 公布口径（服务端强制，前端不参与判定）：
 *  1. 历史学期：直接用 t_student_course 里的已公布记录；
 *  2. 当前学期：先取选课记录，再对「本系统课程 + 学生所在班级」的批次做覆盖——
 *     批次已确认 → published 且带分数；否则 pending 且 score 必须为 null。
 * 任何 pending 行都不允许带分数，杜绝草稿泄漏。
 */
@Service
public class StudentGradeService {

    private final StudentMapper studentMapper;
    private final SemesterMapper semesterMapper;
    private final StudentCourseMapper studentCourseMapper;
    private final CourseMapper courseMapper;
    private final BatchMapper batchMapper;
    private final GradeMapper gradeMapper;
    private final UserMapper userMapper;

    public StudentGradeService(StudentMapper studentMapper, SemesterMapper semesterMapper,
                               StudentCourseMapper studentCourseMapper, CourseMapper courseMapper,
                               BatchMapper batchMapper, GradeMapper gradeMapper, UserMapper userMapper) {
        this.studentMapper = studentMapper;
        this.semesterMapper = semesterMapper;
        this.studentCourseMapper = studentCourseMapper;
        this.courseMapper = courseMapper;
        this.batchMapper = batchMapper;
        this.gradeMapper = gradeMapper;
        this.userMapper = userMapper;
    }

    public List<Map<String, Object>> semesters() {
        List<Semester> rows = semesterMapper.selectList(new QueryWrapper<Semester>().orderByDesc("id"));
        List<Map<String, Object>> out = new ArrayList<Map<String, Object>>();
        for (Semester s : rows) {
            out.add(ApiResponse.map("id", s.getId(), "label", s.getLabel(), "year", s.getAcademicYear(),
                    "term", s.getTerm(), "current", s.getIsCurrent() != null && s.getIsCurrent() == 1));
        }
        return out;
    }

    public Map<String, Object> grades(String username, String semesterId) {
        Student student = studentMapper.selectOne(new QueryWrapper<Student>().eq("student_no", username));
        if (student == null) {
            throw new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "学生信息不存在");
        }

        Semester semester = semesterId == null || semesterId.isEmpty()
                ? semesterMapper.selectOne(new QueryWrapper<Semester>().eq("is_current", 1))
                : semesterMapper.selectById(semesterId);
        if (semester == null) {
            throw new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "学期不存在");
        }
        boolean current = semester.getIsCurrent() != null && semester.getIsCurrent() == 1;

        List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
        List<String> derivedCodes = new ArrayList<String>();

        if (current && student.getClassId() != null) {
            rows.addAll(derivedRows(student, derivedCodes));
        }

        List<StudentCourse> seeded = studentCourseMapper.selectList(new QueryWrapper<StudentCourse>()
                .eq("student_no", username).eq("semester_id", semester.getId()).orderByAsc("id"));
        for (StudentCourse sc : seeded) {
            if (derivedCodes.contains(sc.getCourseCode())) {
                continue; // 同一门课以批次状态为准
            }
            boolean published = "published".equals(sc.getStatus());
            rows.add(ApiResponse.map(
                    "code", sc.getCourseCode(),
                    "name", sc.getCourseName(),
                    "teacher", sc.getTeacherName(),
                    "status", published ? "published" : "pending",
                    "score", published ? sc.getScore() : null));
        }

        return ApiResponse.map(
                "semester", ApiResponse.map("id", semester.getId(), "label", semester.getLabel(), "current", current),
                "grades", rows,
                "summary", summary(rows));
    }

    /** 当前学期：按「本系统课程 × 学生班级」的批次生成行 */
    private List<Map<String, Object>> derivedRows(Student student, List<String> codes) {
        List<Map<String, Object>> out = new ArrayList<Map<String, Object>>();
        List<Course> courses = courseMapper.selectList(new QueryWrapper<Course>().orderByAsc("code"));
        List<Batch> batches = batchMapper.selectList(
                new QueryWrapper<Batch>().eq("class_id", student.getClassId()));
        Map<Long, Batch> byCourse = new LinkedHashMap<Long, Batch>();
        for (Batch b : batches) {
            byCourse.put(b.getCourseId(), b);
        }
        for (Course c : courses) {
            Batch b = byCourse.get(c.getId());
            if (b == null) {
                continue;
            }
            boolean confirmed = "confirmed".equals(b.getStatus());
            Integer score = null;
            if (confirmed) {
                Grade g = gradeMapper.selectOne(new QueryWrapper<Grade>()
                        .eq("batch_id", b.getId()).eq("student_no", student.getStudentNo()));
                score = g == null ? null : g.getScore();
            }
            codes.add(c.getCode());
            out.add(ApiResponse.map(
                    "code", c.getCode(),
                    "name", c.getName(),
                    "teacher", teacherName(c.getTeacherNo()),
                    "status", confirmed ? "published" : "pending",
                    "score", confirmed ? score : null));
        }
        return out;
    }

    private Map<String, Object> summary(List<Map<String, Object>> rows) {
        int published = 0;
        int pending = 0;
        int fail = 0;
        int total = 0;
        double sum = 0;
        List<Map<String, Object>> sorted = new ArrayList<Map<String, Object>>();
        for (Map<String, Object> row : rows) {
            total++;
            if ("published".equals(row.get("status"))) {
                published++;
                Integer score = (Integer) row.get("score");
                if (score != null) {
                    sum += score;
                    if (score < ScoreUtil.PASS_LINE) {
                        fail++;
                    }
                }
                sorted.add(row);
            } else {
                pending++;
            }
        }
        sorted.sort((a, b) -> {
            Integer sa = a.get("score") == null ? -1 : (Integer) a.get("score");
            Integer sb = b.get("score") == null ? -1 : (Integer) b.get("score");
            return sb - sa;
        });
        List<Map<String, Object>> top3 = new ArrayList<Map<String, Object>>();
        for (int i = 0; i < Math.min(3, sorted.size()); i++) {
            Map<String, Object> row = sorted.get(i);
            top3.add(ApiResponse.map("code", row.get("code"), "name", row.get("name"), "score", row.get("score")));
        }
        Double avg = published == 0 ? null : Math.round(sum / published * 10) / 10.0;
        return ApiResponse.map("total", total, "published", published, "pending", pending,
                "fail", fail, "avg", avg, "top3", top3);
    }

    private String teacherName(String teacherNo) {
        if (teacherNo == null) {
            return "";
        }
        User u = userMapper.selectOne(new QueryWrapper<User>().eq("username", teacherNo));
        return u == null ? teacherNo : u.getDisplayName();
    }
}

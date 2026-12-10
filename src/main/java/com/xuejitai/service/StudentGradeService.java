package com.xuejitai.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.xuejitai.common.ApiException;
import com.xuejitai.common.ApiResponse;
import com.xuejitai.common.ScoreUtil;
import com.xuejitai.entity.Batch;
import com.xuejitai.entity.Course;
import com.xuejitai.entity.Clazz;
import com.xuejitai.mapper.ClazzMapper;
import java.util.Collections;
import java.util.Set;
import java.util.HashSet;
import java.util.HashMap;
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

/** 学生成绩按学期与批次成员关系读取。 */
@Service
public class StudentGradeService {

    private final StudentMapper studentMapper;
    private final SemesterMapper semesterMapper;
    private final StudentCourseMapper studentCourseMapper;
    private final CourseMapper courseMapper;
    private final BatchMapper batchMapper;
    private final GradeMapper gradeMapper;
    private final UserMapper userMapper;
    private final ClazzMapper clazzMapper;

    public StudentGradeService(StudentMapper studentMapper, SemesterMapper semesterMapper,
                               StudentCourseMapper studentCourseMapper, CourseMapper courseMapper,
                               BatchMapper batchMapper, GradeMapper gradeMapper, UserMapper userMapper, ClazzMapper clazzMapper) {
        this.clazzMapper = clazzMapper;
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
        Set<String> derivedCodes = new HashSet<>();
        rows.addAll(derivedRows(username, semester.getId(), derivedCodes));

        List<StudentCourse> seeded = studentCourseMapper.selectList(new QueryWrapper<StudentCourse>()
                .eq("student_no", username).eq("semester_id", semester.getId()).orderByAsc("id"));
        for (StudentCourse sc : seeded) {
            if (derivedCodes.contains(sc.getCourseCode())) {
                continue; // 同一门课以批次状态为准
            }
            boolean published = "published".equals(sc.getStatus()) && ScoreUtil.isValid(sc.getScore());
            rows.add(ApiResponse.map(
                    "code", sc.getCourseCode(),
                    "name", sc.getCourseName(),
                    "teacher", sc.getTeacherName(),
                    "status", published ? "published" : "pending",
                    "score", published ? sc.getScore() : null));
        }

        Clazz clazz = student.getClassId() == null ? null : clazzMapper.selectById(student.getClassId());
        return ApiResponse.map(
                "student", ApiResponse.map("no", student.getStudentNo(), "name", student.getName(),
                        "klass", clazz == null ? null : clazz.getName()),
                "semester", ApiResponse.map("id", semester.getId(), "label", semester.getLabel(), "current", current),
                "grades", rows,
                "summary", summary(rows));
    }

    /** 从成员行查找该学期批次，班级变更不会改变成员资格。 */
    private List<Map<String, Object>> derivedRows(String username, String term, Set<String> codes) {
        List<Grade> memberships = gradeMapper.selectList(new QueryWrapper<Grade>().eq("student_no", username));
        if (memberships.isEmpty()) return Collections.emptyList();
        Map<Long, Grade> grades = new HashMap<>();
        for (Grade grade : memberships) grades.put(grade.getBatchId(), grade);

        List<Batch> batches = batchMapper.selectList(new QueryWrapper<Batch>().eq("semester_id", term)
                .in("id", grades.keySet()).orderByAsc("id"));
        if (batches.isEmpty()) return Collections.emptyList();
        Set<Long> courseIds = new HashSet<>();
        for (Batch batch : batches) courseIds.add(batch.getCourseId());
        Map<Long, Course> courses = new HashMap<>();
        Set<String> teacherNos = new HashSet<>();
        for (Course course : courseMapper.selectBatchIds(courseIds)) {
            courses.put(course.getId(), course);
            teacherNos.add(course.getTeacherNo());
        }
        Map<String, String> teachers = new HashMap<>();
        if (!teacherNos.isEmpty()) {
            for (User teacher : userMapper.selectList(new QueryWrapper<User>().in("username", teacherNos))) {
                teachers.put(teacher.getUsername(), teacher.getDisplayName());
            }
        }

        List<Map<String, Object>> out = new ArrayList<>();
        for (Batch batch : batches) {
            Course course = courses.get(batch.getCourseId());
            if (course == null) continue;
            Integer score = grades.get(batch.getId()).getScore();
            boolean published = "confirmed".equals(batch.getStatus()) && ScoreUtil.isValid(score);
            codes.add(course.getCode());
            out.add(ApiResponse.map("batchId", String.valueOf(batch.getId()), "klass", batch.getClassName(),
                    "code", course.getCode(), "name", course.getName(),
                    "teacher", teachers.getOrDefault(course.getTeacherNo(), course.getTeacherNo()),
                    "status", published ? "published" : "pending", "score", published ? score : null));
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

}

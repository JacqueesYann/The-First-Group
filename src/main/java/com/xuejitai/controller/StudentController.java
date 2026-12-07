package com.xuejitai.controller;

import com.xuejitai.common.ApiResponse;
import com.xuejitai.common.Guards;
import com.xuejitai.config.AuthContext;
import com.xuejitai.service.StudentGradeService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 学生端：学期与本人成绩。只看得到自己，且只看得到已公布分数。 */
@RestController
@RequestMapping("/api")
public class StudentController {

    private final StudentGradeService studentGradeService;

    public StudentController(StudentGradeService studentGradeService) {
        this.studentGradeService = studentGradeService;
    }

    @GetMapping("/semesters")
    public ApiResponse semesters() {
        Guards.student();
        return ApiResponse.ok(studentGradeService.semesters());
    }

    @GetMapping("/student/grades")
    public ApiResponse grades(@RequestParam(required = false) String semester) {
        Guards.student();
        return ApiResponse.ok(studentGradeService.grades(AuthContext.username(), semester));
    }
}

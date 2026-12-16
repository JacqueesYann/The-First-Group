package com.xuejitai.controller;

import com.xuejitai.common.ApiResponse;
import com.xuejitai.common.Guards;
import com.xuejitai.config.AuthContext;
import com.xuejitai.service.StudentGradeService;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import org.springframework.web.util.UriUtils;
import java.nio.charset.StandardCharsets;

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
        return ApiResponse.ok(studentGradeService.semesters());
    }

    @GetMapping("/student/grades")
    public ApiResponse grades(@RequestParam(required = false) String semester) {
        Guards.student();
        return ApiResponse.ok(studentGradeService.grades(AuthContext.username(), semester));
    }

    /** 本人全学期成绩单（CSV），只导出已公布分数。 */
    @GetMapping("/student/transcript.csv")
    public ResponseEntity<byte[]> transcript() {
        Guards.student();
        String filename = "学绩台_成绩单_" + AuthContext.username() + ".csv";
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.parseMediaType("text/csv;charset=UTF-8"));
        headers.add(HttpHeaders.CONTENT_DISPOSITION,
                "attachment; filename=\"transcript.csv\"; filename*=UTF-8''"
                        + UriUtils.encode(filename, StandardCharsets.UTF_8));
        return new ResponseEntity<byte[]>(studentGradeService.transcriptCsv(AuthContext.username()),
                headers, HttpStatus.OK);
    }
}

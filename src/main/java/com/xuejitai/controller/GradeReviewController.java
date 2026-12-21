package com.xuejitai.controller;

import com.xuejitai.common.ApiResponse;
import com.xuejitai.common.Guards;
import com.xuejitai.config.AuthContext;
import com.xuejitai.dto.ReviewDecisionRequest;
import com.xuejitai.dto.ReviewSubmitRequest;
import com.xuejitai.service.GradeReviewService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import javax.validation.Valid;
import java.util.List;
import java.util.Map;

/** 学生成绩复核申请：学生提交与查询，任课教师核准/驳回。 */
@RestController
public class GradeReviewController {

    private final GradeReviewService service;

    public GradeReviewController(GradeReviewService service) {
        this.service = service;
    }

    @PostMapping("/api/student/reviews")
    public ApiResponse submit(@Valid @RequestBody ReviewSubmitRequest request) {
        Guards.student();
        Map<String, Object> data = service.submit(AuthContext.username(),
                request.getBatchId(), request.getReason());
        return ApiResponse.ok("复核申请已提交", data);
    }

    @GetMapping("/api/student/reviews")
    public ApiResponse mine() {
        Guards.student();
        List<Map<String, Object>> data = service.mine(AuthContext.username());
        return ApiResponse.ok(data);
    }

    @GetMapping("/api/teacher/reviews")
    public ApiResponse teacherList(@RequestParam(required = false) String status) {
        Guards.teacher();
        return ApiResponse.ok(service.teacherList(AuthContext.username(), status));
    }

    @PostMapping("/api/teacher/reviews/{id}/approve")
    public ApiResponse approve(@PathVariable Long id, @Valid @RequestBody ReviewDecisionRequest request) {
        Guards.teacher();
        return ApiResponse.ok(service.decide(AuthContext.username(), id, true, request));
    }

    @PostMapping("/api/teacher/reviews/{id}/reject")
    public ApiResponse reject(@PathVariable Long id, @Valid @RequestBody ReviewDecisionRequest request) {
        Guards.teacher();
        return ApiResponse.ok(service.decide(AuthContext.username(), id, false, request));
    }
}

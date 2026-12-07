package com.xuejitai.controller;

import com.xuejitai.common.ApiResponse;
import com.xuejitai.common.Guards;
import com.xuejitai.service.TeacherService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 教师首页 */
@RestController
@RequestMapping("/api/teacher")
public class TeacherController {

    private final TeacherService teacherService;

    public TeacherController(TeacherService teacherService) {
        this.teacherService = teacherService;
    }

    /** 前端启动时一次性拉全量（原型联调用），比逐页多次请求简单） */
    @GetMapping("/bootstrap")
    public ApiResponse bootstrap() {
        Guards.teacher();
        return ApiResponse.ok(teacherService.bootstrap());
    }

    @GetMapping("/overview")
    public ApiResponse overview() {
        Guards.teacher();
        return ApiResponse.ok(teacherService.overview());
    }
}

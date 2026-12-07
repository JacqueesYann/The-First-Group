package com.xuejitai.controller;

import com.xuejitai.common.ApiResponse;
import com.xuejitai.common.ScoreUtil;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 健康检查：不需要 token，用来确认服务是否起来了。
 * 浏览器打开 http://localhost:8090/ 会看到调试首页，这个接口是给脚本/页面探活用的。
 */
@RestController
@RequestMapping("/api")
public class HealthController {

    @GetMapping("/health")
    public ApiResponse health() {
        return ApiResponse.ok(ApiResponse.map(
                "status", "UP",
                "app", "xuejitai-backend",
                "time", ScoreUtil.now()));
    }
}

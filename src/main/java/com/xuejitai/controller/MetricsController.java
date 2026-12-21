package com.xuejitai.controller;

import com.xuejitai.common.ApiResponse;
import com.xuejitai.common.Guards;
import com.xuejitai.common.MetricsRegistry;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 运行指标：请求耗时分布、慢 SQL 摘要、JVM 内存；仅管理员可读。 */
@RestController
@RequestMapping("/api/metrics")
public class MetricsController {
    private final MetricsRegistry registry;

    public MetricsController(MetricsRegistry registry) {
        this.registry = registry;
    }

    @GetMapping
    public ApiResponse get() {
        Guards.admin();
        return ApiResponse.ok(registry.snapshot());
    }
}

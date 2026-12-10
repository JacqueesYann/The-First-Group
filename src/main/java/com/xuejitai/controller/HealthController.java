package com.xuejitai.controller;

import com.xuejitai.common.ApiResponse;
import com.xuejitai.common.ScoreUtil;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;

/** 无须登录的服务就绪探测。数据库不可用时返回 503。 */
@RestController
@RequestMapping("/api")
public class HealthController {

    private final DataSource dataSource;

    public HealthController(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    @GetMapping("/health")
    public ResponseEntity<ApiResponse> health() {
        try (Connection connection = dataSource.getConnection()) {
            if (connection.isValid(2)) {
                return ResponseEntity.ok(ApiResponse.ok(ApiResponse.map(
                        "status", "UP", "app", "xuejitai-backend", "time", ScoreUtil.now())));
            }
        } catch (SQLException unavailable) {
            // 探测响应不包含连接串、驱动异常或数据库账号。
        }
        return ResponseEntity.status(503).body(new ApiResponse(
                "SERVICE_UNAVAILABLE", "服务暂时不可用", ApiResponse.map("status", "DOWN")));
    }
}

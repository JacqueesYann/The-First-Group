package com.xuejitai.controller;

import com.xuejitai.common.ApiResponse;
import com.xuejitai.config.AuthContext;
import com.xuejitai.dto.LoginRequest;
import com.xuejitai.dto.PasswordRequest;
import com.xuejitai.service.AuthService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import javax.validation.Valid;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

/** 认证：只做收发，判定在 AuthService */
@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    @PostMapping("/login")
    public ApiResponse login(@Valid @RequestBody LoginRequest req,
                             @RequestHeader(value = "X-Simulate-Failure", required = false) String simulate) {
        boolean fail = "1".equals(simulate) || "true".equalsIgnoreCase(simulate);
        Map<String, Object> data = authService.login(req.getUsername(), req.getPassword(), fail);
        return ApiResponse.ok("登录成功", data);
    }

    @PostMapping("/logout")
    public ApiResponse logout() {
        authService.logout(AuthContext.username());
        Map<String, Object> data = new LinkedHashMap<String, Object>();
        data.put("loggedOut", true);
        return ApiResponse.ok("已退出登录", data);
    }

    @PostMapping("/password")
    public ApiResponse changePassword(@Valid @RequestBody PasswordRequest req) {
        Map<String, Object> data = authService.changePassword(
                AuthContext.username(), req.getOldPassword(), req.getNewPassword());
        return ApiResponse.ok("口令已修改，其他设备需重新登录", data);
    }

    @GetMapping("/me")
    public ApiResponse me() {
        return ApiResponse.ok(authService.me(AuthContext.username()));
    }
}

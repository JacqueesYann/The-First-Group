package com.xuejitai.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.xuejitai.common.ApiException;
import com.xuejitai.common.ApiResponse;
import com.xuejitai.config.LoginAttemptService;
import com.xuejitai.config.PasswordHasher;
import com.xuejitai.config.TokenService;
import com.xuejitai.entity.User;
import com.xuejitai.mapper.UserMapper;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.util.Map;

/**
 * 登录判定。判定顺序与契约一致：
 * 字段缺失 → 模拟失败开关 → 账号/口令 → 账号状态 → 发放 token。
 * 角色一律取库里的 role，绝不按登录名格式推断。
 */
@Service
public class AuthService {

    private final UserMapper userMapper;
    private final TokenService tokenService;
    private final PasswordHasher passwordHasher;
    private final LoginAttemptService loginAttempts;

    public AuthService(UserMapper userMapper, TokenService tokenService, PasswordHasher passwordHasher,
                       LoginAttemptService loginAttempts) {
        this.userMapper = userMapper;
        this.tokenService = tokenService;
        this.passwordHasher = passwordHasher;
        this.loginAttempts = loginAttempts;
    }

    public Map<String, Object> login(String username, String password, boolean simulateFailure) {
        String name = username == null ? "" : username.trim();
        String pass = password == null ? "" : password.trim();
        if (name.isEmpty() || pass.isEmpty()) {
            throw ApiException.badRequest("请填写登录名与口令");
        }
        if (simulateFailure) {
            throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "SIMULATED_FAILURE",
                    "请求失败：服务暂时不可用，请稍后重试。");
        }

        long locked = loginAttempts.remainingLockMillis(name);
        if (locked > 0) {
            long minutes = (locked + 59_999) / 60_000;
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "TOO_MANY_ATTEMPTS",
                    "登录失败次数过多，请 " + minutes + " 分钟后再试。");
        }

        QueryWrapper<User> qw = new QueryWrapper<User>().eq("username", name);
        User user = userMapper.selectOne(qw);
        if (user == null || !passwordHasher.matches(pass, user.getPassword())) {
            loginAttempts.recordFailure(name);
            throw ApiException.unauthorized("INVALID_CREDENTIALS", "登录名或口令不正确，请重新输入。");
        }
        loginAttempts.recordSuccess(name);
        if ("disabled".equals(user.getStatus())) {
            throw ApiException.unauthorized("ACCOUNT_DISABLED", "该账号已停用，请联系教学管理员恢复。");
        }
        if (passwordHasher.isLegacy(user.getPassword())) {
            // 旧数据是明文：验证通过后就地升级为哈希
            user.setPassword(passwordHasher.hash(pass));
            userMapper.updateById(user);
        }

        String token = tokenService.issue(user.getUsername(), user.getRole());
        return ApiResponse.map(
                "token", token,
                "username", user.getUsername(),
                "role", user.getRole(),
                "displayName", user.getDisplayName());
    }

    public Map<String, Object> me(String username) {
        User user = userMapper.selectOne(new QueryWrapper<User>().eq("username", username));
        if (user == null) {
            throw ApiException.unauthorized("UNAUTHORIZED", "登录状态已失效，请重新登录。");
        }
        return ApiResponse.map(
                "username", user.getUsername(),
                "role", user.getRole(),
                "displayName", user.getDisplayName());
    }
}

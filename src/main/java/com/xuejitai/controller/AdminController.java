package com.xuejitai.controller;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.xuejitai.common.ApiException;
import com.xuejitai.common.ApiResponse;
import com.xuejitai.common.Guards;
import com.xuejitai.service.ChangeService;
import com.xuejitai.config.LoginAttemptService;
import com.xuejitai.config.PasswordHasher;
import com.xuejitai.dto.PasswordResetRequest;
import com.xuejitai.entity.User;
import com.xuejitai.mapper.UserMapper;
import javax.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 管理员账号维护：解锁与重置口令；仅 admin 角色可用。 */
@RestController
@RequestMapping("/api/admin")
public class AdminController {

    private final UserMapper userMapper;
    private final PasswordHasher passwordHasher;
    private final LoginAttemptService loginAttempts;
    private final ChangeService changeService;

    public AdminController(UserMapper userMapper, PasswordHasher passwordHasher,
                           LoginAttemptService loginAttempts, ChangeService changeService) {
        this.userMapper = userMapper;
        this.passwordHasher = passwordHasher;
        this.loginAttempts = loginAttempts;
        this.changeService = changeService;
    }

    @PostMapping("/users/{username}/unlock")
    public ApiResponse unlock(@PathVariable String username) {
        Guards.admin();
        User user = requireUser(username);
        loginAttempts.unlock(user.getUsername());
        changeService.log(null, "账号 " + user.getUsername(), "管理员解锁", "锁定", "正常",
                "失败次数已清零", "sky", "auth");
        return ApiResponse.ok("账号已解锁并恢复登录", ApiResponse.map("username", user.getUsername()));
    }

    @PostMapping("/users/{username}/reset-password")
    public ApiResponse resetPassword(@PathVariable String username, @Valid @RequestBody PasswordResetRequest req) {
        Guards.admin();
        User user = requireUser(username);
        String password = req.getPassword() == null ? "" : req.getPassword().trim();
        if (password.length() < 6 || password.length() > 32) {
            throw ApiException.badRequest("新口令长度需为 6–32 位");
        }
        userMapper.update(null, new UpdateWrapper<User>()
                .eq("id", user.getId())
                .set("password", passwordHasher.hash(password))
                .set("status", "active")
                .set("must_change_password", 1)
                .set("failed_attempts", 0)
                .set("locked_until", null)
                .set("token_version", (user.getTokenVersion() == null ? 0 : user.getTokenVersion()) + 1));
        loginAttempts.unlock(user.getUsername());
        changeService.log(null, "账号 " + user.getUsername(), "管理员重置口令", "旧口令", "新口令",
                req.getReason(), "rose", "auth");
        return ApiResponse.ok("口令已重置，用户首次登录需修改",
                ApiResponse.map("username", user.getUsername(), "reason", req.getReason()));
    }

    private User requireUser(String username) {
        User user = userMapper.selectOne(new QueryWrapper<User>()
                .eq("username", username == null ? "" : username.trim()));
        if (user == null) {
            throw new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "账号不存在");
        }
        return user;
    }
}

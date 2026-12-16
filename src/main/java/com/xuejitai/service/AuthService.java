package com.xuejitai.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.xuejitai.common.ApiException;
import com.xuejitai.common.ApiResponse;
import com.xuejitai.config.LoginAttemptService;
import com.xuejitai.config.PasswordHasher;
import com.xuejitai.config.TokenService;
import com.xuejitai.entity.User;
import com.xuejitai.mapper.UserMapper;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;

/**
 * 登录判定。判定顺序与契约一致：
 * 字段缺失 → 模拟失败开关 → 账号/口令 → 账号状态 → 发放 token。
 * 角色一律取库里的 role，绝不按登录名格式推断。
 */
@Service
public class AuthService {

    /** 系统为新建学生分配的初始口令，见 ClassService.addStudent */
    public static final String INITIAL_PASSWORD = "123456";
    private static final int MIN_PASSWORD = 6;
    private static final int MAX_PASSWORD = 32;

    private final UserMapper userMapper;
    private final TokenService tokenService;
    private final PasswordHasher passwordHasher;
    private final LoginAttemptService loginAttempts;
    private final ChangeService changeService;

    public AuthService(UserMapper userMapper, TokenService tokenService, PasswordHasher passwordHasher,
                       LoginAttemptService loginAttempts, ChangeService changeService) {
        this.userMapper = userMapper;
        this.tokenService = tokenService;
        this.passwordHasher = passwordHasher;
        this.loginAttempts = loginAttempts;
        this.changeService = changeService;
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
            changeService.log(null, "账号 " + name, "登录被限流", null, "锁定 " + minutes + " 分钟",
                    "连续失败次数过多", "rose", "auth");
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "TOO_MANY_ATTEMPTS",
                    "登录失败次数过多，请 " + minutes + " 分钟后再试。");
        }

        QueryWrapper<User> qw = new QueryWrapper<User>().eq("username", name);
        User user = userMapper.selectOne(qw);
        if (user == null || !passwordHasher.matches(pass, user.getPassword())) {
            loginAttempts.recordFailure(name);
            changeService.log(null, "账号 " + name, "登录失败", null, "口令错误或账号不存在",
                    "登录失败计数 +1", "rose", "auth");
            throw ApiException.unauthorized("INVALID_CREDENTIALS", "登录名或口令不正确，请重新输入。");
        }
        loginAttempts.recordSuccess(name);
        changeService.log(null, "账号 " + name, "登录成功", null, "OK", null, "mint", "auth");
        if ("disabled".equals(user.getStatus())) {
            changeService.log(null, "账号 " + name, "停用账号尝试登录", "active", "disabled",
                    "已拒绝访问", "rose", "auth");
            throw ApiException.unauthorized("ACCOUNT_DISABLED", "该账号已停用，请联系教学管理员恢复。");
        }
        if (passwordHasher.isLegacy(user.getPassword())) {
            // 旧数据是明文：验证通过后就地升级为哈希（只改口令列，不覆盖 token_version 等并发可变字段）
            int updated = userMapper.update(null, new UpdateWrapper<User>()
                    .eq("id", user.getId()).eq("token_version", versionOf(user))
                    .eq("password", user.getPassword()).set("password", passwordHasher.hash(pass)));
            if (updated == 0) {
                User latest = userMapper.selectById(user.getId());
                if (latest == null || versionOf(latest) != versionOf(user)
                        || "disabled".equals(latest.getStatus())
                        || !passwordHasher.matches(pass, latest.getPassword())) {
                    throw ApiException.unauthorized("INVALID_CREDENTIALS", "账号状态已变化，请重新登录。");
                }
                user = latest;
            }
        }

        String token = tokenService.issue(user.getUsername(), user.getRole(), versionOf(user));
        return ApiResponse.map(
                "token", token,
                "username", user.getUsername(),
                "role", user.getRole(),
                "displayName", user.getDisplayName(),
                "mustChangePassword", mustChange(user));
    }

    public Map<String, Object> me(String username) {
        User user = requireUser(username);
        return ApiResponse.map(
                "username", user.getUsername(),
                "role", user.getRole(),
                "displayName", user.getDisplayName(),
                "mustChangePassword", mustChange(user));
    }

    /** 退出登录：账号 token 版本 +1，该账号此前签发的所有 token（含其他设备）立即失效 */
    public void logout(String username) {
        bumpTokenVersion(new UpdateWrapper<User>().eq("username", username));
    }

    /**
     * 修改口令：校验旧口令 → 校验新口令 → 写入哈希、清除"需改密"标记、token 版本 +1。
     * 返回新 token，当前会话可继续使用，其他会话全部下线。
     */
    @Transactional
    public Map<String, Object> changePassword(String username, String oldPassword, String newPassword) {
        String oldPass = oldPassword == null ? "" : oldPassword.trim();
        String newPass = newPassword == null ? "" : newPassword.trim();
        if (oldPass.isEmpty() || newPass.isEmpty()) {
            throw ApiException.badRequest("请填写原口令与新口令");
        }
        long locked = loginAttempts.remainingLockMillis(username);
        if (locked > 0) {
            long minutes = (locked + 59_999) / 60_000;
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "TOO_MANY_ATTEMPTS",
                    "口令错误次数过多，请 " + minutes + " 分钟后再试。");
        }
        User user = requireUser(username);
        if (!passwordHasher.matches(oldPass, user.getPassword())) {
            // 与登录共用失败计数，防止拿到 token 后借此接口暴力猜原口令
            loginAttempts.recordFailure(username);
            throw ApiException.badRequest("INVALID_OLD_PASSWORD", "原口令不正确");
        }
        loginAttempts.recordSuccess(username);
        if (newPass.length() < MIN_PASSWORD || newPass.length() > MAX_PASSWORD) {
            throw ApiException.badRequest("INVALID_NEW_PASSWORD",
                    "新口令长度需为 " + MIN_PASSWORD + "～" + MAX_PASSWORD + " 位");
        }
        if (newPass.equals(oldPass)) {
            throw ApiException.badRequest("INVALID_NEW_PASSWORD", "新口令不能与原口令相同");
        }
        if (INITIAL_PASSWORD.equals(newPass)) {
            throw ApiException.badRequest("INVALID_NEW_PASSWORD", "新口令不能使用初始口令");
        }

        int next = versionOf(user) + 1;
        int rows = userMapper.update(null, new UpdateWrapper<User>()
                .eq("id", user.getId())
                .eq("token_version", versionOf(user))
                .set("password", passwordHasher.hash(newPass))
                .set("must_change_password", 0)
                .set("token_version", next));
        if (rows == 0) {
            throw new ApiException(HttpStatus.CONFLICT, "VERSION_CONFLICT", "账号状态已变化，请重新登录后再试");
        }
        changeService.log(null, "账号 " + user.getUsername(), "修改口令", "初始口令", "已更新",
                "旧 token 已全部失效", "sky", "auth");
        return ApiResponse.map(
                "token", tokenService.issue(user.getUsername(), user.getRole(), next),
                "mustChangePassword", false);
    }

    private void bumpTokenVersion(UpdateWrapper<User> where) {
        userMapper.update(null, where.setSql("token_version = token_version + 1"));
    }

    private User requireUser(String username) {
        User user = userMapper.selectOne(new QueryWrapper<User>().eq("username", username));
        if (user == null) {
            throw ApiException.unauthorized("UNAUTHORIZED", "登录状态已失效，请重新登录。");
        }
        return user;
    }

    private static int versionOf(User user) {
        return user.getTokenVersion() == null ? 0 : user.getTokenVersion();
    }

    private static boolean mustChange(User user) {
        return user.getMustChangePassword() != null && user.getMustChangePassword() == 1;
    }
}

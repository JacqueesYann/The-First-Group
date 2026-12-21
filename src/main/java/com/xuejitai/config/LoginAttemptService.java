package com.xuejitai.config;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.xuejitai.entity.LoginAttempt;
import com.xuejitai.entity.User;
import com.xuejitai.mapper.LoginAttemptMapper;
import com.xuejitai.mapper.UserMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Locale;

/**
 * 登录失败限流：同一登录名连续失败 N 次后锁定一段时间，防止口令被暴力尝试。
 * <p>
 * - 计数与锁定状态全部持久化：已存在账号在 t_user.failed_attempts / locked_until；
 *   不存在的登录名在 t_login_attempt（唯一键 username）。二者都用原子递增 SQL，
 *   多个实例共享同一份数据库状态，重启后仍保留。
 * - 按登录名统计（统一小写），不存在的登录名同样计数，避免靠「是否被锁」探测账号是否存在。
 * - 登录成功或管理员解锁即清零；锁定到期后自动清零。
 * <p>
 * 取舍：按登录名而不是按 IP 统计，意味着有人故意输错口令可以把某个账号锁住几分钟。
 * 对教学管理系统这是可以接受的，换来的是不依赖客户端 IP（反向代理后 IP 不可靠）。
 */
@Component
public class LoginAttemptService {

    @Value("${xjt.auth.max-failures:5}")
    private int maxFailures;

    @Value("${xjt.auth.lock-minutes:5}")
    private int lockMinutes;

    @Autowired
    private UserMapper userMapper;

    @Autowired
    private LoginAttemptMapper loginAttemptMapper;

    /** @return 还需锁定多少毫秒；0 表示未锁定 */
    public long remainingLockMillis(String username) {
        String key = key(username);
        User user = findUser(username);
        if (user != null) {
            return remainingFrom(user.getLockedUntil(), () -> userMapper.update(null,
                    new UpdateWrapper<User>().eq("id", user.getId())
                            .set("failed_attempts", 0).set("locked_until", null)));
        }
        LoginAttempt attempt = findAttempt(key);
        if (attempt == null) {
            return 0;
        }
        return remainingFrom(attempt.getLockedUntil(), () -> loginAttemptMapper.update(null,
                new UpdateWrapper<LoginAttempt>().eq("username", key)
                        .set("failed_attempts", 0).set("locked_until", null)
                        .set("updated_at", now())));
    }

    public void recordFailure(String username) {
        String key = key(username);
        String lockedUntil = Instant.ofEpochMilli(
                System.currentTimeMillis() + lockMinutes * 60_000L).toString();
        User user = findUser(username);
        if (user != null) {
            // 原子递增：多实例同时失败也不会丢失计数
            userMapper.update(null, new UpdateWrapper<User>().eq("id", user.getId())
                    .setSql("failed_attempts = failed_attempts + 1, locked_until = CASE WHEN failed_attempts + 1 >= "
                            + maxFailures + " THEN '" + lockedUntil + "' ELSE NULL END"));
            return;
        }
        if (findAttempt(key) == null) {
            LoginAttempt row = new LoginAttempt();
            row.setUsername(key);
            row.setFailedAttempts(1);
            row.setLockedUntil(maxFailures <= 1 ? lockedUntil : null);
            row.setUpdatedAt(now());
            try {
                loginAttemptMapper.insert(row);
                return;
            } catch (DuplicateKeyException ignored) {
                // 另一个实例刚插入了同一行，下面走原子递增
            }
        }
        loginAttemptMapper.update(null, new UpdateWrapper<LoginAttempt>().eq("username", key)
                .setSql("failed_attempts = failed_attempts + 1, locked_until = CASE WHEN failed_attempts + 1 >= "
                        + maxFailures + " THEN '" + lockedUntil + "' ELSE NULL END")
                .set("updated_at", now()));
    }

    public void recordSuccess(String username) {
        User user = findUser(username);
        if (user != null) {
            userMapper.update(null, new UpdateWrapper<User>().eq("id", user.getId())
                    .set("failed_attempts", 0).set("locked_until", null));
        }
        clearAttempt(username);
    }

    /** 管理员解锁：同时清理账号行与未知账号限流行。 */
    public void unlock(String username) {
        recordSuccess(username);
    }

    /** 供测试在用例之间复位：清空未知账号限流表。 */
    public void clear() {
        loginAttemptMapper.delete(null);
    }

    private long remainingFrom(String lockedUntil, Runnable reset) {
        if (lockedUntil == null || lockedUntil.trim().isEmpty()) {
            return 0;
        }
        try {
            long left = Instant.parse(lockedUntil).toEpochMilli() - System.currentTimeMillis();
            if (left > 0) {
                return left;
            }
            reset.run();
        } catch (RuntimeException ignored) {
            // 脏数据按未锁定处理
        }
        return 0;
    }

    private void clearAttempt(String username) {
        loginAttemptMapper.delete(new QueryWrapper<LoginAttempt>().eq("username", key(username)));
    }

    private LoginAttempt findAttempt(String key) {
        return loginAttemptMapper.selectById(key);
    }

    private User findUser(String username) {
        if (username == null || username.trim().isEmpty()) {
            return null;
        }
        // 登录名大小写不敏感：锁定状态必须按同一账号统计，避免换大小写绕过
        return userMapper.selectOne(new QueryWrapper<User>().eq("LOWER(username)", key(username)));
    }

    private String key(String username) {
        return username == null ? "" : username.trim().toLowerCase(Locale.ROOT);
    }

    private String now() {
        return Instant.now().toString();
    }
}

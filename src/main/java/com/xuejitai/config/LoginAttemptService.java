package com.xuejitai.config;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.xuejitai.entity.User;
import com.xuejitai.mapper.UserMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Iterator;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 登录失败限流：同一登录名连续失败 N 次后锁定一段时间，防止口令被暴力尝试。
 * <p>
 * - 按登录名统计（统一小写），不存在的登录名同样计数，避免靠「是否被锁」探测账号是否存在；
 * - 登录成功即清零；锁定到期后自动解除；
 * - 状态只放内存，重启即清空。单机部署足够；多实例部署需要换成共享存储。
 * <p>
 * 取舍：按登录名而不是按 IP 统计，意味着有人故意输错口令可以把某个账号锁住几分钟。
 * 对教学管理系统这是可以接受的，换来的是不依赖客户端 IP（反向代理后 IP 不可靠）。
 */
@Component
public class LoginAttemptService {

    private static final int PURGE_THRESHOLD = 10_000;

    @Value("${xjt.auth.max-failures:5}")
    private int maxFailures;

    @Value("${xjt.auth.lock-minutes:5}")
    private int lockMinutes;

    @Autowired
    private UserMapper userMapper;

    private final Map<String, Entry> entries = new ConcurrentHashMap<String, Entry>();

    private static final class Entry {
        final int failures;
        final long lockedUntil;
        final long lastFailureAt;

        Entry(int failures, long lockedUntil, long lastFailureAt) {
            this.failures = failures;
            this.lockedUntil = lockedUntil;
            this.lastFailureAt = lastFailureAt;
        }
    }

    /** @return 还需锁定多少毫秒；0 表示未锁定 */
    public long remainingLockMillis(String username) {
        User user = findUser(username);
        if (user != null && user.getLockedUntil() != null && !user.getLockedUntil().trim().isEmpty()) {
            try {
                long left = Instant.parse(user.getLockedUntil()).toEpochMilli() - System.currentTimeMillis();
                if (left > 0) return left;
            } catch (RuntimeException ignored) {
                // 脏数据按未锁定处理
            }
        }
        Entry e = entries.get(key(username));
        if (e == null) return 0;
        long left = e.lockedUntil - System.currentTimeMillis();
        return left > 0 ? left : 0;
    }

    public void recordFailure(String username) {
        User user = findUser(username);
        if (user != null) {
            int failures = (user.getFailedAttempts() == null ? 0 : user.getFailedAttempts()) + 1;
            String lockedUntil = failures >= maxFailures
                    ? Instant.ofEpochMilli(System.currentTimeMillis() + lockMinutes * 60_000L).toString()
                    : null;
            userMapper.update(null, new UpdateWrapper<User>().eq("id", user.getId())
                    .set("failed_attempts", failures).set("locked_until", lockedUntil));
        }
        final long now = System.currentTimeMillis();
        final long window = lockMinutes * 60_000L;
        if (entries.size() > PURGE_THRESHOLD) {
            purge(now, window);
        }
        entries.compute(key(username), (k, old) -> {
            // 上一轮锁定已过期，或太久没有失败：重新从 0 开始计数
            int failures = (old == null || now - old.lastFailureAt > window || (old.lockedUntil != 0 && old.lockedUntil <= now))
                    ? 0 : old.failures;
            failures++;
            long lockedUntil = failures >= maxFailures ? now + window : 0;
            return new Entry(failures, lockedUntil, now);
        });
    }

    public void recordSuccess(String username) {
        User user = findUser(username);
        if (user != null) {
            userMapper.update(null, new UpdateWrapper<User>().eq("id", user.getId())
                    .set("failed_attempts", 0).set("locked_until", null));
        }
        entries.remove(key(username));
    }

    /** 管理员解锁：同时清理持久化状态与进程内计数。 */
    public void unlock(String username) {
        User user = findUser(username);
        if (user != null) {
            userMapper.update(null, new UpdateWrapper<User>().eq("id", user.getId())
                    .set("failed_attempts", 0).set("locked_until", null));
        }
        entries.remove(key(username));
    }

    private User findUser(String username) {
        if (username == null || username.trim().isEmpty()) return null;
        return userMapper.selectOne(new QueryWrapper<User>().eq("username", username.trim()));
    }

    /** 供测试在用例之间复位 */
    public void clear() {
        entries.clear();
    }

    private void purge(long now, long window) {
        Iterator<Map.Entry<String, Entry>> it = entries.entrySet().iterator();
        while (it.hasNext()) {
            Entry e = it.next().getValue();
            if (e.lockedUntil <= now && now - e.lastFailureAt > window) {
                it.remove();
            }
        }
    }

    private String key(String username) {
        return username == null ? "" : username.trim().toLowerCase(Locale.ROOT);
    }
}

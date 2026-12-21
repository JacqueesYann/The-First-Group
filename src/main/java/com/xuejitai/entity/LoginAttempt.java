package com.xuejitai.entity;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

/** 不存在的登录名的失败计数：主键为小写登录名，多个实例共享。 */
@TableName("t_login_attempt")
public class LoginAttempt {
    @TableId
    private String username;
    private Integer failedAttempts;
    private String lockedUntil;
    private String updatedAt;

    public String getUsername() { return username; }
    public void setUsername(String username) { this.username = username; }
    public Integer getFailedAttempts() { return failedAttempts; }
    public void setFailedAttempts(Integer failedAttempts) { this.failedAttempts = failedAttempts; }
    public String getLockedUntil() { return lockedUntil; }
    public void setLockedUntil(String lockedUntil) { this.lockedUntil = lockedUntil; }
    public String getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(String updatedAt) { this.updatedAt = updatedAt; }
}

package com.xuejitai.common;

import com.xuejitai.config.AuthContext;

/** 角色守卫：教师接口与学生接口互斥，越权统一返回中性 403。 */
public final class Guards {

    private Guards() {
    }

    public static boolean isAdmin() {
        return "admin".equals(AuthContext.role());
    }

    public static void admin() {
        if (!isAdmin()) throw ApiException.forbidden("FORBIDDEN", "仅学籍管理员可操作");
    }

    public static void teacher() {
        if (!isAdmin() && !"teacher".equals(AuthContext.role())) {
            throw ApiException.forbidden("FORBIDDEN", "当前账号无权访问该资源");
        }
    }

    public static void student() {
        if (!"student".equals(AuthContext.role())) {
            throw ApiException.forbidden("FORBIDDEN", "当前账号无权访问该资源");
        }
    }
}

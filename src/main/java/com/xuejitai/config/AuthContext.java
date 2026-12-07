package com.xuejitai.config;

/**
 * 当前请求的登录身份。
 * 由 AuthInterceptor 在请求进入时写入，请求结束时清理，避免线程复用串号。
 */
public final class AuthContext {

    public static class Principal {
        public final String username;
        public final String role;
        public final String displayName;

        public Principal(String username, String role, String displayName) {
            this.username = username;
            this.role = role;
            this.displayName = displayName;
        }
    }

    private static final ThreadLocal<Principal> HOLDER = new ThreadLocal<Principal>();

    private AuthContext() {
    }

    public static void set(Principal principal) {
        HOLDER.set(principal);
    }

    public static Principal get() {
        return HOLDER.get();
    }

    public static String username() {
        Principal p = HOLDER.get();
        return p == null ? null : p.username;
    }

    public static String role() {
        Principal p = HOLDER.get();
        return p == null ? null : p.role;
    }

    public static String displayName() {
        Principal p = HOLDER.get();
        return p == null ? null : p.displayName;
    }

    public static void clear() {
        HOLDER.remove();
    }
}

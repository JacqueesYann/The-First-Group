package com.xuejitai.config;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.xuejitai.common.ApiResponse;
import com.xuejitai.entity.User;
import com.xuejitai.mapper.UserMapper;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.io.IOException;

/**
 * 认证拦截：/api/** 全部需要 Bearer token（登录接口除外）。
 * token 有效但账号被停用时同样拒绝，避免停用后旧 token 仍然可用。
 */
@Component
public class AuthInterceptor implements HandlerInterceptor {

    private final TokenService tokenService;
    private final UserMapper userMapper;
    private final ObjectMapper objectMapper;

    public AuthInterceptor(TokenService tokenService, UserMapper userMapper, ObjectMapper objectMapper) {
        this.tokenService = tokenService;
        this.userMapper = userMapper;
        this.objectMapper = objectMapper;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler)
            throws IOException {
        if ("OPTIONS".equalsIgnoreCase(request.getMethod())) {
            return true;
        }
        String header = request.getHeader("Authorization");
        String token = header != null && header.startsWith("Bearer ") ? header.substring(7) : null;
        String[] fields = tokenService.verify(token);
        if (fields == null) {
            // 直接写 JSON 并中断：不走异常处理器，避免未知 /api 路径被转成错误页
            writeUnauthorized(response, "登录状态已失效，请重新登录。");
            return false;
        }
        User user = userMapper.selectOne(new QueryWrapper<User>().eq("username", fields[0]));
        if (user == null || "disabled".equals(user.getStatus())) {
            writeUnauthorized(response, "账号不可用，请重新登录。");
            return false;
        }
        int current = user.getTokenVersion() == null ? 0 : user.getTokenVersion();
        if (TokenService.tokenVersionOf(fields) != current) {
            // 已退出登录或修改过口令：之前签发的 token 一律作废
            writeUnauthorized(response, "登录状态已失效，请重新登录。");
            return false;
        }
        String path = request.getRequestURI().substring(request.getContextPath().length());
        if (Integer.valueOf(1).equals(user.getMustChangePassword())
                && !java.util.Arrays.asList("/api/auth/me", "/api/auth/password", "/api/auth/logout").contains(path)) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            response.setContentType("application/json;charset=UTF-8");
            response.getWriter().write(objectMapper.writeValueAsString(
                    new ApiResponse("PASSWORD_CHANGE_REQUIRED", "请先修改初始口令", null)));
            return false;
        }
        AuthContext.set(new AuthContext.Principal(user.getUsername(), user.getRole(), user.getDisplayName()));
        return true;
    }

    private void writeUnauthorized(HttpServletResponse response, String message) throws IOException {
        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        response.setContentType("application/json;charset=UTF-8");
        response.getWriter().write(objectMapper.writeValueAsString(
                new ApiResponse("UNAUTHORIZED", message, null)));
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response,
                                Object handler, Exception ex) {
        AuthContext.clear();
    }
}

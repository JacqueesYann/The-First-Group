package com.xuejitai.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * 拦截器与跨域。
 * <p>
 * 前端由本服务同源托管，正常使用不需要跨域；这里只为本机 Vite 开发端口放行。
 * 允许的来源由 {@code xjt.cors.allowed-origins} 配置（逗号分隔），置空则完全不开放跨域。
 */
@Configuration
public class WebConfig implements WebMvcConfigurer {

    private final AuthInterceptor authInterceptor;
    private final MetricsInterceptor metricsInterceptor;
    private final String[] allowedOrigins;

    public WebConfig(AuthInterceptor authInterceptor, MetricsInterceptor metricsInterceptor,
                     @Value("${xjt.cors.allowed-origins:}") String allowedOrigins) {
        this.authInterceptor = authInterceptor;
        this.metricsInterceptor = metricsInterceptor;
        this.allowedOrigins = allowedOrigins.trim().isEmpty() ? new String[0] : allowedOrigins.trim().split("\\s*,\\s*");
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(metricsInterceptor).addPathPatterns("/api/**");
        registry.addInterceptor(authInterceptor)
                .addPathPatterns("/api/**")
                .excludePathPatterns("/api/auth/login", "/api/health");
    }

    @Override
    public void addCorsMappings(CorsRegistry registry) {
        if (allowedOrigins.length == 0) {
            return;
        }
        registry.addMapping("/api/**")
                .allowedOrigins(allowedOrigins)
                .allowedMethods("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS")
                .allowedHeaders("*")
                .maxAge(3600);
    }
}

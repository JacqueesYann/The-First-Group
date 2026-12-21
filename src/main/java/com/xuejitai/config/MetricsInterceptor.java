package com.xuejitai.config;

import com.xuejitai.common.MetricsRegistry;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

/** 记录 /api/** 每个请求的耗时与错误，供运行指标接口读取。 */
@Component
public class MetricsInterceptor implements HandlerInterceptor {
    private static final String START = "xjt.metrics.start";

    private final MetricsRegistry registry;

    public MetricsInterceptor(MetricsRegistry registry) {
        this.registry = registry;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        request.setAttribute(START, System.nanoTime());
        return true;
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response,
                                Object handler, Exception ex) {
        Object start = request.getAttribute(START);
        if (start instanceof Long) {
            boolean error = ex != null || response.getStatus() >= 400;
            registry.recordRequest(System.nanoTime() - (Long) start, error);
        }
    }
}

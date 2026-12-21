package com.xuejitai.config;

import com.xuejitai.common.MetricsRegistry;
import org.apache.ibatis.executor.Executor;
import org.apache.ibatis.mapping.MappedStatement;
import org.apache.ibatis.plugin.Interceptor;
import org.apache.ibatis.plugin.Intercepts;
import org.apache.ibatis.plugin.Invocation;
import org.apache.ibatis.plugin.Plugin;
import org.apache.ibatis.plugin.Signature;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.Properties;

/** 记录超过阈值的 SQL（默认 200 ms），只保留最近 50 条，不打印敏感参数值。 */
@Component
@Intercepts({
        @Signature(type = Executor.class, method = "query",
                args = {MappedStatement.class, Object.class, org.apache.ibatis.session.RowBounds.class,
                        org.apache.ibatis.session.ResultHandler.class}),
        @Signature(type = Executor.class, method = "update",
                args = {MappedStatement.class, Object.class})
})
public class SlowSqlInterceptor implements Interceptor {
    private final MetricsRegistry registry;

    @Value("${xjt.metrics.slow-sql-ms:200}")
    private long thresholdMs;

    public SlowSqlInterceptor(MetricsRegistry registry) {
        this.registry = registry;
    }

    @Override
    public Object intercept(Invocation invocation) throws Throwable {
        long start = System.nanoTime();
        try {
            return invocation.proceed();
        } finally {
            long elapsed = (System.nanoTime() - start) / 1_000_000L;
            if (elapsed >= thresholdMs) {
                Object[] args = invocation.getArgs();
                MappedStatement statement = (MappedStatement) args[0];
                String sql = statement.getBoundSql(args[1]).getSql();
                registry.recordSlowSql(sql, elapsed);
            }
        }
    }

    @Override
    public Object plugin(Object target) {
        return Plugin.wrap(target, this);
    }

    @Override
    public void setProperties(Properties properties) {
    }
}

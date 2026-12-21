package com.xuejitai.common;

import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

/** 进程内轻量运行指标：请求耗时分布、慢 SQL 与 JVM 内存，供 /api/metrics 读取。 */
@Component
public class MetricsRegistry {
    private static final int MAX_LATENCIES = 2000;
    private static final int MAX_SLOW_SQL = 50;

    private final AtomicLong requests = new AtomicLong();
    private final AtomicLong errors = new AtomicLong();
    private final AtomicLong totalNanos = new AtomicLong();
    private final AtomicLong maxNanos = new AtomicLong();
    private final List<Long> latencies = new ArrayList<Long>();
    private final List<Map<String, Object>> slowSql = new ArrayList<Map<String, Object>>();
    private final long startedAt = System.currentTimeMillis();

    public synchronized void recordRequest(long nanos, boolean error) {
        requests.incrementAndGet();
        if (error) {
            errors.incrementAndGet();
        }
        totalNanos.addAndGet(nanos);
        if (nanos > maxNanos.get()) {
            maxNanos.set(nanos);
        }
        latencies.add(nanos);
        if (latencies.size() > MAX_LATENCIES) {
            latencies.remove(0);
        }
    }

    public synchronized void recordSlowSql(String sql, long millis) {
        String normalized = sql == null ? "" : sql.replaceAll("\\s+", " ").trim();
        if (normalized.length() > 300) {
            normalized = normalized.substring(0, 300) + "…";
        }
        Map<String, Object> entry = ApiResponse.map(
                "sql", normalized,
                "ms", millis,
                "at", ScoreUtil.now());
        slowSql.add(entry);
        if (slowSql.size() > MAX_SLOW_SQL) {
            slowSql.remove(0);
        }
    }

    public synchronized Map<String, Object> snapshot() {
        List<Long> sorted = new ArrayList<Long>(latencies);
        Collections.sort(sorted);
        long count = requests.get();
        double avgMs = count == 0 ? 0 : totalNanos.get() / count / 1_000_000.0;

        Map<String, Object> http = ApiResponse.map(
                "count", count,
                "errors", errors.get(),
                "avgMs", round(avgMs),
                "p50Ms", round(percentile(sorted, 0.50) / 1_000_000.0),
                "p90Ms", round(percentile(sorted, 0.90) / 1_000_000.0),
                "p95Ms", round(percentile(sorted, 0.95) / 1_000_000.0),
                "p99Ms", round(percentile(sorted, 0.99) / 1_000_000.0),
                "maxMs", round(maxNanos.get() / 1_000_000.0));

        Runtime runtime = Runtime.getRuntime();
        Map<String, Object> jvm = ApiResponse.map(
                "heapUsedMb", runtime.totalMemory() - runtime.freeMemory() >> 20,
                "heapCommittedMb", runtime.totalMemory() >> 20,
                "heapMaxMb", runtime.maxMemory() >> 20,
                "processors", runtime.availableProcessors(),
                "uptimeSec", (System.currentTimeMillis() - startedAt) / 1000);

        return ApiResponse.map(
                "http", http,
                "jvm", jvm,
                "slowSql", new ArrayList<Map<String, Object>>(slowSql));
    }

    private static long percentile(List<Long> sorted, double p) {
        if (sorted.isEmpty()) {
            return 0;
        }
        int index = (int) Math.ceil(sorted.size() * p) - 1;
        return sorted.get(Math.max(0, Math.min(index, sorted.size() - 1)));
    }

    private static double round(double value) {
        return Math.round(value * 100) / 100.0;
    }
}

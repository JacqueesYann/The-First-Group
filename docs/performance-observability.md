# 学绩台运行观测说明

| 项目 | 内容 |
|---|---|
| 文档版本 | v1.0 |
| 更新时间 | 2026-12-21 |
| 接口 | `GET /api/metrics`（仅 `admin`） |
| 相关文档 | [load-test-comparison.md](load-test-comparison.md)、[testing.md](testing.md) |

## 1. 可以提供哪些观测

系统内置轻量运行指标，不需要引入 Actuator：

| 类别 | 字段 | 说明 |
|---|---|---|
| HTTP 请求 | `count` / `errors` | 进程启动以来 `/api/**` 的请求总数、4xx/5xx 或异常数 |
| HTTP 请求 | `avgMs` / `p50Ms` / `p90Ms` / `p95Ms` / `p99Ms` / `maxMs` | 最近 2000 个请求的耗时分布（毫秒） |
| JVM | `heapUsedMb` / `heapCommittedMb` / `heapMaxMb` | 堆内存已用、已提交、最大值 |
| JVM | `processors` / `uptimeSec` | 可用处理器数、进程运行秒数 |
| 数据库 | `slowSql` | 最近 50 条超过阈值的 SQL 摘要（SQL 文本 + 耗时 + 时间），阈值由 `xjt.metrics.slow-sql-ms` 控制，默认 200 ms |

响应示例结构：

```json
{ "code": "OK", "message": "success", "data": {
  "http": { "count": 2210, "errors": 199, "avgMs": 63.73, "p50Ms": 19.87,
            "p90Ms": 228.83, "p95Ms": 483.36, "p99Ms": 540.96, "maxMs": 593.87 },
  "jvm": { "heapUsedMb": 207, "heapCommittedMb": 404, "heapMaxMb": 3952,
           "processors": 20, "uptimeSec": 10 },
  "slowSql": []
} }
```

## 2. 实现位置

| 组件 | 文件 | 作用 |
|---|---|---|
| 指标注册表 | `common/MetricsRegistry` | 线程安全地保存请求耗时、错误数与慢 SQL 摘要，计算分位数 |
| HTTP 拦截器 | `config/MetricsInterceptor` | 在 `/api/**` 请求结束时记录耗时与错误 |
| 慢 SQL 拦截器 | `config/SlowSqlInterceptor` | MyBatis `Executor` 拦截器，超过阈值时记录 SQL 摘要（不记录参数值） |
| 查询接口 | `controller/MetricsController` | 仅管理员可读取快照 |

慢 SQL 只保留 SQL 模板与耗时，不保留参数值，避免把学生姓名、学号或口令写进指标。

## 3. 实测快照（H2 隔离实例）

来自 2026-12-21 的 `tools/load-test.py` 运行，场景：2000 名学生建号、2000 行 CSV 导入、200 并发同版本保存。

| 指标 | 结果 |
|---|---:|
| 请求总数 | 2210 |
| 错误数 | 199 |
| 平均耗时 | 63.73 ms |
| p50 / p90 / p95 / p99 | 19.87 / 228.83 / 483.36 / 540.96 ms |
| 最大耗时 | 593.87 ms |
| 堆已用 / 已提交 / 最大 | 207 / 404 / 3952 MB |
| 运行时间 | 10 s |
| 慢 SQL（阈值 200 ms） | 0 条 |

解读：

- 199 个错误全部是预期的 409 `VERSION_CONFLICT`，不是服务故障。
- p95 接近 500 ms，而慢 SQL 为 0，说明长尾主要来自 200 并发下的版本冲突处理与建号阶段的 PBKDF2 哈希计算，而不是单条 SQL 执行慢。
- 堆内存峰值约 207 MB，远低于 3952 MB 上限；2000 行 CSV 导入没有造成明显内存压力。

MySQL 隔离实例的压测数据见 [load-test-comparison.md](load-test-comparison.md)；该次运行未采集 `/api/metrics` 快照，但同一接口在 `mysql` profile 下同样可用，慢 SQL 拦截器对两种数据库生效。

## 4. 配置与边界

```yaml
xjt:
  metrics:
    slow-sql-ms: 200
```

- 指标只保存在进程内存中，重启清零；不跨实例聚合。
- 最近 2000 个请求与最近 50 条慢 SQL 采用滚动窗口，只用于排查，不作为计费或长期监控数据源。
- 生产环境应将 `/api/metrics` 访问纳入网关审计，只允许运维管理员访问。
- 如需长期趋势，可定期抓取该接口并写入外部监控系统；当前未实现推送或持久化。

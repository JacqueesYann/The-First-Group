# 学绩台文档索引

[学业帮扶与复测验收 · 2026-12-30](support-verification.md) · [产品对照](../product-research.md)

## 2026-12-29 业务中心契约与回归

联调从[接口契约](api-contract.md)第 9.4 节开始。第 9.5 节关联故事、实现和测试，第 9.6 节列出 64 条路由。详见[验收结果](acceptance-rubric.md)。

本目录是学绩台的项目文档集。不同文档的权威性不同，发生分歧时按「权威级别」判定。

## 1. 阅读顺序

初次接触项目，建议按以下顺序阅读：

1. 根目录 [`README.md`](../README.md) — 系统是什么、怎么启动、账号与接口一览。
2. 本文档索引 — 了解各文档职责与权威级别。
3. [`product-research.md`](product-research.md) — 为什么做这个产品、为谁做、边界在哪。
4. [`requirements-spec.md`](requirements-spec.md) — 需求范围与编号化需求条目。
5. [`user-stories.md`](user-stories.md) — 按角色拆分的用户故事与可测验收标准。
6. [`api-contract.md`](api-contract.md) — 接口契约（唯一事实源）。
7. [`architecture.md`](architecture.md) — 系统结构、请求链路与关键机制。
8. [`algorithms.md`](algorithms.md) — 数据特点与五个算法方向（CRDT、统计排名、CSV 清洗、学业预警、约束求解）。
9. [`database.md`](database.md) — 表结构、关系与迁移脚本。
10. [`security.md`](security.md) — 安全机制、威胁与已知风险。
11. [`deployment.md`](deployment.md) — 部署、配置、升级与运维。
12. [`testing.md`](testing.md) — 测试策略、测试资产与复测方法。
13. [`load-test-report.md`](load-test-report.md) — 2000 行 CSV 导入与 200 并发保存的实测记录。
14. [`load-test-comparison.md`](load-test-comparison.md) — H2 与 MySQL 的负载压测对比。
15. [`multi-instance-report.md`](multi-instance-report.md) — 多实例共享登录限流一致性验证。
16. [`performance-observability.md`](performance-observability.md) — 请求耗时分布、慢 SQL 与 JVM 内存观测。
17. [`user-guide.md`](user-guide.md) — 教师、学生、管理员操作手册。
18. [`demo-script.md`](demo-script.md) — 验收/答辩演示脚本。
19. [`decisions.md`](decisions.md) — 关键决策记录（ADR）。
20. [`risk-register.md`](risk-register.md) — 风险与假设登记。
21. [`project-plan.md`](project-plan.md) — 里程碑与分工。
22. [`acceptance-rubric.md`](acceptance-rubric.md) / [`grade-review.md`](grade-review.md) / [`grade-review-flow.md`](grade-review-flow.md) — 验收证据、成绩复核记录与状态流转。
23. [`delivery-checklist.md`](delivery-checklist.md) — 交付清单。
24. [`ui-screenshot-guide.md`](ui-screenshot-guide.md) — UI 截图整理、命名、存放与嵌入规范。
25. [`api-test-report.md`](api-test-report.md) — 全部 64 条 API 路由的实测成功记录。

## 2. 文档清单与权威级别

| 文档 | 职责 | 权威级别 | 读者 |
|---|---|---|---|
| [api-contract.md](api-contract.md) | 接口路径、请求响应、错误码、数据模型与业务规则 | 接口唯一事实源 | 开发、测试 |
| [requirements-spec.md](requirements-spec.md) | 需求范围、角色、功能与非功能需求编号 | 需求基线 | 全员 |
| [user-stories.md](user-stories.md) | 用户故事、验收标准、实现状态 | 验收依据 | 产品、测试 |
| [acceptance-rubric.md](acceptance-rubric.md) | 五维验收记录与复测路径 | 验收证据 | 验收、评审 |
| [grade-review.md](grade-review.md) | 成绩复核、并发冲突恢复与验证记录 | 业务说明 | 教师、测试 |
| [product-research.md](product-research.md) | 调研背景、用户画像、同类产品与替代方案汇总（含能力对照矩阵）、市面同类软件对比与项目核心优势、定位、路线图与假设 | 产品论证（结论为待验证假设） | 产品、评审 |
| [architecture.md](architecture.md) | 分层结构、请求链路、前后端协作、关键机制 | 架构说明 | 开发、维护 |
| [algorithms.md](algorithms.md) | 数据特点与五个算法方向的设计、复杂度和验证 | 算法说明 | 开发、评审 |
| [database.md](database.md) | 表结构、关系、索引、迁移脚本 | 数据设计说明 | 开发、运维 |
| [security.md](security.md) | 认证鉴权、口令与 token、权限矩阵、已知风险 | 安全说明 | 开发、运维 |
| [deployment.md](deployment.md) | 交付包、配置项、MySQL 切换、旧库升级、故障排查 | 部署操作手册 | 运维、交付 |
| [testing.md](testing.md) | 测试分层、测试资产、运行方式与覆盖边界 | 测试说明 | 开发、测试 |
| [load-test-report.md](load-test-report.md) | 2000 行 CSV 导入、200 并发保存的实测数据与边界 | 压测证据 | 开发、评审 |
| [load-test-comparison.md](load-test-comparison.md) | H2 与 MySQL 的负载压测对比 | 压测证据 | 开发、评审 |
| [multi-instance-report.md](multi-instance-report.md) | 多实例共享登录限流一致性验证 | 验证证据 | 开发、评审 |
| [performance-observability.md](performance-observability.md) | 请求耗时分布、慢 SQL 与 JVM 内存观测 | 运维说明 | 开发、运维 |
| [grade-review-flow.md](grade-review-flow.md) | 学生成绩复核申请的状态流转、审计与界面 | 业务说明 | 教师、学生、开发 |
| [user-guide.md](user-guide.md) | 各角色操作手册 | 使用说明 | 教师、学生、管理员 |
| [demo-script.md](demo-script.md) | 演示流程与预期现象 | 演示脚本 | 演示、验收 |
| [decisions.md](decisions.md) | 关键取舍的背景、决策与后果 | 决策记录 | 开发、维护 |
| [risk-register.md](risk-register.md) | 工程与产品风险、应对措施 | 风险管理 | 全员 |
| [project-plan.md](project-plan.md) | 里程碑、进度与分工 | 项目管理 | 全员 |
| [delivery-checklist.md](delivery-checklist.md) | 交付物与上线前检查项 | 交付清单 | 交付、验收 |
| [ui-screenshot-guide.md](ui-screenshot-guide.md) | UI 截图范围、命名、路径、排版与一致性验收 | 配图规范 | 文档维护、演示 |
| [api-test-report.md](api-test-report.md) | 全部 API 路由的隔离实例实测成功记录（64/64） | 验证证据 | 开发、测试、评审 |

## 2.1 历史归档与交付附件

以下文件保留合并前分支与 M1–M5 阶段的验收/设计证据，记录的是**当时版本**的口径；与当前 1.5.0 正文冲突时以上表文档为准。

| 文件 | 性质 | 适用口径 |
|---|---|---|
| [DEV.md](DEV.md) | 开发交接说明 | M1–M5 阶段；其中 `previews/` 指交接包内图示，当前界面以 [ui-screenshot-guide.md](ui-screenshot-guide.md) 与 [用户手册](user-guide.md) 配图为准 |
| [M5-acceptance.md](M5-acceptance.md) | M1–M5 界面与交互验收报告 | 合并前个人分支验收，启动包校验值对应当时构建 |
| [M5-evidence.json](M5-evidence.json) | M5 测试证据与启动包校验值 | 与上项同一构建快照 |
| [design-system-m1.md](design-system-m1.md) | M1 设计系统说明 | 对应 1.2.0 阶段界面基线 |
| [Xuejitai-Design.pen](Xuejitai-Design.pen) | 设计源文件 | 登录页与学生页画板仍为旧版 |
| [Xuejitai-Handoff.zip](Xuejitai-Handoff.zip) | 组员交接包（含 `previews/` 界面快照） | M5 阶段界面快照 |
| `images/ui/` | 当前 14 张 UI 截图 | 1.5.0，规范见 [ui-screenshot-guide.md](ui-screenshot-guide.md) |

## 3. 维护约定

- 接口改动先改 `api-contract.md` 并升版本，再改代码。
- 需求变化同步 `requirements-spec.md` 与 `user-stories.md`。
- UI 截图按 [ui-screenshot-guide.md](ui-screenshot-guide.md) 采集与嵌入，界面改版后同步重截并更新「适用版本」。
- 验收结论只写可复测证据；未验证的内容标注「未验证」或列入 `risk-register.md`。
- 有取舍的实现变化补一条 `decisions.md`。

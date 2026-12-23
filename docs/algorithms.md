# 学绩台算法设计与验证

| 项目 | 内容 |
|---|---|
| 文档版本 | v1.0 |
| 更新时间 | 2026-12-23 |
| 适用版本 | 1.5.0 |
| 相关文档 | [api-contract.md](api-contract.md)、[architecture.md](architecture.md)、[testing.md](testing.md)、[acceptance-rubric.md](acceptance-rubric.md) |

## 1. 数据特点与算法取舍

学绩台的数据规模为「单批 ≤ 2000 人、CSV ≤ 1MB」的课程级量级，因此**难度不在海量数据，而在多版本、多主体、多约束**：

| 数据形态 | 来源 | 算法切入点 |
|---|---|---|
| 成绩单元格 `(batch_id, student_no, score/remark)` | `t_grade` | 字段级一致性、CRDT 合并 |
| 分数 0–100 整数 / NULL + 备注 | `t_grade` | 分布统计、并列排名、离群检测 |
| 学号 / 姓名 / 成绩三列 CSV | `GradeCsvService` | 编辑距离、模糊列映射、清洗建议 |
| 多学期成绩与改分审计流水 | `t_student_course`、`t_grade`、`t_change` | 时序趋势、风险评分、滑动窗口异常检测 |
| 选课名额、考试、选修记录 | `t_offering`、`t_exam`、`t_elective` | 稳定匹配、区间图着色、回溯 CSP |

算法包 `com.xuejitai.algo` 均为**纯函数实现、无外部依赖**，通过 `AlgorithmController`（`/api/algo/*`）落到真实数据或可复测输入上；所有接口只读计算，不改动业务数据，按角色隔离。

## 2. 五个算法方向

### 方向 1：单元格级一致性（向量时钟 + 状态型 CRDT）

- 类：`VectorClock`、`CellCrdt`。
- 规则：每个 `(学号, 字段)` 是一个 LWW-Register；向量时钟严格支配时取因果后继；并发同值去重；并发异值按确定性 tie-break `(actor, wallClock, value)` 裁决。
- 性质：合并构成交换、结合、幂等的半格，保证任意副本以任意顺序合并收敛到同一结果。
- 验证：`CellCrdtTest` 枚举三版本全排列验证收敛性，集成测试校验并发冲突输出。
- 端点：`POST /api/algo/cell-merge`（算法演示）；主路径为 `ThreeWayMerge` + `POST /api/desk/merge`（见下）。

#### 1.1 合并决策后移（服务端权威主路径）

- 类：`ThreeWayMerge`，以向量时钟表达 base/local/server 三方：服务端未改该字段则 `localCell` 支配 `serverCell`，可自动重放进入 `retained`；双方都改则并发，进入 `decisions` 并给出 `CellCrdt` 确定性裁决建议 `crdtWinner`。
- 前端 `WorkspacePage.vue` 保存遇到 `VERSION_CONFLICT` 时调用 `POST /api/desk/merge`，把合并决策交给服务端；`review.js` 的 `reconcile` 仅保留为单元测试中的原始口径对照，不再主导 API 模式。
- 最终保存仍走 `BatchService` 版本号条件更新与审计，保证「服务端产出决策 + 服务端校验落库」闭环。
- 通知侧同样后移：`notifications.js` 统一委托 `/api/desk` + `t_seen`，移除 localStorage 已读，消除跨设备口径分裂。

### 方向 2：统计与排名升级

- 类：`AdvancedStats`。
- 能力：三种并列排名（competition `1,1,3` / dense `1,1,2` / fractional）、线性插值分位数 P25/P50/P75 与 IQR、样本方差/标准差/偏度、Z-score、基于均分±σ 的动态等级、Welford 在线增量统计（O(1) 追加与撤销，支持教师改分免全表重算）。
- 复杂度：排名 `O(n log n)`，矩与分位数 `O(n)`，增量更新 `O(1)`。
- 验证：`AlgorithmSuiteTest` 对排名口径、分位数、增量与批量一致性做断言；端点写入真实批次成绩。
- 端点：`GET /api/algo/stats`。

### 方向 3：CSV 智能解析与数据清洗

- 类：`CsvCleaner`。
- 能力：Levenshtein 编辑距离与相似度、别名表模糊列映射、唯一高置信近似姓名建议、IQR 离群分数检测。
- 边界：仅输出「建议」，不绕过 `GradeCsvService` 的严格校验红线（整批校验、名单核验、批次标识）。
- 验证：`AlgorithmSuiteTest` 覆盖编辑距离、列识别、近似姓名与离群检测；端点可复测。
- 端点：`POST /api/algo/csv-analyze`。

### 方向 4：历史时序学业预警与审计异常检测

- 类：`AcademicRisk`。
- 能力：最小二乘线性趋势斜率；加权风险分与等级（均分 + 不及格率 + 下滑趋势）；审计变更事件的滑动窗口检测，识别短时间大批量改分或跨及格线集中变化。
- 边界：明确标注为「规则统计模型，待试点校验」，不声称机器学习预测准确率。
- 验证：`AlgorithmSuiteTest` 校验趋势方向与风险单调性、窗口峰值；端点按角色读取真实学期成绩。
- 端点：`GET /api/algo/risk`。

### 方向 5：选课 / 考场 / 排课约束求解

- 类：`Allocation`。
- 能力：带容量的 Gale–Shapley 稳定匹配（保证无不稳定对）；扫描线区间图着色求最少考场/时段数（等于最大重叠区间数）；回溯 CSP 图着色求解无冲突时段。
- 验证：`AlgorithmSuiteTest` 校验稳定匹配结果、最小资源数与无解判定；端点基于输入区间求解。
- 端点：`POST /api/algo/schedule`。

## 3. 验证结果

`mvn verify -DverifyApiCoverage=true`：

| 指标 | 结果 |
|---|---:|
| 测试总数 | 118 项通过 |
| API 路由 2xx 覆盖 | 65/65 |
| JaCoCo 行覆盖 | 2999/3217（93.2%） |
| JaCoCo 分支覆盖 | 1310/1796（72.9%） |
| JaCoCo 方法覆盖 | 631/657（96.0%） |

## 4. 边界与后续

- 这些算法提升的是「与课程级数据匹配的算法复杂度」，不引入大数据框架或过度工程。
- 合并决策已通过 `ThreeWayMerge` + `/api/desk/merge` 后移到服务端主路径；最终保存仍沿用 `BatchService` 的整批版本号条件更新，尚未改为单元格级实时协同（可作为后续试点方向）。
- 风险评分与离群检测属于统计假设，需在真实课程试点中校准权重与阈值，见 [product-research.md](product-research.md) 第 11、12 节。

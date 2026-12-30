# 学绩台需求规格说明书

| 项目 | 内容 |
|---|---|
| 文档版本 | v1.6 |
| 更新时间 | 2026-12-30 |
| 适用版本 | 1.5.0 |
| 权威来源 | 接口以 [api-contract.md](api-contract.md) 为准，验收以 [acceptance-rubric.md](acceptance-rubric.md) 为准 |
| 相关文档 | [user-stories.md](user-stories.md)、[product-research.md](product-research.md)、[architecture.md](architecture.md)、[user-guide.md](user-guide.md) |

## 1. 目的与范围

学绩台（高校课程级轻量成绩工作台）面向任课教师、学籍管理员与学生，解决课程成绩从录入、核对、确认、公布到查询、导出的流程问题，并在业务中心提供申请审批、选课与考试、分析与帮扶等教学辅助闭环。

**范围之内：**

- 账号登录、强制改密、退出、修改口令、登录失败锁定与管理解锁；
- 班级、学生、学籍档案与学籍异动的维护与追溯；
- 课程与课程×班级×学期批次的管理；
- 成绩录入、备注、阶段性保存（草稿）、CSV 导出/预览/导入、并发冲突合并（服务端权威三方合并）；
- 成绩确认公布与退回草稿；
- 学生按学期查询成绩、统计口径（GPA/班均/排名）与全学期成绩单导出；
- 成绩复核申请闭环、通知派生提醒与服务端持久化已读；
- 业务中心：申请审批（发布审核、成绩复核、休学/复学）、选课与考试（名额、选退课、补考/重修）、分析与帮扶（学期趋势、异常分布、预警与帮扶闭环）；
- 算法能力接口（统计排名、CRDT 合并、CSV 建议、学业风险、约束求解）与运行指标快照；
- 变更审计与账号审计；
- 默认 H2 演示部署与 `mysql,prod` 预发布部署，支持共享数据库的多实例部署。

**范围之外（当前明确不做）：**

- 完整教务系统能力（自动排课、考试时间与考场安排、学籍注册审批流、与教务系统的数据同步）；
- 成绩复核申请的附件上传、多人会签与跨学期批量复核（当前为单教师复核闭环）；
- 站内消息中心、自定义通知规则与消息推送（当前提醒由业务数据派生，已读状态服务端保存）；
- 管理员界面化的账号创建/角色授予（当前由数据库维护者手工授权）；
- 多租户、统一身份认证（SSO）与分布式会话/缓存；多实例部署仅支持共享数据库与同一签名密钥下的限流与已读一致性。

## 2. 角色

| 角色 | 说明 | 主要来源 |
|---|---|---|
| 游客 | 未登录用户，只能访问登录与健康探测 | US-01 |
| 教师 `teacher` | 本人课程与成绩的录入、公布；查看授权班级名单；提交发布审核、处理复核、设置选课名额、录入补考/重修结果、制定帮扶方案 | US-03~US-07、业务中心 |
| 学籍管理员 `admin` | 班级/学生/学籍维护、账号解锁与重置；审批发布审核与休学/复学；保留授课与业务中心教师能力 | US-11、US-14、业务中心 |
| 学生 `student` | 查看本人成绩、统计与导出成绩单；提交成绩复核、休学/复学申请，选退课与补考/重修报名，查看学期趋势并提交帮扶反馈 | US-08~US-10、US-13、业务中心 |

## 3. 功能需求

| 编号 | 需求 | 说明 | 来源 | 优先级 | 状态 |
|---|---|---|---|---|---|
| FR-01 | 登录与会话 | 账号口令登录，返回角色与是否需改密；token 12 小时有效，退出或改密后旧 token 失效 | US-01、US-02 | 高 | 已实现 |
| FR-02 | 强制改密 | 使用初始口令的账号仅允许会话查询、改密、注销；新口令 6–32 位且不能等于原口令或初始口令 | US-01 | 高 | 已实现 |
| FR-03 | 登录失败锁定 | 同一登录名连续失败 5 次锁定 5 分钟，状态持久化（已存在账号写 `t_user`，未知账号写 `t_login_attempt`），多实例共享；管理员可解锁 | US-01、US-11 | 高 | 已实现 |
| FR-04 | 教师概览 | 首页聚合 KPI、课程批次树、待办与最近变更 | US-03 | 中 | 已实现 |
| FR-05 | 班级管理 | 创建、改名、归档班级；归档不级联删除学生与批次；班级归属教师 | US-14 | 高 | 已实现 |
| FR-06 | 学生与账号 | 新增学生同步建账号（随机初始口令、首登改密）、改名、转班、查看未分班名单 | US-14 | 高 | 已实现 |
| FR-07 | 学籍档案与异动 | 维护入学年份/专业/学籍状态（原因必填）；逐项写入只增不改的异动流水，可按学号追溯 | US-14 | 高 | 已实现 |
| FR-08 | 课程管理 | 创建课程（代码唯一不可改）、改名、删除（有批次不可删）；维护学分 | US-04 | 高 | 已实现 |
| FR-09 | 批次管理 | 按班级开设批次并带入当前学生；删除未确认且无成绩的批次；批次按课程×班级×学期唯一 | US-04 | 高 | 已实现 |
| FR-10 | 成绩录入与保存 | 录入 0–100 整数分数与备注；留空为未录入，0 分合法；保存仅更新草稿与版本号 | US-05 | 高 | 已实现 |
| FR-11 | 整批校验与已确认只读 | 非法分数整单拒绝并点名；已确认批次拒绝改分与移出成员 | US-05、US-07 | 高 | 已实现 |
| FR-12 | CSV 导出 | 导出当前批次为带 BOM 的三列 CSV（学号/姓名/成绩），首行为批次标识，防公式注入 | US-06 | 高 | 已实现 |
| FR-13 | CSV 预览与导入 | 预览变化（新增/覆盖/跨线/未变/跳过/缺席）、按批次标识与名单校验，任意错误整份不写入，空分跳过不清空，沿用版本与只读校验 | US-06 | 高 | 已实现 |
| FR-14 | 并发冲突合并 | 版本冲突返回双版本号；服务端以向量时钟三方比较产出权威合并决策（`POST /api/desk/merge`，含 `retained` / `retainedRemarks` / `decisions` / `conflicts`），前端仅做交互预览，最终保存仍经版本号条件更新与审计 | US-05、US-06 | 高 | 已实现 |
| FR-15 | 确认公布与退回 | 全部合法才可确认；确认后学生可见；退回草稿撤销公布 | US-07 | 高 | 已实现 |
| FR-16 | 成员管理 | 加入成员（已确认批次自动退回草稿）、移出成员（已确认拒绝） | US-04、US-07 | 高 | 已实现 |
| FR-17 | 学生查分与统计 | 按学期查询本人课程；仅已确认公布带分数、绩点与排名；缺勤/未公布口径明确 | US-08、US-09 | 高 | 已实现 |
| FR-18 | 成绩单导出 | 学生导出本人全学期成绩单 CSV，仅本人可访问，未公布课程不输出分数与绩点 | US-10 | 中 | 已实现 |
| FR-19 | 管理员账号维护 | 解锁账号、重置口令（激活账号、强制首登改密、旧 token 失效、写审计） | US-11 | 中 | 已实现 |
| FR-20 | 审计查询 | 变更记录按课程/类型/关键字/时间分页筛选；教师仅见本人课程记录；只增不改 | US-05、US-07 | 中 | 已实现 |
| FR-21 | 课程与批次统计 | 平均分、最高/最低、分数段（仅统计合法成绩） | US-09 | 中 | 已实现 |
| FR-22 | 通知面板 | 从业务数据派生待办与提醒；已读状态写入服务端 `t_seen`（`/api/desk`、`/api/desk/read`），刷新与换设备一致，不再依赖浏览器本地存储 | US-12 | 中 | 已实现 |
| FR-23 | 成绩复核申请 | 学生对已公布成绩发起复核申请；教师核准/驳回；核准后批次自动退回草稿并更正成绩，重新确认后申请自动完成，全过程写入 `kind=review` 审计 | US-13 | 中 | 已实现 |
| FR-24 | 发布审核与学籍申请审批 | 教师对本人草稿批次提交发布审核（记录送审版本）；学生提交休学/复学申请（校验当前学籍）；学籍管理员审批，不可审批本人申请；同事项同学批次的待处理申请不可重复；批次版本变化返回 `409 STALE`；审核通过不自动公布，仍由教师确认发布 | US-15 | 中 | 已实现 |
| FR-25 | 申请中心成绩复核 | 学生对已公布且有本人成绩的批次提交复核申请，由该批次任课教师审批；通过后整批退回草稿并撤销公布，教师修正后重新确认；处理需填写 1–300 字意见 | US-15 | 中 | 已实现 |
| FR-26 | 选课名额与选退课 | 教师在未确认批次设置总名额（0 停止选课、不能小于已选人数）；本班在读学生可选课（名额未满、未重复）；只能退本人选修且未录入分数与备注的课程（0 分算已录入）；已确认批次不可选退 | US-16 | 中 | 已实现 |
| FR-27 | 补考与重修 | 已公布且低于 60 分的学生可报名补考或重修（各一次）；教师录入单独的结果成绩（0–100，仅一次），保留原成绩不回写 | US-16 | 中 | 已实现 |
| FR-28 | 学期趋势与异常分布 | 仅按已公布合法成绩计算学期算术平均分与不及格数；教师侧提示有效成绩数 ≥3 且全班同分或至少半数不及格的批次（`anomalies`），学生不可见 | US-17 | 中 | 已实现 |
| FR-29 | 学业预警与帮扶闭环 | 低于 60 分进入跟进列表；教师制定帮扶方案（已有方案不可重复）→ 学生提交反馈 → 教师记录结果并结案；按角色与可见范围隔离，状态变化冲突返回 `409 STATE` | US-17 | 中 | 已实现 |
| FR-30 | 算法能力接口 | `/api/algo/*` 提供统计排名升级、单元格 CRDT 合并、CSV 映射与离群建议、学业风险、区间调度五个只读接口，按角色鉴权且不改动业务数据 | 算法方向 | 中 | 已实现 |
| FR-31 | 运行指标快照 | 仅管理员可读取 `/api/metrics` 的 HTTP 耗时分布、JVM 堆与运行时长、最近慢 SQL 摘要（不含参数值） | 可运维 | 中 | 已实现 |
| FR-32 | 学业帮扶与复测 | 教师按学生和处理阶段定位任务，结合可见的历史成绩编辑建议。学生反馈、报名后可查原分与结果。复测记录不改写原成绩 | US-18 | 高 | 已实现 |

## 4. 非功能需求

| 编号 | 类别 | 要求 | 验证方式 |
|---|---|---|---|
| NFR-01 | 安全 | 口令加盐哈希存储；旧明文登录自动升级；口令不落日志 | `PasswordHasherTest`、代码审查 |
| NFR-02 | 安全 | 角色以数据库为准，接口按角色与数据归属鉴权；无权与不存在统一中性返回 | `ApiIntegrationTest` |
| NFR-03 | 安全 | 退出/改密/管理员重置后旧 token 失效；`prod` 强制独立密钥 | `TokenServiceTest`、隔离启动验证 |
| NFR-04 | 安全 | CSV 导入限定 1MB / 2000 行，整份校验，防跨批次误导入与公式注入 | `GradeCsvServiceTest` |
| NFR-05 | 数据一致性 | 并发写入同一批次只允许一个成功，其余返回 409；审计只增不改 | `ConcurrencyTest`、集成测试 |
| NFR-06 | 持久性 | 提交即落盘（H2 `WRITE_DELAY=0`）；重启后成绩、版本与账号保留 | `tools/mysql-check.mjs`、重启验证 |
| NFR-07 | 可见性 | 未确认公布的成绩不向学生返回分数、绩点、班均与排名 | 集成测试、Playwright 回归 |
| NFR-08 | 兼容性 | 交付包自带 JRE 8；CI 以 Java 8 API 编译校验；下载成绩单在随包 Java 8 正常 | CI、Playwright 下载验证 |
| NFR-09 | 可用性 | 窄屏 390px 可查分且不横向滚动；关键错误有明确中文提示与可恢复入口 | Playwright 回归 |
| NFR-10 | 可运维 | `/api/health` 数据库不可用时返回 503；生产关闭调试入口；配置经环境变量注入 | `HealthControllerTest`、隔离部署验证 |
| NFR-11 | 可追溯 | 成绩、批次、成员、学籍变更、复核与申请审批均留下操作人、时间、前后值与原因 | 集成测试与接口契约 |
| NFR-12 | 可交付 | 目标机器无需安装 Java、数据库与联网 | 交付包启动验证 |
| NFR-13 | 隐私 | 不向第三方发送学生数据，无遥测埋点；演示种子不用于真实数据环境 | 代码审查与部署规范 |
| NFR-14 | 可运维 | 登录失败计数与通知已读状态持久化在数据库，多实例共享同一份状态；`/api/metrics` 提供 HTTP/JVM/慢 SQL 观测 | `tools/multi-instance-check.py`、`ApiIntegrationTest` |
| NFR-15 | 数据一致性 | 业务中心写入（审批、选退课、名额、补考结果、帮扶）对批次/申请行加锁并校验状态，冲突返回 409 | `ApiIntegrationTest`、代码审查 |

## 5. 约束与假设

- 交付环境可能只有 Java 8（见 [decisions.md](decisions.md) ADR-01）。
- 默认单实例部署；多实例部署时各实例共享同一数据库与同一 `XJT_AUTH_SECRET`，登录失败计数、复核与已读状态均以数据库为准，不维护分布式会话或缓存，见 [multi-instance-report.md](multi-instance-report.md)。
- 课程规模为「课程级、班级级」轻量数据（单文件 2000 行以内）。
- 学生、教师名单与学期数据由学校提供，系统不自动同步教务。
- 业务中心的选课仅限本班开放名额，不含排课与时间冲突检测；补考/重修结果单独记录，不回写原批次成绩。
- 产品假设与待验证问题见 [product-research.md](product-research.md) 第 11、12 节。

## 6. 追溯矩阵（摘要）

| 需求 | 主要接口 | 主要测试/证据 |
|---|---|---|
| FR-01~03 | `/api/auth/login`、`logout`、`me`、`password` | `ApiIntegrationTest` 登录/越权/改密用例、`TokenServiceTest`、`tools/multi-instance-check.py` |
| FR-04 | `/api/teacher/overview`、`/bootstrap` | `ApiIntegrationTest`、冒烟脚本 |
| FR-05~07 | `/api/classes*`、`/api/students*`、`/api/status-changes` | 学籍回归记录（[acceptance-rubric.md](acceptance-rubric.md)） |
| FR-08~09 | `/api/courses*` | 集成测试、路由覆盖 |
| FR-10~11、FR-14~16 | `/api/courses/{code}/batches/*`、`/grades*`、`confirm`、`reopen`、`members`、`/api/desk/merge` | `ApiIntegrationTest`、`ConcurrencyTest`、`AlgorithmSuiteTest`、`review.test.js`、`e2e.mjs` |
| FR-12~13 | `grades.csv`、`grades/preview`、`grades/import` | `GradeCsvServiceTest`、`e2e.mjs` |
| FR-17~18 | `/api/student/grades`、`/api/student/transcript.csv` | 集成测试、Playwright 下载验证 |
| FR-19、FR-20 | `/api/admin/users/*`、`/api/changes/page` | 集成测试、接口契约 |
| FR-21 | `/api/courses/{code}/stats` | `StatsTest`、集成测试 |
| FR-22 | `/api/desk`、`/api/desk/read` | `ApiIntegrationTest`、接口契约 |
| FR-23 | `/api/student/reviews`、`/api/teacher/reviews` | `ApiIntegrationTest`、[grade-review-flow.md](grade-review-flow.md) |
| FR-24~25 | `/api/requests`、`/api/requests/{id}/decision` | applicationValidationAndResume、independentApprovalAndStudentReview、submittedBatchRequiresApproval |
| FR-26~27 | `/api/registration`、`/api/registration/{id}` | selectionAndMakeup、ConcurrencyTest.lastSeatGoesToOnlyOneStudent |
| FR-28~29 | `/api/insights`、`/api/insights/{id}` | supportNeedsFeedbackAndIsScopedToStudent |
| FR-30 | `/api/algo/stats`、`cell-merge`、`csv-analyze`、`risk`、`schedule` | `CellCrdtTest`、`AlgorithmSuiteTest`、`ApiIntegrationTest`、[algorithms.md](algorithms.md) |
| FR-31 | `/api/metrics` | `ApiIntegrationTest`、[performance-observability.md](performance-observability.md) |
| FR-32 | `GET /api/insights`、`POST /api/insights/{id}`、`POST /api/registration/{id}` | `supportEvidenceUsesOnlyVisiblePublishedGrades`、`supportLinksBothExamKindsWithoutLeakingOrOverwritingScores`、`frontend-src/e2e.mjs` |

## 7. 变更历史

| 版本 | 日期 | 说明 |
|---|---|---|
| v1.0 | 2026-12-16 | 首版：基于用户故事、接口契约与已实现代码整理需求编号与追溯矩阵 |
| v1.5 | 2026-12-23 | 对齐 1.5.0：修订 FR-14（服务端权威合并）、FR-22（通知已读服务端持久化）、FR-23 与范围外/约束中的过时表述；补充业务中心 FR-24~FR-29、算法 FR-30、运行指标 FR-31；新增 NFR-14~15 与对应追溯矩阵 |
| v1.6 | 2026-12-30 | 增加 FR-32 帮扶与复测追溯 |

## 2026-12-29 业务中心契约与回归

FR-26 的可退标记与实际删除共用同一业务条件。仅有备注或 0 分均不可退。FR-25 的审批结果和 FR-23 的重新确认完成状态分别验收。参见[实现和测试追溯](api-contract.md)第 9.5 节。

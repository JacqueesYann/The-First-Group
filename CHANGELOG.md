# 变更日志

## 2026-12-30 CSV 版本冲突恢复

- 修复 CSV 写入返回 409 后丢失预览变更的问题。只保留已经预览并主动提交的差异，未经核验的文件需要重新预览。
- 新增双窗口并发导入、预览前冲突、确认公布与学生成绩单回查的[浏览器验收](docs/grade-review.md)。沿用原版本检查、合并与保存接口。

## 2026-12-30 学业帮扶与复测

- GET /api/insights 增加按权限计算的个人风险依据、批次号和复测快照。前端支持检索、状态筛选、编辑建议并回查复测结果，沿用原有授权与写接口。
- 新增跨角色 Chrome、Java、前端及真实 MySQL 复测断言，详见[验收报告](docs/support-verification.md)。

## 2026-12-29 真实 MySQL 并发一致性

- 成绩保存先更新批次版本，名单变更和删除批次先锁批次并校验版本，修复保存与退课、移出成员交错时复现的死锁。
- 新增 `node tools/mysql-check.mjs --concurrency`，覆盖抢名额、并发保存、审批、帮扶、回滚和重启持久化，详见[实测报告](docs/mysql-concurrency.md)。

## 2026-12-29 前后端统一打包

- 新增 `node tools/release.mjs`，独立构建并核验前后端，试启动成功后替换根目录 app.jar。`--check` 检测版本相同但源码已变化的旧包。
- 本机与 CI 使用同一个打包脚本，交付版本保持 1.5.0。修正集成测试对 Java 10 无参 Optional.orElseThrow 的依赖，支持 JDK 17 按 Java 8 API 编译。

## 2026-12-29 业务中心契约与回归

修正已有备注时仍显示退课按钮的问题，保留原写入限制。新增通知事务、账号隔离、复学、并发审批测试。MySQL 隔离脚本支持 JAVA_EXE 与 XJT_JAR，并验证通知重启持久化。契约更新至 v1.7。

本文件按版本记录学绩台的重要变更。条目整理自 `README.md` 的「优化修改记录」与 git 提交历史，
两者有出入时以仓库代码与 `docs/api-contract.md` 为准。

格式参考 [Keep a Changelog](https://keepachangelog.com/zh-CN/1.1.0/)，版本号为应用版本（`pom.xml` / `frontend-src/package.json`）。

说明：`[Unreleased]` 为尚未发布、不改变应用构建版本的文档与规范变更；`[1.2.1]` 为未单独发版的中间工程增强，实际随 `1.3.0` 一并交付。

## [Unreleased]

### 文档

- 2026-12-23 测试文档修订与 CI 版本统一：`docs/testing.md` 补充 v1.5 基线、验证证据索引与覆盖边界；CI 打包版本统一为 `1.5.0`（提交 `27c750d`）。
- 2026-12-25 UI 截图规范与用户手册配图：新增 `docs/ui-screenshot-guide.md`、`tools/capture-ui-screenshots.mjs` 与 `docs/images/ui/` 14 张截图，重写 `docs/user-guide.md` 并嵌入（提交 `74bc27c`）。
- 2026-12-25 业务中心文档补录（应用版本仍为 `1.5.0`）：
  - P0：`docs/api-contract.md` 新增 `/api/requests`、`/api/registration`、`/api/insights` 三组接口并升至 v1.6；同步修订 `docs/requirements-spec.md`、`docs/user-guide.md`、`docs/database.md`、`docs/delivery-checklist.md`。
  - P1：同步修订 `docs/architecture.md`、`docs/deployment.md`、`docs/security.md`、`docs/acceptance-rubric.md`、`docs/user-stories.md`（新增 US-15~US-17）、`docs/demo-script.md`、`docs/risk-register.md`（登记业务中心 MySQL 未实测风险）。
- 2026-12-26 全接口实测成功报告：新增 `docs/api-test-report.md`，记录 64/64 条路由、90 次真实 HTTP 调用全部成功（提交 `645d2ec`）。
- 2026-12-26 文档问题修订：消除 MySQL 增量脚本编号冲突（`05-academic-workflows.sql` 重命名为 `07-academic-workflows.sql` 并同步全部引用）；修正 `README.md` 的 jar 版本、初始口令、根路径、MyBatis-Plus 版本、接口一览与文档导航；更新 `CONTRIBUTING.md`、`docs/project-plan.md`、`docs/README.md`、`docs/testing.md`；跨文档统一为 64 条路由口径。
- 2026-12-27 竞品优势对比：`docs/product-research.md` 升至 v1.2，新增第 14 节「市面同类软件对比与项目核心优势」，对照 Moodle 成绩簿、雨课堂/超星学习通、高校教务系统、Excel/在线协作表格与邮件聊天工具，归纳 10 项核心优势与可复测证据；同步更新 `docs/README.md` 索引。
- 2026-12-27 文档缺口补齐：`docs/api-contract.md` v1.6 补录 `GET /api/health`、`GET /api/teacher/bootstrap`、`POST /api/desk/compare` 与 `POST /api/desk/read` 口径及 500 `INTERNAL_ERROR` / 503 `SERVICE_UNAVAILABLE`，与 64 条实测路由对齐；`docs/README.md` 阅读顺序补全 4 份验证/运维文档；`docs/delivery-checklist.md` 按可复测证据更新勾选状态并标注未验证边界；`docs/testing.md`、`docs/acceptance-rubric.md` 统一 2026-12-26 最新覆盖率基线。

## [1.5.0] - 2026-12-23

### 新增

- `ThreeWayMerge` 与 `POST /api/desk/merge`：以向量时钟表达 base/local/server 三方，服务端产出权威合并决策 `retained` / `retainedRemarks` / `decisions`（含 `crdtWinner` 建议）；前端 `WorkspacePage.vue` 只做交互预览，最终保存仍经服务端版本号条件更新与审计。
- 通知后移：`notifications.js` 统一委托 `/api/desk` + `t_seen`，移除 localStorage 已读状态；`NotificationPanel.vue` 去掉双路径分支，消除跨设备口径分裂。

### 变更

- 接口契约升至 v1.5；`review.js` 的 `reconcile` 仅保留为原始口径对照，不再主导 API 模式合并决策。

### 验证

- `mvn verify -DverifyApiCoverage=true`：118 项测试通过，64 条 API 路由均有 2xx 成功路径；JaCoCo 行/分支/方法覆盖 93.2% / 72.9% / 96.0%。前端 3 项单测与构建通过。

## [1.4.0] - 2026-12-23

### 新增

- `com.xuejitai.algo` 算法包与 `/api/algo/*` 五个无持久化副作用的算法能力接口，对应五个提升方向（详见 [docs/algorithms.md](docs/algorithms.md)）：
  - `VectorClock` + `CellCrdt`：单元格级向量时钟与状态型 CRDT 合并，收敛、可交换、幂等；
  - `AdvancedStats`：三种并列排名、线性插值分位数、标准差/偏度、Z-score、动态等级、Welford 在线增量统计；
  - `CsvCleaner`：Levenshtein 编辑距离、模糊列映射、近似姓名建议、IQR 离群检测（只读建议）；
  - `AcademicRisk`：最小二乘趋势、规则统计风险评分、滑动窗口审计异常检测；
  - `Allocation`：带容量 Gale–Shapley 稳定匹配、扫描线区间图着色、回溯 CSP 排课。
- 单元与集成测试：`CellCrdtTest`、`AlgorithmSuiteTest` 与 `ApiIntegrationTest` 新用例。

### 验证

- `mvn verify -DverifyApiCoverage=true`：115 项测试通过，64 条 API 路由均有 2xx 成功路径；JaCoCo 行/分支/方法覆盖 93.0% / 72.9% / 96.0%。

## [1.3.0] - 2026-12-21

### 新增

- 学生成绩复核申请闭环（FR-23 / US-13）：学生提交与查询、教师核准/驳回、核准后批次自动退回草稿并更正成绩、重新确认后申请自动完成，全过程写入 `kind=review` 审计；新增 `t_grade_review` 与 `db/mysql/06-upgrade-grade-review.sql`。
- 业务中心（顶部弹窗，三页签）四阶段功能：
  - 申请审批：发布审核、成绩复核、休学/复学申请与审批，`/api/requests`、`t_request`，支持批次版本校验（409 `STALE`）、待处理防重（409 `PENDING`）、禁止审批本人与角色分流（`publish`/`suspended`/`enrolled` 由管理员审批，`review` 由批次任课教师审批）。
  - 选课与考试：`/api/registration`、`t_offering`（名额，0 停止选课）、`t_elective`（学生自主选修）、`t_exam`（补考/重修报名与单独记分，保留原成绩）；并发争抢最后名额仅一人成功（`ConcurrencyTest.lastSeatGoesToOnlyOneStudent`）。
  - 分析与帮扶：`/api/insights`、`t_support`，按已公布成绩统计学期趋势、提示异常分布（≥3 条且全班同分或至少半数不及格），低分记录按「方案 → 学生反馈 → 结案」闭环跟进。
  - 通知与待办：持久化已读表 `t_seen`，统一教师待办与成绩分布统计（后续在 1.5.0 中后移到 `/api/desk` 服务端派生）。
- MySQL 业务中心增量脚本 `db/mysql/07-academic-workflows.sql`：新增 `t_seen`、`t_request`、`t_offering`、`t_exam`、`t_elective`、`t_support` 6 张表；H2 启动自动补表，本轮未在 MySQL 实测（README 已注明）。
- 运行观测接口 `GET /api/metrics`（仅 admin）：请求耗时分布、JVM 内存、慢 SQL 摘要；`config/SlowSqlInterceptor` 记录超过 200 ms 的 SQL 模板（不含参数值）。
- `tools/multi-instance-check.py` 与 `docs/multi-instance-report.md`：两个进程共享同一 H2 文件库，验证同账号与未知账号的登录锁定一致。
- `docs/load-test-comparison.md`：同一脚本在隔离 H2 与 MySQL 8.4 上的压测对比。

### 变更

- 未知账号的登录失败计数从进程内 `ConcurrentHashMap` 改为共享表 `t_login_attempt`，彻底消除多实例差异；已存在账号仍用 `t_user` 原子递增。
- 接口契约升至 v1.3；应用版本在 `pom.xml`、`frontend-src/package.json`、契约三处统一为 1.3.0 / v1.3。
- 学生成绩行补充 `batchId`、`klass` 字段，供复核申请直接定位批次。

### 验证

- `mvn verify -DverifyApiCoverage=true`：98 项测试通过，59 条 API 路由均有 2xx 成功路径；JaCoCo 行/分支/方法覆盖 92.4% / 73.0% / 96.4%。新增复核闭环集成测试与未知账号共享表断言。
- H2：2000 行 CSV 导入 0.29 s（6991 行/s）；MySQL 8.4：1.22 s（1639 行/s）；两者 200 并发保存均为 1×200 / 199×409。
- 多实例：A 失败 3 次 + B 失败 2 次后，两实例均返回 429；数据库清零后两实例均可登录。

## [1.2.1] - 2026-12-17 工程增强（未单独发版，已并入 1.3.0）

### 新增

- `tools/load-test.py`：隔离实例并发与负载压测脚本，可建 2000 名学生、导入 2000 行 CSV、发起 200 并发同版本保存，并输出 Markdown 报告；结果存于 [docs/load-test-report.md](docs/load-test-report.md)。
- `jacoco-maven-plugin 0.8.12`：`mvn verify` 自动生成行/分支/方法覆盖率报告，CI 上传 `jacoco-report` artifact。

### 变更

- 登录失败锁定改为以 `t_user.failed_attempts / locked_until` 为唯一事实源，使用原子递增 SQL；多实例共享同一份状态，锁定到期后自动清零。进程内计数只用于不存在的登录名（防账号探测），登录名大小写不敏感。
- CI 在 `mvn verify -DverifyApiCoverage=true` 后额外归档 JaCoCo 报告。

### 验证

- `mvn verify -DverifyApiCoverage=true`：86 项通过；JaCoCo 行覆盖 92.8%、分支覆盖 73.8%、方法覆盖 96.1%。
- 隔离 H2 压测：2000 行 CSV 导入 0.23 s（8708 行/s），200 并发同版本保存 1×200 / 199×409 / 0 其他。

## [1.2.0] - 2026-12-16

### 新增

- 成绩录入备注（`t_grade.remark`），支持按字段合并并发修改、显式清空备注。
- 成绩 CSV 导出 / 预览 / 导入：带批次标识首行，跨学期、课程、批次误导入整份拒绝。
- 学生全学期成绩单导出 `GET /api/student/transcript.csv`（仅本人、仅已公布课程带分数）。
- 学分、绩点、班均、排名等统计口径；学生端按学期保存 GPA 摘要。
- 学籍管理员（`admin`）角色：解锁账号、重置口令、账号审计；班级/学籍写入权限与任课教师分离。
- 班级与学生 `owner_no` 归属教师；按负责班级或授课批次授权读取。
- 新生账号初始口令改为随机生成并在创建响应中返回，首次登录强制改密。
- 登录失败次数与锁定时间持久化（`failed_attempts` / `locked_until`）。
- 既有 MySQL 库追加式迁移脚本 `db/mysql/03-grade-remark.sql`、`db/mysql/04-upgrade-1.2.sql`。
- 真实浏览器端到端回归 `frontend-src/e2e.mjs`，并纳入 GitHub Actions。
- 文档：`docs/user-stories.md`、`docs/product-research.md` 及工程文档集。

### 变更

- 后端、前端与接口契约统一版本基线为 `1.2.0` / v1.2。
- 登录响应透传 `mustChangePassword`；带该标记的账号仅可访问 `/api/auth/me`、`/api/auth/password`、`/api/auth/logout`。
- 转班沿用原批次成员规则：转入同课已公布班级时只展示原班成绩，不生成空成绩。
- 强制改密标记补透传；学生端当前学期课程列表按批次成员关系推导。

### 修复

- 修复跨学期 GPA 串用、真实班均缺失时仍显示对比的问题。
- 修复随包 Java 8 下载成绩单时因文件名编码方法缺失导致的 HTTP 500。
- 修复刷新后教师备注丢失、CSV 导入后备注被清空的问题。

### 验证

- `mvn verify -DverifyApiCoverage=true`、`node --test frontend-src/review.test.js`、
  `node frontend-src/e2e.mjs app.jar`、`tools/api-smoke-test.py`、`tools/mysql-check.mjs`。
- 最近一次结果见 [docs/acceptance-rubric.md](docs/acceptance-rubric.md)。

## [1.1.0] - 2026-12-10

### 新增

- 学籍档案字段：`enroll_year`、`major`、`status`、`status_updated_at`。
- 学籍异动流水表 `t_status_change`（只增不改）与接口 `GET /api/status-changes`。
- 编辑学籍接口 `PATCH /api/students/{no}/enrollment`（原因必填、逐项留痕）。
- 教师端「班级与学生」页学籍状态列、学籍编辑弹窗、异动流水面板；MOCK/API 双模式同步。

### 变更

- 接口契约升至 v1.1；新生入学、转班、删除班级自动写入异动记录。
- README 接口一览与代码对齐（补齐 7 个接口，修正 logout 说明）。

## [1.1.0 之前] 2026-12-07 ~ 2026-12-08 累积优化（无独立版本号）

原始逐条记录保留在 `README.md`「优化修改记录」第 1–22 条，主要内容：

- 种子数据仅在空库导入（`SeedInitializer`）；H2 关闭写入延迟（`WRITE_DELAY=0`）。
- 口令改为 PBKDF2-HMAC-SHA256 + 随机盐；旧明文登录时自动升级。
- token 加入 `token_version`，退出登录/改密使旧 token 全部失效；新增修改口令接口。
- 登录失败限流与锁定（默认 5 次 / 5 分钟，持久化）。
- 成绩保存、确认、退回、成员变更统一带版本号条件更新；新增并发测试。
- 新增课程改名/删除、批次开设/删除、已确认批次退回草稿（`reopen`）。
- 成绩 CSV 导出/导入；课程与批次统计增加 `avg` / `max` / `min` / `bands`。
- 变更记录分页筛选 `GET /api/changes/page`。
- 生产档 `application-prod.yml`：关闭 H2 控制台、收敛 CORS、强制独立 `XJT_AUTH_SECRET`。
- 删除班级改为批量更新并只留一条汇总记录；修复班级名单 N+1 查询。
- SQL 日志移入 `sqllog` profile；`.gitignore` 增加 `.vs/` 与 `node_modules/`，将 `node_modules` 移出版本库。

## [1.0.0] - 2026-11-16

### 新增

- 首版可运行系统：Spring Boot 2.7 + MyBatis-Plus + H2（MySQL 兼容模式），前端 Vue 3 由同一个 jar 同源托管。
- 接口契约 v1.0：登录鉴权、教师首页概览、班级与学生、课程与批次、成绩录入/保存/确认/只读、成员增删、变更记录、学生学期成绩。
- 前端六页界面与接口调试台 `console.html`、H2 控制台、交付包形态 `app.jar + jre/ + 启动系统.cmd`。

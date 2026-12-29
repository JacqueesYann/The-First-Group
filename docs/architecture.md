# 学绩台架构设计

| 项目 | 内容 |
|---|---|
| 文档版本 | v1.5 |
| 更新时间 | 2026-12-23 |
| 适用代码版本 | 1.5.0 |
| 相关文档 | [api-contract.md](api-contract.md)、[database.md](database.md)、[security.md](security.md)、[decisions.md](decisions.md) |

## 1. 总览

学绩台是单体应用：前端 Vue 3 构建产物由 Spring Boot 同源托管，后端提供 `/api/**`，默认使用嵌入式 H2（MySQL 兼容模式），可切换为外部 MySQL。

```
┌────────────────────────── 浏览器 ──────────────────────────┐
│  Vue 3 SPA（frontend-src 构建产物 → src/main/resources/static）│
│  pages / components / services(http, store, router, review) │
└────────────────────────────┬───────────────────────────────┘
                             │ 同源 /api/**（Authorization: Bearer token）
┌────────────────────────────▼───────────────────────────────┐
│                    Spring Boot 2.7.18（端口 8090）          │
│  WebConfig ──► AuthInterceptor（/api/** 除 login、health）  │
│      │                                                      │
│  controller（参数收发 + 角色守卫 Guards）                    │
│      │                                                      │
│  service（业务判定、事务、版本号、审计）                     │
│      │                                                      │
│  mapper（MyBatis-Plus BaseMapper）                          │
│      │                                                      │
│  H2 文件库（默认） 或 MySQL（mysql profile）                 │
└─────────────────────────────────────────────────────────────┘
```

## 2. 后端分层

包根：`com.xuejitai`，启动类 `XuejitaiApplication`。

| 包 | 职责 | 代表类 |
|---|---|---|
| `controller` | 路由、参数绑定、角色守卫调用；核心成绩业务委托 service，业务中心/通知/算法接口以轻量 `JdbcTemplate` 实现 | `AuthController`、`TeacherController`、`ClassController`、`CourseController`、`StudentController`、`AdminController`、`GradeReviewController`、`RequestController`、`RegistrationController`、`InsightsController`、`DeskController`、`AlgorithmController`、`MetricsController`、`HealthController`、`ProductionConsoleController`、`CustomErrorController` |
| `service` | 业务规则、事务、乐观锁、留痕 | `AuthService`、`TeacherService`、`ClassService`、`CourseService`、`BatchService`、`GradeCsvService`、`GradeReviewService`、`StudentGradeService`、`ChangeService` |
| `algo` | 纯计算算法（只读，不访问数据库） | `VectorClock`、`CellCrdt`、`AdvancedStats`、`CsvCleaner`、`AcademicRisk`、`Allocation`、`ThreeWayMerge` |
| `mapper` | 基于 MyBatis-Plus `BaseMapper` 的数据访问 | `UserMapper`、`StudentMapper`、`ClazzMapper`、`CourseMapper`、`BatchMapper`、`GradeMapper`、`ChangeLogMapper`、`StatusChangeMapper`、`SemesterMapper`、`StudentCourseMapper`、`GradeReviewMapper`、`LoginAttemptMapper` |
| `entity` / `dto` | 表映射与请求体 | `User`、`Batch`、`Grade` 等 |
| `common` | 统一响应、异常、角色守卫、统计口径 | `ApiResponse`、`ApiException`、`GlobalExceptionHandler`、`Guards`、`ScoreUtil`、`Stats` |
| `config` | 认证、配置、观测与启动任务 | `AuthInterceptor`、`AuthContext`、`TokenService`、`PasswordHasher`、`LoginAttemptService`、`MetricsInterceptor`、`SlowSqlInterceptor`、`WebConfig`、`SeedInitializer`、`NameReconciler` |

约定：

- 课程、批次、成绩与成绩复核等核心业务判定（版本冲突、已确认只读、整批校验、统计口径）在 service 完成。
- 业务中心（`RequestController`、`RegistrationController`、`InsightsController`）以及 `DeskController`、`AlgorithmController`、`MetricsController` 以 `JdbcTemplate` 直接查询/写入，角色守卫、行锁（`select ... for update`）、状态校验与 `@Transactional` 均在控制器内实现；`ProductionConsoleController`、`CustomErrorController` 属于 `controller` 包。
- 错误统一抛 `ApiException(httpStatus, code, message[, data])`，由 `GlobalExceptionHandler` 转为统一响应壳；`/api/**` 的鉴权失败由拦截器直接写 JSON，避免未知路径被转成错误页。
- 统计口径集中在 `common/ScoreUtil` 与 `common/Stats`：`null` 表示未录入，`0` 是合法成绩且计入不及格。
- 服务端按 `AuthContext`（当前请求的 username/role/displayName）判断资源归属，不信任客户端传入的身份；业务中心所有查询同样按 `AuthContext` 过滤。`algo` 包为纯计算方法，由 `AlgorithmController` 与 `ThreeWayMerge` 调用，不改动业务数据。

### 2.1 接口模块

| 模块 | 前缀 | 说明 |
|---|---|---|
| 认证 | `/api/auth` | 登录、退出、当前身份、修改口令 |
| 教师端 | `/api/teacher` | 概览聚合、联调全量数据 |
| 班级与学生 | `/api/classes`、`/api/students`、`/api/status-changes` | 班级归档、学生与学籍档案、转班、异动流水 |
| 课程与成绩 | `/api/courses`、`/api/changes` | 课程、批次、成绩读写、CSV、确认/退回、变更记录 |
| 学生端 | `/api/semesters`、`/api/student` | 学期、成绩、成绩单导出 |
| 成绩复核 | `/api/student/reviews`、`/api/teacher/reviews` | 学生提交/查询复核申请，任课教师核准（批次退回草稿并更正）/驳回，重新确认后自动完成 |
| 业务中心 · 申请审批 | `/api/requests` | 发布审核、成绩复核、休学/复学申请的提交、列表与审批决策 |
| 业务中心 · 选课与考试 | `/api/registration` | 名额设置、选退课、补考/重修报名与结果录入 |
| 业务中心 · 分析与帮扶 | `/api/insights` | 学期趋势、异常分布、低分预警与帮扶方案/反馈/结案 |
| 通知与权威合并 | `/api/desk` | 派生通知与已读状态（`read`）、冲突对比（`compare`）、服务端权威合并（`merge`） |
| 算法能力 | `/api/algo` | 统计排名、单元格 CRDT 合并、CSV 分析、学业风险、区间调度（只读） |
| 运行指标 | `/api/metrics` | 仅 admin：HTTP 耗时分布、JVM 堆与运行时长、最近慢 SQL 摘要 |
| 管理员 | `/api/admin` | 解锁账号、重置口令 |
| 探活 | `/api/health` | 数据库不可用返回 503，无需登录 |

详细路径、请求响应与错误码以 [api-contract.md](api-contract.md) 为准。

## 3. 请求链路

### 3.1 鉴权链路

1. `WebConfig` 把 `AuthInterceptor` 挂到 `/api/**`，排除 `/api/auth/login` 与 `/api/health`；`OPTIONS` 预检直接放行。
2. `AuthInterceptor#preHandle`：
   - 读取 `Authorization: Bearer <token>`，`TokenService#verify` 验签 HMAC-SHA256 与有效期；
   - 查 `t_user`：账号不存在或 `disabled` → 401；
   - 比较 token 内 `token_version` 与库中当前值，不一致（已退出/改密）→ 401；
   - `must_change_password = 1` 时只放行 `/api/auth/me`、`/api/auth/password`、`/api/auth/logout`，其余返回 403 `PASSWORD_CHANGE_REQUIRED`；
   - 写入 `AuthContext`，请求结束后 `afterCompletion` 清理，避免线程复用串身份。
3. 控制器调用 `Guards.admin()` / `teacher()` / `student()` 做角色守卫。`teacher()` 同时允许 `admin`。

### 3.2 成绩写入链路（核心）

`PUT /api/courses/{code}/batches/{klass}/grades`、确认、退回、加/移成员统一经过 `BatchService`：

```
请求 → 课程归属校验（非本人课程返回 404）
     → 读取批次当前版本 → 校验请求 version == 库中 version
     → 状态校验（confirmed 拒绝改分/移出）
     → 提交写入：UPDATE ... WHERE version = 读取时的版本（persist）
        若更新 0 行 → 409 VERSION_CONFLICT 并回滚
     → version + 1、savedAt/confirmedAt 更新、写 t_change
     → 返回最新 batch
```

- 版本检查与条件写入合在一起，防止「检查通过后被其他请求抢先提交」的后写覆盖先写。
- 确认 `confirm` 前做整批校验：存在未录入/非法值时返回 400 `INCOMPLETE` 与 `offenders`。
- 保存成功不改变 `status`，因此「保存 ≠ 公布」。
- 已确认批次加成员会自动退回 `draft` 并撤销公布。

### 3.3 CSV 链路

`GradeCsvService` 负责导出、预览、导入：

- 导出：UTF-8 BOM CSV，首行为批次标识 `XJT:<学期>,course:<课程>,batch:<批次ID>`，以 `= + - @` 开头的单元格加前缀 `'` 防公式注入。
- 预览/导入：先校验批次标识与目标批次一致（否则 400 `CSV_BATCH_MISMATCH`），再逐行校验学号姓名与批次成员匹配、分数为 0–100 整数；任意一处出错整份不写入。
- 导入沿用 `BatchService` 的版本校验、已确认只读与落库逻辑，空成绩行跳过且不清空已有分数与备注。

### 3.4 学生端查询链路

`StudentGradeService` 以学期和批次成员关系为准：

- 只返回 `confirmed` 批次的分数；草稿批次返回 `status=pending` 且 `score=null`；
- 备注、班均、排名、GPA 仅对已公布且合法的成绩统计；
- 跨学期快照表 `t_student_course` 在没有同课批次成员记录时兜底；
- 成绩单导出 `GET /api/student/transcript.csv` 仅本人可访问，未公布课程不输出分数与绩点。

### 3.5 成绩复核与业务中心链路

系统存在两条并行的复核路径，数据表与用途不同，不可混用：

| 路径 | 表 / 接口 | 流程 |
|---|---|---|
| 学生成绩复核闭环 | `t_grade_review`、`/api/student/reviews`、`/api/teacher/reviews` | 学生申请且理由 5–300 字 → 任课教师 `approve`（填写 0–100 新分与回复，批次退回草稿并更正该生成绩）或 `reject` → 教师重新确认批次后申请变为 `completed`；审计 `kind=review` |
| 业务中心申请审批 | `t_request`、`/api/requests` | 申请（`publish`/`review`/`suspended`/`enrolled`）→ 审批（`approved`/`rejected`）；发布审核通过不改变批次状态；`review` 通过调用 `BatchService.reopen` 撤回整批公布；休学/复学通过调用 `ClassService.updateEnrollment` 更新学籍并写异动 |

业务中心其余链路：

- 选课与考试（`RegistrationController`）：`t_offering` 保存每批次名额（0 表示停止选课）；学生 `join` 对批次行加锁后检查本班在读、名额未满与未选，插入空成绩 `t_grade` 与 `t_elective`，并递增批次版本；`drop` 仅删除本人选修且成绩、备注为空的记录；`makeup`/`retake` 写入 `t_exam` 单独记分，不回写原成绩。
- 分析与帮扶（`InsightsController`）：只统计 `confirmed` 且 `score is not null` 的成绩；`t_support` 按成绩行记录 `plan_text → feedback → outcome`，控制器校验角色与状态，冲突返回 409 `STATE`。
- 通知与合并（`DeskController`）：`GET /api/desk` 从业务数据派生提醒并读 `t_seen`；`POST /api/desk/read` 写 `t_seen`；`POST /api/desk/compare` 与 `/api/desk/merge` 对批次版本与单元格三方合并给出服务端权威决策（`ThreeWayMerge`），最终落库仍走版本号条件更新。

## 4. 启动任务与配置档

| 组件 | 作用域 | 说明 |
|---|---|---|
| `SeedInitializer` | `!mysql & !prod` | `t_user` 为空时才导入 `data-h2.sql`，之后重启不再覆盖业务数据 |
| `NameReconciler` | `!prod` | 启动时校正 `t_grade.student_name` 与 `t_student.name` 的不一致，幂等 |
| `schema-h2.sql` | 默认档 `sql.init.mode=always` | 全部 `IF NOT EXISTS`，H2 启动时自动补列 |
| `ProductionConsoleController` | `prod` | 屏蔽打包进来的联调页 `/console.html` |

配置档：

| Profile | 用途 | 关键差异 |
|---|---|---|
| 默认 | 本机演示/交付 | H2 文件库 `./data/xuejitai`，H2 控制台开启（仅本机），CORS 放行 5173 |
| `mysql` | 真实 MySQL | 连接信息来自 `XJT_DB_URL` / `XJT_DB_USERNAME` / `XJT_DB_PASSWORD`，`sql.init.mode=never` |
| `prod` | 生产基线 | 关闭 H2 控制台，CORS 为空，强制至少 32 字节独立 `XJT_AUTH_SECRET`，忽略故障模拟头 |
| `sqllog` | 排查 SQL | 仅打开 MyBatis SQL 日志 |

不要同时启用 `sqllog` 与频繁压测；SQL 日志会显著影响性能。配置项详见 [deployment.md](deployment.md)。

## 5. 前端结构

目录：`frontend-src/`，Vue 3 + Vite 6，构建产物输出到 `dist/` 后同步进 `src/main/resources/static/`。

| 层 | 文件 | 职责 |
|---|---|---|
| 页面 | `src/pages/*.vue` | 登录、教师首页、班级与学生、我的课程、课程工作台、我的成绩、无权限页；`DirectoryPage.vue` 为原型状态目录（MOCK 状态浏览，仅开发/原型用途） |
| 壳与组件 | `src/components/*.vue` | `AppShell`、`NotificationPanel`、`QuickFind`、`BusinessCenter`（业务中心弹窗，内含 `RegistrationPanel`、`InsightsPanel`）、`GradeCharts`、`StateSwitcher`、`BrandMark`、`Icon`、`ToastHost`、`modal.js` 等 |
| 服务 | `src/services/http.js`、`api.js` | `http.js` 封装 fetch 并归一化 `{code,message,data}`；`api.js` 封装登录、改密、会话 |
| 服务 | `src/services/remote.js`、`text.js` | 取数映射与写接口封装（含业务中心、复核、desk 合并）；`text.js` 把历史文案中的简单 HTML 标记降级为纯文本 |
| 服务 | `src/services/store.js` / `boot.js` | `store.mode`：启动探测 `/api/health`，可达进入 API 模式，不可达显示重试入口；开发可显式 `?mock=1` |
| 服务 | `src/services/review.js` | 原始三方合并口径对照（API 模式已由服务端 `ThreeWayMerge` + `/api/desk/merge` 产出权威决策，前端仅交互预览） |
| 服务 | `src/services/notifications.js`、`desk.js` | 通知统一入口：API 模式委托 `/api/desk` + `t_seen`，MOCK 模式内存推导，不写 localStorage |
| 服务 | `src/services/router.js` | 前端路由与权限跳转 |
| 状态 | `src/state/registry.js`、`src/data/mock.js` | MOCK 模式数据与页面状态 |
| 样式 | `src/styles/*.css` | 设计令牌、基础样式、页面与交互样式 |

交互约定：

- 页面只读 `store.data`，不直接调用 `fetch`，便于在 API 与 MOCK 两种模式间切换。
- 写操作以服务端响应为准：请求期间按钮置为待处理（pending），成功后提示并刷新数据；服务端拒绝时提示错误并重新拉取，不先提示成功。
- 最终确认前前端会先保存未保存成绩为草稿，但最终判定以服务端为准。

## 6. 部署拓扑

- 交付形态：`app.jar`（前后端一体）+ `jre/`（内置 Temurin JRE 8）+ 启动脚本，目标机器无需安装 Java、无需联网、无需数据库。
- 启动脚本在 8090 被其他进程占用时改用 8091，并等待 `/api/health` 就绪后打开浏览器。
- 预发布/生产：`--spring.profiles.active=mysql,prod`，由外部网关终止 HTTPS，应用同源托管前端页面。
- 详见 [deployment.md](deployment.md)。

## 7. 设计取舍摘要

完整记录见 [decisions.md](decisions.md)，摘要：

- 停留在 Spring Boot 2.7 / Java 8：本机与随包 JRE 均为 Java 8。
- 无状态 HMAC token + 账号 `token_version` 吊销，不引入会话表。
- 业务判定全部放在服务端，前端本地变更只作为交互优化；合并决策与通知已读均已后移（见 [algorithms.md](algorithms.md)）。
- 批次写入统一使用版本号条件更新；冲突时由服务端 `/api/desk/merge` 产出权威合并方案，前端只做交互预览。
- H2 与 MySQL 保持表结构同构，靠追加式脚本而非框架迁移管理 MySQL 变更。

## 2026-12-29 业务中心契约与回归

DeskController.compare 只返回快照差异，前端冲突处理走 merge，最终保存仍校验版本。RequestController 通过 ClassService 和 BatchService 在审批事务内执行学籍更新或撤销公布。RegistrationController 和 InsightsController 分别锁批次与可见成绩行。读写边界见[契约](api-contract.md)第 9.4 节。

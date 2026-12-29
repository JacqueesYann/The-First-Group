# 学绩台安全说明

| 项目 | 内容 |
|---|---|
| 文档版本 | v1.5 |
| 更新时间 | 2026-12-23 |
| 适用版本 | 1.5.0 |
| 相关文档 | [architecture.md](architecture.md)、[deployment.md](deployment.md)、[risk-register.md](risk-register.md) |

本文说明系统已实施的安全机制、角色权限矩阵与尚未覆盖的残留风险。机制描述与当前代码对应位置一致；残留风险不做「已解决」表述。

## 1. 认证与会话

| 机制 | 实现位置 | 说明 |
|---|---|---|
| 口令哈希 | `config/PasswordHasher` | PBKDF2-HMAC-SHA256，120 000 次迭代，16 字节随机盐，256 位输出，存储格式 `pbkdf2$迭代次数$盐$哈希` |
| 旧明文兼容 | `PasswordHasher#matches/#isLegacy` | 旧库明文口令仍可登录，登录成功后自动升级为哈希 |
| 初始口令 | `ClassService` + `PasswordHasher#randomPassword` | 新建学生账号时生成 10 位随机数字口令，在创建响应中一次性返回；同时置 `must_change_password = 1` |
| 强制改密 | `AuthInterceptor` | `must_change_password = 1` 的账号只允许 `/api/auth/me`、`/api/auth/password`、`/api/auth/logout`，其余返回 403 `PASSWORD_CHANGE_REQUIRED` |
| 修改口令 | `AuthService` | 校验原口令；新口令 6–32 位且不能与原口令或初始口令 `123456` 相同；成功后 `token_version + 1`，旧 token 全部失效并返回新 token |
| token | `config/TokenService` | 无状态 HMAC-SHA256 签名，载荷 `username|role|过期时间|token_version`，默认有效期 12 小时；验签使用常量时间比较 |
| 吊销 | `AuthInterceptor` + `t_user.token_version` | 退出登录、改口令、管理员重置口令时版本 +1，该账号所有设备的旧 token 立即失效；无会话表 |
| 停用账号 | `AuthInterceptor` | token 有效但账号 `disabled` 仍返回 401 |
| 登录失败锁定 | `config/LoginAttemptService` | 同一登录名连续失败 5 次锁定 5 分钟（可配），锁定期间正确口令也拒绝，返回 429 `TOO_MANY_ATTEMPTS`；成功登录清零。已存在账号的失败次数与锁定时间以 `t_user.failed_attempts / locked_until` 为准，不存在的登录名写入 `t_login_attempt`，两者均用原子递增 SQL 更新，多实例共享；登录名大小写不敏感 |
| 防账号探测 | `LoginAttemptService` | 不存在的登录名同样计数与锁定；登录名统一小写，大小写不能绕过 |

## 2. 授权模型

角色来自数据库 `t_user.role`，不按登录名格式推断。守卫统一由 `common/Guards` 实现，越权返回中性 403。

| 接口组 | teacher | admin | student |
|---|---|---|---|
| `/api/auth/*`（me/password/logout） | 本人 | 本人 | 本人 |
| `/api/teacher/*`（教师聚合） | 本人课程/授权班级 | 同教师（未分班名单与学籍流水字段返回空数组） | 403 |
| `/api/classes` 读取、`/api/classes/{name}/students` | 仅负责班级或已有教学批次关联的班级 | 允许 | 403 |
| 班级创建/改名/归档、新增学生 | 403 | 允许 | 403 |
| `/api/students/{no}` 改名、转班、学籍编辑、`/api/status-changes`、未分班名单 | 403（仅 admin 可写学籍） | 允许 | 403 |
| `/api/courses`、批次、成绩、CSV、确认/退回、课程审计 | 仅本人名下课程；非本人课程统一返回 404 | 仅本人任课课程（不能改其他教师成绩） | 403 |
| `/api/semesters`、`/api/student/*` | 403 | 403 | 仅本人数据 |
| `/api/requests`（列表/提交/审批） | 本人申请；审批仅限指派给本人的 `review`（该批次任课教师）；可提交 `publish`（本人草稿批次） | 可见 `handler=本人` 或 `kind<>'review'` 的记录；审批 `publish`/`suspended`/`enrolled`；不能审批本人申请 | 仅本人申请；可提交 `review`/`suspended`/`enrolled` |
| `/api/registration`（列表/写操作） | 本人任课批次：查询、设置名额、录入补考/重修结果；非本人批次返回 404 | 同教师（仅本人任课批次） | 本人：查询、选退课、补考/重修报名 |
| `/api/insights`（列表/跟进） | 本人任课课程：查询、`plan`/`close` | 同教师 | 本人：查询、`reply`；他人成绩返回 404 |
| `/api/student/reviews`、`/api/teacher/reviews` | 仅本人任课课程的复核可核准/驳回；非本人课程 404 | 同教师 | 仅本人申请与提交 |
| `/api/desk`、`/api/desk/read`、`/api/desk/compare`、`/api/desk/merge` | 教师本人课程；`read` 仅写本人账号 | 同教师 | `GET /api/desk` 与 `read` 限本人数据；`compare`/`merge` 返回 403 |
| `/api/algo/*` | `stats`/`cell-merge`/`csv-analyze`/`schedule` 仅教师（含 admin）；`risk` 限本人课程 | 同教师 | 仅 `risk` 本人数据；其余返回 403 |
| `/api/metrics` | 403 | 允许（仅 admin） | 403 |
| `/api/admin/*` | 403 | 允许 | 403 |
| `/api/health`、`/api/auth/login` | 无需登录 | 无需登录 | 无需登录 |

补充规则：

- 不存在与无权访问的资源统一返回 404 `NOT_FOUND`，不泄漏资源是否存在。
- 管理员账号不自动授予，由数据库维护者核准后执行参数化 SQL 更新单个账号；授权/撤销均递增 `token_version` 使旧会话失效。
- 审计表 `t_change` 按 `course_owner` 隔离教师可见范围；`t_change`、`t_status_change` 只插入，无更新/删除接口。`t_change.kind` 覆盖 `score` 改分 / `batch` 批次与成员 / `auth` 账号 / `review` 成绩复核（含申请审批与重新确认完成）。
- 管理员解锁与重置口令写入账号审计（`kind = auth`）。
- **审批边界**：任何人不可审批本人提交的申请（403）；`review` 仅该批次任课教师可审批，其他教师统一返回 404；`publish`/`suspended`/`enrolled` 仅学籍管理员可审批（普通教师 403）。同事项、同申请人、同批次仅允许一条待处理申请（`pending_key` 唯一，重复 409 `PENDING`）；已处理 409 `CLOSED`；批次版本变化 409 `STALE`。
- **业务中心状态机**：名额不能小于已选人数；仅本班在读学生可选；退课仅限本人选修且未录入分数与备注；补考/重修结果仅可录入一次且不回写原成绩；帮扶按 `plan → reply → close` 逐级推进。所有写入对批次/申请/成绩行加锁并校验状态，重复或跳步返回 409（`UNAVAILABLE`/`PENDING`/`CLOSED`/`EXISTS`/`STATE`）。

## 3. 传输与浏览器侧

| 项 | 现状 |
|---|---|
| CORS | 默认只放行本机 Vite 开发源 `http://localhost:5173` 与 `http://127.0.0.1:5173`（`xjt.cors.allowed-origins` 可配，置空即不开放）；`prod` 档为空 |
| 同源托管 | 前端由后端同源托管，生产不需要跨域 |
| token 存放 | 前端存于 `sessionStorage`（单标签页会话），不写 Cookie，因此没有 Cookie 自动携带带来的 CSRF 面；请求统一通过 `Authorization: Bearer` 头 |
| XSS | 页面按 Vue 模板渲染文本，不拼接 HTML；无内联第三方脚本 |
| 调试入口 | H2 控制台仅本机可访问（`web-allow-others: false`），`prod` 档关闭；`/console.html` 在 `prod` 档返回 404 |
| 故障模拟 | `X-Simulate-Failure` 请求头仅在非生产档生效，`prod` 忽略 |
| 健康探测 | `/api/health` 不返回连接串、驱动异常或数据库账号等细节 |

## 4. 输入与文件处理

- 所有写接口在服务端重新校验：分数必须是 0–100 的整数（`null` 表示未录入，`0` 为合法分数），非法值整单拒绝并返回 `offenders`；已确认批次只读；版本号不一致返回 409。
- CSV 导出对以 `= + - @` 开头的文本单元格加前缀 `'`，防止被 Excel 当作公式执行。
- CSV 导入限制 1MB / 2000 行；文件首行必须携带批次标识，缺失或不匹配返回 400 `CSV_BATCH_MISMATCH`，阻止跨学期、课程、批次误导入；非空分数按学号与批次名单中的姓名双重核对，错人返回 400 `ROSTER_MISMATCH`；任意一处错误整份不写入。
- 学期、课程、批次等路径参数与请求体经校验，非法值返回 400 或 404。
- 业务中心申请/处理意见、帮扶内容等文本字段限定 1–300 字并去除首尾空白；`kind`、`state`、`op`、`action` 均按白名单枚举校验；名额与成绩值限定为非负整数并在服务端复核范围（名额 0–9999、补考/重修结果 0–100）。
- 统一响应壳与 `GlobalExceptionHandler` 收敛异常输出，未知路径不会返回堆栈或框架错误页。

## 5. 数据保护

- 生产库初始化数据来自学校批准名单，演示种子（`02-seed.sql`、`data-h2.sql`）只用于隔离验收库。
- 生产不执行初始化 SQL、演示种子或姓名批量校正；`prod` 档要求注入至少 32 字节独立 `XJT_AUTH_SECRET`，否则拒绝启动。
- 应用数据库账号仅授予目标库 `SELECT`、`INSERT`、`UPDATE`、`DELETE`，初始化与迁移由维护账号单独执行。
- 跨主机数据库连接应配置 TLS；应用不在进程内终止 HTTPS，由预发布/生产网关提供。
- 学生成绩、学号、姓名属于个人信息：系统不向第三方发送数据，无遥测与统计埋点；演示环境账号口令 `123456` 不得用于真实数据环境。

## 6. 已知残留风险与边界

| 风险 | 现状说明 | 建议 |
|---|---|---|
| 登录失败锁定可被用于账号干扰 | 已存在账号用 `t_user`、不存在账号用 `t_login_attempt`，两者均为共享数据库状态并原子递增；按登录名统计意味着他人可故意输错使某账号临时锁定 | 教学系统可接受；需要时改为按 IP + 账号组合或缩短锁定时长 |
| 按登录名锁定可被利用 | 他人故意输错可把某账号锁 5 分钟 | 教学系统可接受；需要时改用按 IP + 账号组合，或缩短锁定时长 |
| 不区分设备吊销 | 退出/改密使该账号所有设备的 token 失效 | 需要单设备管理时引入会话表 |
| token 有效期与密钥 | 默认 12 小时；`prod` 强制独立密钥，但未做密钥轮换 | 按学校策略缩短 TTL 或定期轮换并重新登录 |
| 密码复杂度 | 仅限制长度 6–32 位及不等于初始口令 | 如纳入统一身份认证，改为目录服务或 SSO |
| 无多因素认证 | 仅账号口令 | 高敏场景在上游网关增加第二因子 |
| 管理员授权依赖人工 SQL | 无界面授权，避免任一教师均可提权 | 保持流程并留存授权审批记录 |
| 无防病毒/内容扫描 | CSV 仅做文本校验与公式注入防护 | 限制上传来源，不在服务器端自动打开导出文件 |
| 本地 H2 演示档 | 演示密钥默认值会告警而非拒绝启动 | 生产必须使用 `prod` 档并注入密钥 |
| 数据传输加密 | 应用本身不终止 TLS | 预发布/生产网关强制 HTTPS，跨主机数据库启用 TLS |
| 数据静态加密 | 未做磁盘/字段级加密，依赖主机与数据库自身加密能力 | 由部署环境提供磁盘加密与备份加密 |
| 个人信息合规 | 仅有最小化收集与不对外传输的约定 | 接入真实数据前补隐私告知与留存期限约定 |
| 业务中心越权与状态机绕过 | 审批按角色与归属过滤并禁止审批本人；选课名额、退课、补考结果、帮扶进度均对相关行加锁并校验前置状态（冲突 409）；已由 `ApiIntegrationTest` 与 `ConcurrencyTest` 覆盖主要路径 | 新增业务中心接口时同步补充越权与并发用例；定期复核控制器内 `JdbcTemplate` 查询是否都带 `AuthContext` 过滤 |
| 成绩复核双入口混淆 | 学生端 `t_grade_review`（教师核准更正单人成绩）与申请中心 `t_request` 的 `review`（教师通过后整批退回草稿）同时存在，权限与效果不同 | 契约、用户手册与演示脚本已分别说明；界面文案区分「申请复核」与业务中心「成绩复核」 |

## 2026-12-29 业务中心契约与回归

通知编号只校验格式，不能当作资源访问凭证。t_seen.account 来自认证上下文。管理员可以处理非复核申请，课程数据仍按任课归属过滤。待发布预览为版本匹配的实时查询，禁止以返回空数组推断该班没有学生。详见[权限矩阵](api-contract.md)第 9.4 节。

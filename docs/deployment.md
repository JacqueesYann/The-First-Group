# 学绩台部署与运维手册

| 项目 | 内容 |
|---|---|
| 文档版本 | v1.5 |
| 更新时间 | 2026-12-23 |
| 适用版本 | 1.5.0 |
| 相关文档 | [architecture.md](architecture.md)、[database.md](database.md)、[security.md](security.md)、[testing.md](testing.md)、[ui-screenshot-guide.md](ui-screenshot-guide.md) |

## 1. 交付形态

交付包组成：

| 文件/目录 | 作用 |
|---|---|
| `app.jar` | 前后端一体的可执行包，静态页面已打进 `src/main/resources/static` |
| `jre/` | 内置 Temurin JRE 8，目标机器无需安装 Java |
| `启动系统.cmd` / `launcher.cmd` | 一键启动并打开浏览器；8090 被其他进程占用时改用 8091 |
| `db/mysql/` | MySQL 建表、种子与追加式迁移脚本（含业务中心增量脚本 `05-academic-workflows.sql`） |
| `data/`（首次运行生成） | H2 数据文件目录，已在 `.gitignore` 中 |

目标机器无需安装 Java、无需联网、无需数据库。启动脚本会等待 `/api/health` 返回 200 后打开 `http://localhost:8090`（或 8091）。

## 2. 配置项

### 2.1 环境变量

| 变量 | 必填场景 | 说明 |
|---|---|---|
| `XJT_AUTH_SECRET` | `prod` 必填 | token 签名密钥；`prod` 要求非演示值且不少于 32 字节，否则拒绝启动 |
| `XJT_DB_URL` | `mysql` / `mysql,prod` | JDBC URL，如 `jdbc:mysql://host:3306/xuejitai?useSSL=true` |
| `XJT_DB_USERNAME` | `mysql` / `mysql,prod` | 数据库应用账号（仅授予目标库 CRUD 权限） |
| `XJT_DB_PASSWORD` | `mysql` / `mysql,prod` | 数据库应用账号口令 |

### 2.2 应用配置（`src/main/resources/application*.yml`）

| 配置 | 默认值 | 说明 |
|---|---|---|
| `server.port` | `8090` | 服务端口 |
| `spring.datasource.url` | `jdbc:h2:file:./data/xuejitai;MODE=MySQL;DATABASE_TO_LOWER=TRUE;CASE_INSENSITIVE_IDENTIFIERS=TRUE;AUTO_SERVER=TRUE;WRITE_DELAY=0` | H2 文件库 |
| `spring.sql.init.mode` | `always` | 默认档每次启动执行 `schema-h2.sql`（幂等）；`mysql` / `prod` 为 `never` |
| `spring.h2.console.enabled` | `true` | 仅本机访问（`web-allow-others: false`）；`prod` 关闭 |
| `xjt.cors.allowed-origins` | `http://localhost:5173,http://127.0.0.1:5173` | 留空则不开放跨域；`prod` 为空 |
| `xjt.auth.secret` | `${XJT_AUTH_SECRET:xuejitai-demo-secret-2026}` | 演示密钥启动时会告警 |
| `xjt.auth.ttl-hours` | `12` | token 有效期（小时） |
| `xjt.auth.max-failures` | `5` | 同一登录名连续失败上限 |
| `xjt.auth.lock-minutes` | `5` | 锁定时长（分钟） |
| `xjt.auth.require-secret` | `false`（`prod` 为 `true`） | 强制独立密钥 |
| `xjt.auth.allow-simulated-failure` | `true`（`prod` 为 `false`） | 是否接受 `X-Simulate-Failure` 故障模拟头 |
| `xjt.metrics.slow-sql-ms` | `200` | 超过该耗时的 SQL 记入 `/api/metrics` 的 `slowSql` 摘要（不含参数值） |
| `mybatis-plus.*` | 见 yml | 下划线转驼峰、雪花主键、默认关闭 SQL 日志 |

### 2.3 Profile 组合

| Profile | 启动方式 | 说明 |
|---|---|---|
| 默认 | 双击 `启动系统.cmd` 或 `java -jar app.jar` | H2 演示/交付 |
| `mysql` | `--spring.profiles.active=mysql` | 外部 MySQL，脚本手工初始化 |
| `prod` | `--spring.profiles.active=prod` | 生产基线，关闭调试入口、收敛跨域、强制密钥 |
| `mysql,prod` | `--spring.profiles.active=mysql,prod` | 生产部署 |
| `sqllog` | 叠加 `--spring.profiles.active=sqllog` | 排查时临时打开 MyBatis SQL 日志 |

## 3. 开发与构建

环境要求见 [CONTRIBUTING.md](../CONTRIBUTING.md)。

日常开发（推荐前后端分开）：

```powershell
# 终端 A：后端
mvn spring-boot:run

# 终端 B：前端（Vite 热更新，/api 代理到 8090）
cd frontend-src
npm ci
npm run dev
```

打交付包（在仓库根目录执行）：

```powershell
cd frontend-src
npm ci
npm run build
cd ..
# 同步前端产物到后端静态目录，保留 console.html
Remove-Item src\main\resources\static\assets\* -Force -ErrorAction SilentlyContinue
Copy-Item -Force frontend-src\dist\index.html src\main\resources\static\index.html
Copy-Item -Force frontend-src\dist\assets\* src\main\resources\static\assets\

mvn package -DskipTests
# 启动脚本只认根目录 app.jar，必须覆盖交付副本
Copy-Item -Force target\xuejitai-backend-1.5.0.jar app.jar
```

注意：

- PowerShell 下 JVM 参数需加引号：`java "-Dfile.encoding=UTF-8" -jar target/xuejitai-backend-1.5.0.jar`。
- 换包前先关闭旧的「Xuejitai server」窗口，避免 8090 被占用；浏览器建议 Ctrl+F5。
- 只生成 `target/*.jar` 而不覆盖 `app.jar` 时，双击启动仍是旧版本。

## 4. 数据库部署

### 4.1 H2（默认）

- 首次启动自动建表并导入种子（`SeedInitializer` 仅在 `t_user` 为空时导入）。
- 数据落在 `data/`；删除 `data/` 再启动即回到初始种子。
- 备份：停止应用后复制整个 `data/` 目录。
- H2 控制台：`http://localhost:8090/h2-console`，JDBC URL 填 `jdbc:h2:file:./data/xuejitai`，用户 `sa`，口令空；`prod` 档已关闭且关闭后返回 404。

### 4.2 MySQL 全新初始化

1. 由维护账号依次执行 `db/mysql/01-schema.sql`（会重建表）、`db/mysql/02-seed.sql`（演示种子，生产环境应替换为学校批准的初始化数据）。
2. 为应用创建专用读写账号，仅授予目标库 `SELECT`、`INSERT`、`UPDATE`、`DELETE`。
3. 设置 `XJT_DB_URL`、`XJT_DB_USERNAME`、`XJT_DB_PASSWORD`，启动加 `--spring.profiles.active=mysql`（生产叠加 `prod`）。

### 4.3 MySQL 旧库升级

先备份并在副本演练，再选择目标库，由具备 `ALTER` / `CREATE` 权限的维护账号按完整文件名依次执行：

1. `db/mysql/03-grade-remark.sql`（补 `t_grade.remark`）
2. `db/mysql/04-upgrade-1.2.sql`（补 `t_user.failed_attempts/locked_until`、`t_class.owner_no`、`t_student.owner_no`、`t_course.credits`）
3. `db/mysql/05-upgrade-login-attempt.sql`（补未知账号限流表 `t_login_attempt`）
4. `db/mysql/06-upgrade-grade-review.sql`（补成绩复核申请表 `t_grade_review`）
5. `db/mysql/05-academic-workflows.sql`（业务中心增量：新建 `t_seen`、`t_request`、`t_offering`、`t_exam`、`t_elective`、`t_support` 6 张表）

> **编号提醒**：`05-academic-workflows.sql` 与 `05-upgrade-login-attempt.sql` 同为 `05-` 前缀、内容互不重叠。不要按数字前缀排序猜测顺序，务必按上面的完整文件名执行；也可以把业务中心脚本放在最后一步。H2 旧库无需手工迁移，启动时 `schema-h2.sql` 会自动补表。

执行后核对：

- 负责教师 `owner_no` 是否已分配（新增列默认空串），课程学分 `credits` 是否与教务一致（新增列默认 2）；
- 原分数与备注是否完整；
- 表是否存在：`t_login_attempt`、`t_grade_review`、`t_seen`、`t_request`、`t_offering`、`t_exam`、`t_elective`、`t_support`；
- 重启应用后回查成绩、批次、学生端展示，以及业务中心（申请审批、选课与考试、分析与帮扶）接口是否正常返回。

以上脚本均只补缺失列/建缺失表、可重复执行；已存在但类型不符的列需单独评估。旧库禁止重跑 `01-schema.sql`（会 DROP 重建全部表）。MySQL DDL 自动提交，整库回退只能从备份恢复。业务中心增量脚本本轮尚未在 MySQL 上实测（README 已注明），接入真实库前务必先在副本演练。

### 4.4 旧库批次缺少学期映射

使用 JDK 17 运行 `tools/BatchTermMigration.java`，classpath 提供对应 JDBC 驱动：

```powershell
$driver = 'C:\path\to\h2-2.1.214.jar'
$url = 'jdbc:h2:file:./data/xuejitai;MODE=MySQL;DATABASE_TO_LOWER=TRUE;CASE_INSENSITIVE_IDENTIFIERS=TRUE;IFEXISTS=TRUE'
$env:XJT_DB_USER = 'sa'
java -cp $driver tools/BatchTermMigration.java $url report pending-batches.tsv
# 审核后另存为 confirmed-batches.tsv，为每行填写 semester_id
java -cp $driver tools/BatchTermMigration.java $url apply confirmed-batches.tsv
```

MySQL 使用 Connector/J 与现有 JDBC URL，凭证经 `XJT_DB_USER` / `XJT_DB_PASSWORD` 传入。缺少映射、未知学期、重复映射、越界成绩或孤儿批次关系会阻止升级。完成后核对批次、成员与成绩数量再启动新版。

## 5. 生产环境要求

- 由维护账号完成 SQL 初始化或旧库迁移；应用账号使用独立凭据并遵循最小权限。
- 生产库初始化资料来自学校批准数据，演示种子仅用于隔离验收库；生产启动不执行初始化 SQL、演示种子或姓名批量校正。
- 通过环境注入 `XJT_DB_URL`、`XJT_DB_USERNAME`、`XJT_DB_PASSWORD`、`XJT_AUTH_SECRET`；密钥独立随机生成且至少 32 字节。
- 跨主机连接配置数据库 TLS；在预发布网关验证 HTTPS。
- 管理员授权：系统不自动授权，由数据库维护者核准已改初始口令的教师账号后执行参数化 SQL
  `UPDATE t_user SET role='admin', token_version=COALESCE(token_version,0)+1 WHERE username=? AND role='teacher' AND status='active'`，
  核对影响行数为 1 后重新登录；撤销时对调角色并同样递增版本号。演示库与生产库分开管理。
- 健康探测 `/api/health` 数据库不可用时返回 503，可直接接入存活探针。
- 运行观测：管理员登录后可访问 `GET /api/metrics` 获取 HTTP 耗时分布（count/errors/avg/p50/p90/p95/p99/max）、JVM 堆与运行时长、最近 50 条慢 SQL 摘要（不含参数值，阈值 `xjt.metrics.slow-sql-ms` 默认 200 ms），详见 [performance-observability.md](performance-observability.md)。非管理员访问返回 403。
- 多实例部署：各实例指向同一数据库、使用相同 `XJT_AUTH_SECRET`；登录失败计数、通知已读、复核与业务中心状态均以数据库为准，不依赖进程内状态。验证方式见 `tools/multi-instance-check.py`。
- 调试入口：`prod` 档关闭 `/console.html` 与 H2 控制台，并忽略 `X-Simulate-Failure` 请求头。

## 6. 升级与回滚

| 对象 | 升级方式 | 回滚 |
|---|---|---|
| 应用包 | 替换 `app.jar` 后重启；H2 默认档启动自动补列 | 换回上一版 `app.jar`；若新版本已改表结构，需确认旧版可兼容或回退数据目录备份 |
| MySQL 结构 | 先执行追加式迁移脚本，再启动新版 | DDL 自动提交，从升级前备份整库恢复 |
| 前端页面 | 重新构建并同步到 `static/` 后重新打包 | 同应用包回滚 |

## 7. 验证与冒烟

| 工具 | 用途 | 注意 |
|---|---|---|
| `python tools/api-smoke-test.py <base_url>` | 按契约逐条断言主流程 | 会写入数据，只用于隔离库；`--production` 用于生产配置样本库 |
| `node tools/mysql-check.mjs` | 在隔离 MySQL 实例验证初始化、旧表迁移、`mysql,prod` 启动、并发与重启持久性 | 需 Node.js 20+、MySQL 8.4；默认路径 `C:/Program Files/MySQL/MySQL Server 8.4/bin`，可用 `MYSQL_BIN` 覆盖 |
| `python tools/load-test.py <base_url> --jar target/xuejitai-backend-1.5.0.jar --h2-jar <H2驱动jar> --db-dir target/lt --port 18092 --fresh` | 隔离 H2 负载压测（2000 学生 / 2000 行 CSV / 200 并发） | 脚本自行启停隔离实例；加 `--mysql-bin <MySQL bin 目录> --db-port 3307` 切换隔离 MySQL 8.4 做同参数对比 |
| `python tools/multi-instance-check.py --jar target/xuejitai-backend-1.5.0.jar --h2-jar <H2驱动jar> --db-dir target/multi-lt --fresh` | 两进程共享同一 H2 文件库，验证已存在/未知账号登录失败与锁定跨实例一致 | 会写入隔离库；结果格式见 [multi-instance-report.md](multi-instance-report.md) |
| `node frontend-src/e2e.mjs app.jar` | Playwright 浏览器端到端回归 | 需先安装 Chromium，或设 `XJT_BROWSER=chrome` |
| `node tools/capture-ui-screenshots.mjs app.jar` | 采集用户手册 14 张界面截图到 `docs/images/ui/` | 使用隔离 H2 实例；本机有 Chrome 时设 `XJT_BROWSER=chrome`；规范见 [ui-screenshot-guide.md](ui-screenshot-guide.md) |
| `mvn verify -DverifyApiCoverage=true` | Java 测试 + 接口路由覆盖 | 明细输出到 `target/api-coverage.txt` |
| 管理员访问 `GET /api/metrics` | 运行观测快照（耗时分布 / JVM / 慢 SQL） | 需管理员 token；示例见 [performance-observability.md](performance-observability.md) |

最近一次结果见 [acceptance-rubric.md](acceptance-rubric.md)。

## 8. 故障排查

| 现象 | 原因 | 处理 |
|---|---|---|
| 双击后端口不是 8090 | 8090 被其他进程占用，脚本改用 8091 | 关闭占用进程或直接使用 8091 |
| 启动窗口提示 90 秒内未就绪 | 路径含特殊字符、包不完整或 JRE 损坏 | 检查完整解压（含 `jre/`）；查看最小化窗口日志；脚本会回退到 `JAVA_HOME` 或 `PATH` 的 Java |
| 双击仍是旧界面 | 只更新了 `target/*.jar` 或 `static/`，未覆盖 `app.jar` | 重新打包并覆盖根目录 `app.jar`，关闭旧进程后重启，浏览器 Ctrl+F5 |
| H2 控制台报 `数据库 not found` | 使用了默认 `jdbc:h2:~/test` | JDBC URL 改为 `jdbc:h2:file:./data/xuejitai`，用户 `sa`，口令空 |
| `prod` 启动即退出 | 未设置 `XJT_AUTH_SECRET` 或长度不足 32 字节 | 注入独立随机密钥后重启 |
| `/h2-console` 或 `/console.html` 返回 404 | `prod` 档已关闭调试入口 | 预期行为 |
| `/api/health` 返回 503 | 数据库不可用 | 检查连接串、账号权限与网络/TLS 配置 |
| 页面数据与预期不符 | 演示操作修改了库数据 | 停止应用、删除 `data/` 后重启回到初始种子（仅演示环境） |

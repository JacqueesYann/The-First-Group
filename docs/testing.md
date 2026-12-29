# 学绩台测试说明

| 项目 | 内容 |
|---|---|
| 文档版本 | v1.5 |
| 更新时间 | 2026-12-23 |
| 相关文档 | [acceptance-rubric.md](acceptance-rubric.md)、[api-test-report.md](api-test-report.md)、[ui-screenshot-guide.md](ui-screenshot-guide.md)、[user-stories.md](user-stories.md)、[api-contract.md](api-contract.md) |

最近一次执行结果以 [api-test-report.md](api-test-report.md) 与 [acceptance-rubric.md](acceptance-rubric.md) 为准；本文只描述测试资产、运行方式与覆盖边界。

## 1. 测试分层

| 层级 | 资产 | 运行命令 | 覆盖目标 |
|---|---|---|---|
| 单元测试 | `ScoreRulesTest`、`StatsTest`、`PasswordHasherTest`、`TokenServiceTest` | 随 `mvn test` / `mvn verify` 执行 | 成绩判定边界、统计口径、口令哈希与旧明文兼容、token 签名/过期/版本 |
| 服务测试 | `GradeCsvServiceTest` | 同上 | CSV 导出格式、BOM、防公式注入、GBK/UTF-8 导入、整份校验、版本与只读约束 |
| 控制器测试 | `HealthControllerTest` | 同上 | 探活正常与数据库不可用时 503 |
| 算法单元测试 | `CellCrdtTest`、`AlgorithmSuiteTest` | 同上 | 向量时钟与 LWW-Register CRDT 全排列收敛、三种并列排名与分位数、Welford 增量统计、编辑距离与模糊列映射/IQR 离群、趋势与窗口异常、稳定匹配与图着色、`ThreeWayMerge` 服务端权威三方合并 |
| 集成测试 | `ApiIntegrationTest` | 同上 | 内嵌 H2 + 真实种子，覆盖登录与改密、已存在/未知账号共享限流与锁定、角色越权、成绩保存/确认/退回、成员变更、学籍编辑与流水、业务中心（`/api/requests`、`/api/registration`、`/api/insights` 的审批状态机、选课名额与帮扶闭环）、成绩复核闭环、五个 `/api/algo/*` 算法端点、`GET /api/metrics` 运行观测、`/api/desk/merge` 服务端权威合并与通知后端已读、学生公布口径；每个用例事务回滚 |
| 数据库迁移测试 | `H2SchemaUpgradeTest` | 同上 | H2 追加式幂等升级脚本重复执行 |
| 并发测试 | `ConcurrencyTest` | 同上 | 6 线程同版本并发保存只允许 1 个成功、其余 409 |
| 路由覆盖 | `ApiCoverage`（`-DverifyApiCoverage=true` 启用） | `mvn verify -DverifyApiCoverage=true` | 校验每条 Spring 路由存在 2xx 成功路径，明细写入 `target/api-coverage.txt` |
| 代码覆盖率 | `pom.xml` 中的 `jacoco-maven-plugin 0.8.12` | 随 `mvn verify` 生成 | 行/分支/方法覆盖率报告输出到 `target/site/jacoco`，CI 上传 `jacoco-report` artifact |
| 并发与负载压测 | `tools/load-test.py` | `python tools/load-test.py <base_url> --jar ... --h2-jar ... --fresh` | 隔离实例建 2000 名学生、2000 行 CSV 导入耗时、200 并发同版本保存的 200/409 分布；`--mysql-bin` 切换隔离 MySQL 8.4 做同参数对比；脚本生成的原始报告写入 `target/load-test-report.md` 或 `target/load-test-mysql-report.md` |
| 多实例一致性 | `tools/multi-instance-check.py` | `python tools/multi-instance-check.py --jar ... --h2-jar ... --fresh` | 两进程共享同一 H2 文件库，验证已存在账号与未知账号的登录失败/锁定跨实例一致、清零后恢复 |
| 前端单元测试 | `frontend-src/review.test.js` | `node --test frontend-src/review.test.js` | 原始口径 `review.js` 的逐字段三方合并（保留零分与清空、跳过同值、隔离双方修改、移出与改名、已公布不重放、分数与备注独立合并）；API 模式下权威合并已后移到服务端 `ThreeWayMerge`，此单测仅作 MOCK/原始口径对照 |
| 浏览器端到端 | `frontend-src/e2e.mjs` | `node frontend-src/e2e.mjs app.jar` | 随包 JRE + 隔离 H2 上验证双窗口冲突、刷新备注、跨学期 CSV 拦截、导入回查、学生草稿隔离、390px 查分与成绩单下载 |
| UI 截图采集 | `tools/capture-ui-screenshots.mjs` | `node tools/capture-ui-screenshots.mjs` | 隔离 H2 启动 `app.jar`，按 [ui-screenshot-guide.md](ui-screenshot-guide.md) 采集 14 张界面图到 `docs/images/ui/`，用于 [user-guide.md](user-guide.md) 配图 |
| 接口冒烟 | `tools/api-smoke-test.py` | `python tools/api-smoke-test.py <base_url>` | 按契约逐条断言主流程与主要错误码；`--production` 用于生产配置样本库 |
| 真实 MySQL 验证 | `tools/mysql-check.mjs` | `node tools/mysql-check.mjs` | 隔离 MySQL 8.4 实例：初始化、旧表迁移脚本重复执行、`mysql,prod` 启动、并发、重启持久性 |
| 持续集成 | `.github/workflows/verify.yml` | 推送或 PR 自动触发 | 前端构建与单测 → Maven verify（含覆盖检查）→ Playwright 回归 → 启动打包产物跑冒烟，上传 jar 与覆盖报告 |

测试用例类位置：`src/test/java/com/xuejitai/`（`common/`、`config/`、`controller/`、`service/`、`algo/` 子包与根包集成测试）。

## 2. 测试数据与环境

- Java 集成测试使用内嵌 H2 与真实种子数据，每个用例事务回滚，不污染数据文件。
- `e2e.mjs` 启动独立内存库与随机本机端口，退出时关闭浏览器与应用；本机有 Chrome 时可设 `XJT_BROWSER=chrome` 并跳过 Chromium 安装。
- `api-smoke-test.py`、`mysql-check.mjs`、`load-test.py`、`multi-instance-check.py` **会写入数据**，只能对隔离实例执行；跑完冒烟后删除根目录 `data/` 重启即可复位。
- `mysql-check.mjs` 默认使用 `C:/Program Files/MySQL/MySQL Server 8.4/bin`，可用 `MYSQL_BIN` 指定含 `mysqld.exe` 与 `mysql.exe` 的目录；脚本在 `target/mysql-check-*` 保留日志，正常结束后移除临时数据库。
- `load-test.py` 与 `multi-instance-check.py` 需通过 `--jar` 指定当前打包产物（当前版本 `target/xuejitai-backend-1.5.0.jar`，或随包 `app.jar`），并通过 `--h2-jar` 指定 H2 驱动 jar 以便建库后临时授予 `admin`；二者均自行启动/停止隔离实例，不接触真实业务数据。

## 3. 提交前建议执行

```powershell
# 1. 安装锁定依赖，运行前后端测试、构建和隔离启动验证
npm ci --prefix frontend-src
node tools/release.mjs

# 2. 核对根目录交付包和当前源码
node tools/release.mjs --check

# 3. 浏览器端到端回归（需 Chromium）
npm --prefix frontend-src exec -- playwright install chromium
node frontend-src/e2e.mjs app.jar

# 4. 隔离实例冒烟（可选，会写入数据）
python tools/api-smoke-test.py http://127.0.0.1:8090

# 5. 并发与负载压测（可选，脚本自行启动/停止隔离实例，会写入压测库）
python tools/load-test.py http://127.0.0.1:18092 --jar app.jar --h2-jar <H2驱动jar路径> --db-dir target/lt --port 18092 --fresh

# 6. H2 / MySQL 对比压测（可选，需本机 MySQL 8.4 bin 目录）
python tools/load-test.py http://127.0.0.1:18093 --jar app.jar --mysql-bin D:\dev\mysql-8.4.11\bin --db-dir target/mysql-lt --port 18093 --db-port 3307 --fresh

# 7. 多实例共享限流一致性（可选，两进程共享同一 H2 文件库）
python tools/multi-instance-check.py --jar app.jar --h2-jar <H2驱动jar路径> --db-dir target/multi-lt --fresh
```

提交前执行 `node tools/release.mjs`，再用 `node tools/release.mjs --check` 检查交付包，步骤见 [deployment.md](deployment.md)。

## 3.1 覆盖率与负载压测证据

### v1.5 基线（2026-12-23）与最新复测（2026-12-26）

执行 `mvn --batch-mode verify -DverifyApiCoverage=true`（详见 [acceptance-rubric.md](acceptance-rubric.md)）：

| 指标 | 结果 |
|---|---:|
| Java 测试 | 118 项通过，64 条 API 路由均有 2xx 成功路径 |
| JaCoCo 行覆盖 | 2999/3217（93.2%） |
| JaCoCo 分支覆盖 | 1310/1796（72.9%） |
| JaCoCo 方法覆盖 | 631/657（96.0%） |

2026-12-26 最新复测（见 [api-test-report.md](api-test-report.md) 与 `target/site/jacoco/jacoco.csv`）：118 项 Java 测试通过、64/64 条 API 路由具备 2xx 成功路径、90 次真实 HTTP 调用全部成功；JaCoCo 行 2988/3208（93.1%）、分支 1307/1794（72.9%）、方法 630/657（95.9%）。与 12-23 基线的细微差异来自构建时的测试/代码快照不同，结论一致。

新增 `com.xuejitai.algo` 算法包与 `src/test/java/com/xuejitai/algo/`（`CellCrdtTest`、`AlgorithmSuiteTest`），覆盖 CRDT 收敛性、并列排名、分位数与增量统计、编辑距离与离群检测、趋势与窗口异常、稳定匹配与图着色，以及 `ThreeWayMerge` 服务端权威三方合并；五个算法端点纳入 `ApiIntegrationTest.algorithmEndpointsReturnComputedResultsAndRespectRoles`，`/api/desk/merge` 与通知已读纳入 `serverAuthoritativeMergeAndBackendNotificationRead`。详见 [algorithms.md](algorithms.md)。

H2 / MySQL 隔离压测对比（2026-12-21，2000 名学生 / 2000 行 CSV 导入 / 200 并发同版本保存，详见 [load-test-comparison.md](load-test-comparison.md)）：

| 指标 | H2 文件库 | MySQL 8.4 |
|---|---:|---:|
| 2000 行 CSV 导入 | 0.29 s（6991 行/s） | 1.22 s（1639 行/s） |
| 200 并发同版本保存 | 1×200、199×409、0 其他（0.53 s） | 1×200、199×409、0 其他（0.49 s） |

多实例共享限流一致性（2026-12-21，两进程共享同一 H2 文件库，详见 [multi-instance-report.md](multi-instance-report.md)）：已存在账号与未知账号在实例 A 失败 3 次 + 实例 B 失败 2 次后，两实例均返回 429 `TOO_MANY_ATTEMPTS`；清零后两实例均可登录。

JaCoCo 由 `mvn verify` 自动生成；CI 将 `target/site/jacoco/` 上传为独立的 `jacoco-report` artifact，与可执行 jar 分开归档。

### 历史基线（2026-12-17，隔离 H2 单机）

| 指标 | 结果 |
|---|---:|
| Java 测试 | 86 项通过 |
| JaCoCo 行覆盖 | 1965/2117（92.8%） |
| 2000 行 CSV 导入 | 0.23 s，8708 行/s |
| 200 并发同版本保存 | 1×200、199×409、0 其他，0.74 s |

当时边界：单机 H2 隔离库，未做 MySQL 与多实例压测；明细见 [load-test-report.md](load-test-report.md)。

## 3.2 验证证据索引

| 目标 | 主证据 | 复跑入口 |
|---|---|---|
| 功能与接口回归、覆盖率 | [acceptance-rubric.md](acceptance-rubric.md)、`target/api-coverage.txt` | `mvn verify -DverifyApiCoverage=true`、`tools/api-smoke-test.py` |
| H2 / MySQL 并发与负载 | [load-test-comparison.md](load-test-comparison.md)、[load-test-report.md](load-test-report.md) | `tools/load-test.py`（`--mysql-bin` 切 MySQL） |
| 多实例共享限流一致性 | [multi-instance-report.md](multi-instance-report.md) | `tools/multi-instance-check.py` |
| 运行观测（耗时分布 / JVM / 慢 SQL） | [performance-observability.md](performance-observability.md) | `GET /api/metrics`（admin） |
| 算法与服务端权威合并 | [algorithms.md](algorithms.md)、[api-contract.md](api-contract.md) | `CellCrdtTest`、`AlgorithmSuiteTest`、`ApiIntegrationTest` |

## 4. 覆盖边界（未覆盖或未自动化的部分）

- 路由覆盖检查证明「每条路由有可执行的 2xx 路径」，**不等于**穷举了所有参数与异常组合。
- 未覆盖真实业务数据导入后的端到端验证；当前只在隔离样本库验证。
- 已存在账号与未知账号的登录限流状态均持久化在数据库（`t_user.failed_attempts / locked_until` 与 `t_login_attempt`），原子递增并由多实例共享；一致性由 `tools/multi-instance-check.py` 与 [multi-instance-report.md](multi-instance-report.md) 验证。
- 已做单次 H2 隔离库与隔离 MySQL 8.4 的同参数负载对比（[load-test-comparison.md](load-test-comparison.md)），以及 H2 文件库多进程一致性验证（[multi-instance-report.md](multi-instance-report.md)）；尚未建立长期性能基线，也未做 MySQL 多实例同时写入同一批量的压测。
- 运行观测通过 `GET /api/metrics`（仅 admin）提供请求耗时分布、JVM 内存与慢 SQL 摘要，实测快照见 [performance-observability.md](performance-observability.md)；种子库不预置 admin 账号，按设计需由数据库维护者手工授权后再调用。
- 接口冒烟 `tools/api-smoke-test.py` 在隔离 H2 上执行 63 项全通过；v1.5 新增接口（`/api/desk/merge`、五个 `/api/algo/*`、`GET /api/metrics`、成绩复核与通知后端已读等）由 `ApiIntegrationTest` 覆盖，其中 9 项曾通过临时脚本验证，尚未固化为冒烟脚本用例。
- 成绩复核申请闭环已纳入 `ApiIntegrationTest`（提交→核准→重新确认→完成→驳回→越权检查）；通知已读状态已后移到服务端 `/api/desk` + `t_seen`，移除 localStorage 已读，US-12 的能力边界见 [user-stories.md](user-stories.md)。
- `review.js` 在 API 模式下不再作为权威合并算法，仅用于 MOCK/原始口径对照与 `frontend-src/review.test.js` 单测。
- 未做浏览器兼容矩阵测试（目前以 Chromium 内核与 390px 窄屏为主）。
- 未覆盖可访问性（读屏、键盘导航）专项测试。
- 未覆盖移动端真机与其他主流浏览器的手工验收。

## 5. 缺陷与验证纪律

- 发现缺陷先补一个可复现失败的测试，再修复；修复后反向验证（临时还原修复逻辑确认测试确实失败）再提交。
- 验证结论写「执行了什么、环境、结果」，不把已测接口数当作覆盖率。
- 已知未修复问题登记到 [risk-register.md](risk-register.md)。

## 2026-12-29 业务中心契约与回归

ApiIntegrationTest 覆盖带备注退课、重修零分、过期审批、复核后重新送审及可见性。ConcurrencyTest 在单独 H2 库提交事务，校验最后一个名额、并发审批及非法通知整批回滚。不要在外层回滚事务内断言请求已经回滚。原验收使用独立构建副本。现使用统一打包后的 app.jar 验证，报告位于 target/release/api-coverage.txt 及 target/release/site/jacoco/。未指定时 MySQL 脚本默认使用 app.jar。浏览器由独立脚本执行，MySQL 脚本不读取 XJT_CHECK_UI。

## MySQL 并发验证

使用 `node tools/mysql-check.mjs --concurrency` 扩展基础验证。运行前执行 `node tools/release.mjs --check`。该模式在临时库中强制一次成绩写入失败，校验整个事务回滚。详细环境、响应分布、时延和 SQL 回查方法见[本轮报告](mysql-concurrency.md)。

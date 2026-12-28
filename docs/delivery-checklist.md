# 学绩台交付清单

| 项目 | 内容 |
|---|---|
| 文档版本 | v1.5 |
| 更新时间 | 2026-12-27 |
| 交付版本 | 1.5.0 |
| 相关文档 | [deployment.md](deployment.md)、[acceptance-rubric.md](acceptance-rubric.md)、[api-test-report.md](api-test-report.md)、[demo-script.md](demo-script.md)、[testing.md](testing.md)、[database.md](database.md)、[risk-register.md](risk-register.md) |

## 1. 交付物

| 类别 | 交付物 | 位置 | 检查点 |
|---|---|---|---|
| 可执行程序 | 前后端一体包（内置静态界面） | `app.jar` | 与 `target/xuejitai-backend-1.5.0.jar` 一致 |
| 运行环境 | 内置 JRE 8 | `jre/` | 完整目录随包解压 |
| 启动入口 | 双击启动脚本 | `启动系统.cmd`、`launcher.cmd` | 自动选择 8090/8091 并打开浏览器 |
| 数据库脚本 | 建表、种子、追加式迁移（含业务中心 6 表） | `db/mysql/01-schema.sql` ~ `07-academic-workflows.sql` | 与 [database.md](database.md) 一致；旧库按 database.md §4 顺序执行 `03`~`07` |
| 后端源码 | Spring Boot 工程 | `src/main`、`pom.xml` | `mvn package -DskipTests` 可构建 |
| 前端源码 | Vue 3 工程与构建产物 | `frontend-src/` | `npm ci && npm run build` 可构建 |
| 测试资产 | Java/前端测试、浏览器回归、冒烟、多实例与 MySQL 验证 | `src/test`、`frontend-src/*.test.js`、`frontend-src/e2e.mjs`、`tools/` | 可按 [testing.md](testing.md) 复跑 |
| 工具脚本 | 种子生成、批次学期迁移、冒烟、压测、多实例与 MySQL 验证、UI 截图采集 | `tools/gen-seed.py`、`tools/BatchTermMigration.java`、`tools/api-smoke-test.py`、`tools/load-test.py`、`tools/multi-instance-check.py`、`tools/mysql-check.mjs`、`tools/capture-ui-screenshots.mjs` | 用法见 [deployment.md](deployment.md)、[testing.md](testing.md)、[ui-screenshot-guide.md](ui-screenshot-guide.md) |
| 持续集成 | GitHub Actions 工作流 | `.github/workflows/verify.yml` | 推送触发并上传产物 |
| 说明文档 | 入口与接口说明 | `README.md`、`CHANGELOG.md`、`CONTRIBUTING.md`、`LICENSE` | 链接有效 |
| 项目文档集 | 产品、需求、设计、运维、验收文档与界面截图 | `docs/`、`docs/images/ui/` | 入口见 `docs/README.md`；截图符合 [ui-screenshot-guide.md](ui-screenshot-guide.md) |
| 验收证据 | 五维验收、成绩复核与多实例/性能记录 | `docs/acceptance-rubric.md`、`docs/grade-review.md`、`docs/grade-review-flow.md`、`docs/multi-instance-report.md`、`docs/testing.md` | 与本次交付版本对应 |

## 2. 交付前检查

### 2.1 构建与测试

- [x] 前端产物已重新构建并同步到 `src/main/resources/static/`（保留 `console.html`）——`frontend-src/dist` 与静态目录逐文件哈希一致
- [x] `pom.xml`、`frontend-src/package.json` 均为 `1.5.0`；`docs/api-contract.md` 为 `v1.6`（补录业务中心接口，实现随 1.5.0 交付）；`CHANGELOG.md` 最新条目与版本一致
- [x] `mvn --batch-mode verify -DverifyApiCoverage=true` 通过（2026-12-26 复测：118 项测试、64 条 API 路由均有 2xx 成功路径、JaCoCo 行/分支/方法 93.1% / 72.9% / 95.9%，见 [api-test-report.md](api-test-report.md)）
- [x] `node --test frontend-src/review.test.js` 通过（3 项，2026-12-27 复跑）
- [x] `node frontend-src/e2e.mjs app.jar` 通过（或记录未执行原因）——依据 [acceptance-rubric.md](acceptance-rubric.md) §2026-12-16 与 §2026-12-23 业务中心补验的通过记录；2026-12-27 本机未现场复跑（缺 Playwright Chromium，可按 [README.md](../README.md)「浏览器端到端回归」安装或设 `XJT_BROWSER=chrome`）
- [x] 隔离 H2 上 `python tools/api-smoke-test.py` 通过（63 项，见 [testing.md](testing.md) §4）
- [x] 需要验证多实例共享限流时，`python tools/multi-instance-check.py --jar target/xuejitai-backend-1.5.0.jar --h2-jar <H2驱动jar> --db-dir target/multi-lt --fresh` 通过——见 [multi-instance-report.md](multi-instance-report.md)
- [ ] 需要交付 MySQL 时，`node tools/mysql-check.mjs` 通过；旧库按顺序执行 `05-upgrade-login-attempt.sql`、`06-upgrade-grade-review.sql`、`07-academic-workflows.sql` 后核对 6 张业务中心表（或记录未执行原因）——隔离 MySQL 8.0.44 已通过 `03`/`04` 与 `mysql,prod` 启动（见 [acceptance-rubric.md](acceptance-rubric.md) §2026-12-16）；`07-academic-workflows.sql` 尚未在 MySQL 实测，见 [risk-register.md](risk-register.md) R-12
- [x] 界面或样式改动后已按 `docs/ui-screenshot-guide.md` 重截 `docs/images/ui/` 14 张截图并核对文档引用
- [ ] 根目录 `app.jar` 已用最新构建覆盖——`app.jar`（2026-12-23）与 `target/xuejitai-backend-1.5.0.jar`（2026-12-26）不一致，仍含 4 个旧版哈希静态资源；交付前需按 [README.md](../README.md) §8.2 覆盖并重验，见 [risk-register.md](risk-register.md) R-02

### 2.2 功能与权限

勾选依据：[api-test-report.md](api-test-report.md) 的 64/64 路由实测、[acceptance-rubric.md](acceptance-rubric.md) 五维验收与 `ApiIntegrationTest` 回归；路由覆盖不等于异常穷举，边界见 [testing.md](testing.md) §4。

- [x] 教师账号：课程、批次、成绩、CSV、确认公布、退回草稿正常
- [x] 教师不能访问他人课程的成绩，不能写学籍（返回 403）
- [x] 管理员账号：解锁、重置口令、班级与学籍维护正常；不能改他人成绩
- [x] 学生账号：仅见已公布成绩，未公布不带分数/绩点/班均/排名；可导出成绩单
- [x] 新建学生账号获得随机初始口令且首登强制改密
- [x] 连续输错口令触发锁定，管理员可解锁；多实例下失败计数一致
- [x] 成绩复核：学生提交申请、教师核准（批次退回草稿）/驳回、重新确认后申请自动完成，审计含 `kind=review`
- [x] 通知与已读：`/api/desk` 派生提醒，`/api/desk/read` 写入 `t_seen`，换设备/刷新后保持一致
- [x] 业务中心—申请审批：教师送审发布审核、管理员通过后教师仍需工作台确认公布；学生休学/复学申请通过后学籍与异动更新；学生复核申请通过后整批退回草稿；不可审批本人申请；同批次重复待处理被拒绝；复核通过前有确认提示
- [x] 业务中心—选课与考试：名额为 0 停止选课、名额不能小于已选人数；本班在读学生可选课、仅可退本人选修且未录分/备注的课程；补考/重修单独记分且不改原成绩
- [x] 业务中心—分析与帮扶：仅统计已公布成绩；异常分布提示（≥3 条且全班同分或半数不及格）；低于 60 分可按“方案→学生反馈→结案”闭环推进
- [x] 算法与观测：`/api/algo/*` 五个只读接口按角色鉴权且不改业务数据；`/api/metrics` 仅管理员可访问，非管理员返回 403

### 2.3 部署与安全

以下 60–65 为**上线时在生产环境执行**的检查项；当前仅完成隔离样本库验证（见 [acceptance-rubric.md](acceptance-rubric.md) §2026-12-16 与 [deployment.md](deployment.md)），生产环境尚未部署，故保持未勾选。

- [x] 演示环境：双击启动脚本可打开完整系统，`/api/health` 返回 200
- [ ] 生产配置：`mysql,prod` 启动，注入 `XJT_AUTH_SECRET`（≥32 字节）、`XJT_DB_URL`、`XJT_DB_USERNAME`、`XJT_DB_PASSWORD`——隔离 MySQL 样本库已按该配置启动验证，生产实例待部署
- [ ] 生产环境 `/h2-console` 与 `/console.html` 不可访问，`X-Simulate-Failure` 无效
- [ ] 生产环境 CORS 不开放跨域，网关已配置 HTTPS
- [ ] 应用数据库账号仅授予目标库 CRUD 权限
- [ ] 生产初始化数据来自学校批准名单，未导入演示种子
- [ ] 管理员账号按人工授权流程核准并记录

### 2.4 数据

以下为接入真实业务库前的备份与迁移检查项，当前仅验证隔离样本库，保持未勾选。

- [ ] 已备份目标库（H2 为 `data/` 目录，MySQL 为完整备份）
- [ ] MySQL 旧库已按顺序执行 `03`、`04`、`05-upgrade-login-attempt.sql`、`06-upgrade-grade-review.sql`、`07-academic-workflows.sql`，核对 `owner_no`、`credits`、原分数与备注，并确认 `t_seen`、`t_request`、`t_offering`、`t_exam`、`t_elective`、`t_support` 6 张表存在——`07-academic-workflows.sql` 尚未在 MySQL 实测，见 [risk-register.md](risk-register.md) R-12
- [ ] 批次学期映射无缺失或重复——真实旧库迁移前由 `tools/BatchTermMigration.java` 生成待确认清单并人工核对，见 [risk-register.md](risk-register.md) R-04
- [ ] 已确认备份可在副本恢复（生产环境强烈建议）

### 2.5 文档

- [x] `CHANGELOG.md` 已记录本次版本（含算法接口、服务端权威合并、成绩复核、业务中心等 1.3–1.5 变更）
- [x] `docs/api-contract.md` 已补录业务中心三组接口（v1.6）且与代码一致（含 `GET /api/health`、`GET /api/teacher/bootstrap`、`POST /api/desk/compare` 及 500/503 错误码，覆盖 64 条实测路由）
- [x] `docs/acceptance-rubric.md` 已写入本次执行结果（含环境与测试数）
- [x] `docs/user-guide.md` 含业务中心操作说明，界面截图与 `docs/ui-screenshot-guide.md`、`docs/images/ui/` 一致
- [x] 未验证项已列入 `docs/risk-register.md`
- [x] `docs/demo-script.md` 与实际页面一致

## 3. 签核

| 角色 | 姓名 | 结论 | 日期 |
|---|---|---|---|
| 开发负责人 | 待填写 | 待确认 | 待填写 |
| 测试/验收 | 待填写 | 待确认 | 待填写 |
| 指导教师/评审 | 待填写 | 待确认 | 待填写 |

> 签核栏须由实际责任人填写，不在文档中预填姓名或结论。

## 4. 已知限制（交付时需说明）

- 学生成绩复核申请基础闭环（US-13）已实现，附件上传/多人会签不在本期；站内消息中心、自定义通知规则与消息推送未实现（当前提醒由业务数据派生，已读状态服务端保存）。
- 业务中心选课仅限本班开放名额，不含自动排课、时间冲突检测与考试安排；补考/重修结果单独记录，不回写原批次成绩。
- 管理员账号需人工 SQL 授权，无界面管理入口。
- 默认单实例部署；多实例需共享同一数据库与同一 `XJT_AUTH_SECRET`，登录失败计数与已读状态以数据库为准，不提供分布式会话/缓存与部署编排。
- CSV 使用固定三列模板，不支持自定义列映射。
- 仅在隔离样本库完成 MySQL 验证，未接入真实业务库；业务中心 6 张表的 MySQL 增量脚本尚未在真实业务库实测。
- 调研结论未经真实访谈/问卷验证，详见 `docs/product-research.md`。

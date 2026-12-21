# 学绩台交付清单

| 项目 | 内容 |
|---|---|
| 文档版本 | v1.0 |
| 更新时间 | 2026-12-16 |
| 交付版本 | 1.2.0 |
| 相关文档 | [deployment.md](deployment.md)、[acceptance-rubric.md](acceptance-rubric.md)、[demo-script.md](demo-script.md) |

## 1. 交付物

| 类别 | 交付物 | 位置 | 检查点 |
|---|---|---|---|
| 可执行程序 | 前后端一体包（内置静态界面） | `app.jar` | 与 `target/xuejitai-backend-1.2.0.jar` 一致 |
| 运行环境 | 内置 JRE 8 | `jre/` | 完整目录随包解压 |
| 启动入口 | 双击启动脚本 | `启动系统.cmd`、`launcher.cmd` | 自动选择 8090/8091 并打开浏览器 |
| 数据库脚本 | 建表、种子、追加式迁移 | `db/mysql/01-schema.sql` ~ `04-upgrade-1.2.sql` | 与表结构文档一致；旧库只用 `03`、`04` |
| 后端源码 | Spring Boot 工程 | `src/main`、`pom.xml` | `mvn package -DskipTests` 可构建 |
| 前端源码 | Vue 3 工程与构建产物 | `frontend-src/` | `npm ci && npm run build` 可构建 |
| 测试资产 | Java/前端测试、浏览器回归、冒烟、MySQL 验证 | `src/test`、`frontend-src/*.test.js`、`frontend-src/e2e.mjs`、`tools/` | 可按 `testing.md` 复跑 |
| 工具脚本 | 种子生成、批次学期迁移 | `tools/gen-seed.py`、`tools/BatchTermMigration.java` | 用法见 `deployment.md` |
| 持续集成 | GitHub Actions 工作流 | `.github/workflows/verify.yml` | 推送触发并上传产物 |
| 说明文档 | 入口与接口说明 | `README.md`、`CHANGELOG.md`、`CONTRIBUTING.md`、`LICENSE` | 链接有效 |
| 项目文档集 | 产品、需求、设计、运维、验收文档 | `docs/` | 入口见 `docs/README.md` |
| 验收证据 | 五维验收与成绩复核记录 | `docs/acceptance-rubric.md`、`docs/grade-review.md` | 与本次交付版本对应 |

## 2. 交付前检查

### 2.1 构建与测试

- [ ] 前端产物已重新构建并同步到 `src/main/resources/static/`（保留 `console.html`）
- [ ] `pom.xml`、`frontend-src/package.json`、`docs/api-contract.md` 版本号一致（1.2.0 / v1.2）
- [ ] `mvn --batch-mode verify -DverifyApiCoverage=true` 通过
- [ ] `node --test frontend-src/review.test.js` 通过
- [ ] `node frontend-src/e2e.mjs app.jar` 通过（或记录未执行原因）
- [ ] 隔离 H2 上 `python tools/api-smoke-test.py` 通过
- [ ] 需要交付 MySQL 时，`node tools/mysql-check.mjs` 通过（或记录未执行原因）
- [ ] 根目录 `app.jar` 已用最新构建覆盖

### 2.2 功能与权限

- [ ] 教师账号：课程、批次、成绩、CSV、确认公布、退回草稿正常
- [ ] 教师不能访问他人课程的成绩，不能写学籍（返回 403）
- [ ] 管理员账号：解锁、重置口令、班级与学籍维护正常；不能改他人成绩
- [ ] 学生账号：仅见已公布成绩，未公布不带分数/绩点/班均/排名；可导出成绩单
- [ ] 新建学生账号获得随机初始口令且首登强制改密
- [ ] 连续输错口令触发锁定，管理员可解锁

### 2.3 部署与安全

- [ ] 演示环境：双击启动脚本可打开完整系统，`/api/health` 返回 200
- [ ] 生产配置：`mysql,prod` 启动，注入 `XJT_AUTH_SECRET`（≥32 字节）、`XJT_DB_URL`、`XJT_DB_USERNAME`、`XJT_DB_PASSWORD`
- [ ] 生产环境 `/h2-console` 与 `/console.html` 不可访问，`X-Simulate-Failure` 无效
- [ ] 生产环境 CORS 不开放跨域，网关已配置 HTTPS
- [ ] 应用数据库账号仅授予目标库 CRUD 权限
- [ ] 生产初始化数据来自学校批准名单，未导入演示种子
- [ ] 管理员账号按人工授权流程核准并记录

### 2.4 数据

- [ ] 已备份目标库（H2 为 `data/` 目录，MySQL 为完整备份）
- [ ] 旧库已按顺序执行迁移脚本并核对 `owner_no`、`credits`、原分数与备注
- [ ] 批次学期映射无缺失或重复
- [ ] 已确认备份可在副本恢复（生产环境强烈建议）

### 2.5 文档

- [ ] `CHANGELOG.md` 已记录本次版本
- [ ] `docs/acceptance-rubric.md` 已写入本次执行结果（含环境与测试数）
- [ ] 未验证项已列入 `docs/risk-register.md`
- [ ] `docs/demo-script.md` 与实际页面一致

## 3. 签核

| 角色 | 姓名 | 结论 | 日期 |
|---|---|---|---|
| 开发负责人 | 待填写 | 待确认 | 待填写 |
| 测试/验收 | 待填写 | 待确认 | 待填写 |
| 指导教师/评审 | 待填写 | 待确认 | 待填写 |

## 4. 已知限制（交付时需说明）

- 学生成绩复核申请基础闭环（US-13）已实现，附件上传/多人会签不在本期；通知面板完整能力（US-12）未实现。
- 管理员账号需人工 SQL 授权，无界面管理入口。
- 默认单实例部署，登录限流内存部分不支持多实例共享。
- CSV 使用固定三列模板，不支持自定义列映射。
- 仅在隔离样本库完成 MySQL 验证，未接入真实业务库。
- 调研结论未经真实访谈/问卷验证，详见 `docs/product-research.md`。

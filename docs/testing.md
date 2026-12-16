# 学绩台测试说明

| 项目 | 内容 |
|---|---|
| 文档版本 | v1.0 |
| 更新时间 | 2026-12-16 |
| 相关文档 | [acceptance-rubric.md](acceptance-rubric.md)、[user-stories.md](user-stories.md)、[api-contract.md](api-contract.md) |

最近一次执行结果以 [acceptance-rubric.md](acceptance-rubric.md) 为准；本文只描述测试资产、运行方式与覆盖边界。

## 1. 测试分层

| 层级 | 资产 | 运行命令 | 覆盖目标 |
|---|---|---|---|
| 单元测试 | `ScoreRulesTest`、`StatsTest`、`PasswordHasherTest`、`TokenServiceTest` | 随 `mvn test` / `mvn verify` 执行 | 成绩判定边界、统计口径、口令哈希与旧明文兼容、token 签名/过期/版本 |
| 服务测试 | `GradeCsvServiceTest` | 同上 | CSV 导出格式、BOM、防公式注入、GBK/UTF-8 导入、整份校验、版本与只读约束 |
| 控制器测试 | `HealthControllerTest` | 同上 | 探活正常与数据库不可用时 503 |
| 集成测试 | `ApiIntegrationTest` | 同上 | 内嵌 H2 + 真实种子，覆盖登录与改密、角色越权、成绩保存/确认/退回、成员变更、学籍编辑与流水、统计、学生公布口径等；每个用例事务回滚 |
| 并发测试 | `ConcurrencyTest` | 同上 | 6 线程同版本并发保存只允许 1 个成功、其余 409 |
| 路由覆盖 | `ApiCoverage`（`-DverifyApiCoverage=true` 启用） | `mvn verify -DverifyApiCoverage=true` | 校验每条 Spring 路由存在 2xx 成功路径，明细写入 `target/api-coverage.txt` |
| 前端单元测试 | `frontend-src/review.test.js` | `node --test frontend-src/review.test.js` | 双窗口冲突逐字段合并：保留零分与清空、跳过同值、隔离双方修改、移出与改名 |
| 浏览器端到端 | `frontend-src/e2e.mjs` | `node frontend-src/e2e.mjs app.jar` | 随包 JRE + 隔离 H2 上验证双窗口冲突、刷新备注、跨学期 CSV 拦截、导入回查、学生草稿隔离、390px 查分与成绩单下载 |
| 接口冒烟 | `tools/api-smoke-test.py` | `python tools/api-smoke-test.py <base_url>` | 按契约逐条断言主流程与主要错误码；`--production` 用于生产配置样本库 |
| 真实 MySQL 验证 | `tools/mysql-check.mjs` | `node tools/mysql-check.mjs` | 隔离 MySQL 8.4 实例：初始化、旧表迁移脚本重复执行、`mysql,prod` 启动、并发、重启持久性 |
| 持续集成 | `.github/workflows/verify.yml` | 推送或 PR 自动触发 | 前端构建与单测 → Maven verify（含覆盖检查）→ Playwright 回归 → 启动打包产物跑冒烟，上传 jar 与覆盖报告 |

测试用例类位置：`src/test/java/com/xuejitai/`（`common/`、`config/`、`controller/`、`service/` 子包与根包集成测试）。

## 2. 测试数据与环境

- Java 集成测试使用内嵌 H2 与真实种子数据，每个用例事务回滚，不污染数据文件。
- `e2e.mjs` 启动独立内存库与随机本机端口，退出时关闭浏览器与应用；本机有 Chrome 时可设 `XJT_BROWSER=chrome` 并跳过 Chromium 安装。
- `api-smoke-test.py`、`mysql-check.mjs` **会写入数据**，只能对隔离实例执行；跑完冒烟后删除根目录 `data/` 重启即可复位。
- `mysql-check.mjs` 默认使用 `C:/Program Files/MySQL/MySQL Server 8.4/bin`，可用 `MYSQL_BIN` 指定含 `mysqld.exe` 与 `mysql.exe` 的目录；脚本在 `target/mysql-check-*` 保留日志，正常结束后移除临时数据库。

## 3. 提交前建议执行

```powershell
# 1. Java 测试 + 路由覆盖
mvn --batch-mode verify -DverifyApiCoverage=true

# 2. 前端单元测试与构建
node --test frontend-src/review.test.js
npm --prefix frontend-src run build

# 3. 浏览器端到端回归（需 Chromium）
npm --prefix frontend-src ci
npm --prefix frontend-src exec -- playwright install chromium
node frontend-src/e2e.mjs app.jar

# 4. 隔离实例冒烟（可选，会写入数据）
python tools/api-smoke-test.py http://127.0.0.1:8090
```

提交前需同步前端产物到 `src/main/resources/static/` 再打包，步骤见 [deployment.md](deployment.md)。

## 4. 覆盖边界（未覆盖或未自动化的部分）

- 路由覆盖检查证明「每条路由有可执行的 2xx 路径」，**不等于**穷举了所有参数与异常组合。
- 未覆盖真实业务数据导入后的端到端验证；当前只在隔离样本库验证。
- 未验证多实例部署下的登录限流一致性（进程内状态不同步）。
- 未做性能与压力测试（大名单、并发用户量的响应时间与资源占用）。
- 未做浏览器兼容矩阵测试（目前以 Chromium 内核与 390px 窄屏为主）。
- 未覆盖可访问性（读屏、键盘导航）专项测试。
- 未覆盖移动端真机与其他主流浏览器的手工验收。
- 学生成绩复核申请（US-13）与通知面板完整能力（US-12）尚未实现，没有对应测试。

## 5. 缺陷与验证纪律

- 发现缺陷先补一个可复现失败的测试，再修复；修复后反向验证（临时还原修复逻辑确认测试确实失败）再提交。
- 验证结论写「执行了什么、环境、结果」，不把已测接口数当作覆盖率。
- 已知未修复问题登记到 [risk-register.md](risk-register.md)。

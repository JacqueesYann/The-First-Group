# 参与贡献

感谢关注学绩台。本文约定协作方式，保证文档、契约与代码保持一致。

## 1. 角色与权限

- 系统角色以数据库 `t_user.role` 为准，取值 `teacher`、`student`、`admin`。**不按登录名格式推断角色。**
- 演示环境不预置管理员账号；管理员由数据库维护者按 `README.md`「学籍管理员和教师权限」一节的参数化 SQL 手工核准授权。

## 2. 本地开发环境

| 组件 | 版本 |
|---|---|
| JDK | 8（`pom.xml` 的 `java.version=1.8`）；CI 用 JDK 17 并以 `-Dmaven.compiler.release=8` 编译校验 |
| Maven | 3.8+（或使用仓库自带/系统安装的 maven） |
| Node.js | 20+（CI 使用 22），仅前端开发与测试需要 |
| 数据库 | 默认 H2（免安装）；真实 MySQL 验证使用隔离样本库 |

快速开始：

```powershell
# 后端（默认 H2，端口 8090）
mvn spring-boot:run

# 前端（另开终端，Vite 默认 5173，/api 代理到 8090）
cd frontend-src
npm ci
npm run dev
```

完整启动、打包与交付包更新步骤见 [README.md](README.md) 与 [docs/deployment.md](docs/deployment.md)。

## 3. 文档与契约优先

1. **接口先改契约**：`docs/api-contract.md` 是唯一事实源。新增或改变接口行为时，先改契约并升版本，再改代码。
2. 需求变化同步更新 `docs/user-stories.md`；验收结果写入 `docs/acceptance-rubric.md` 与 `docs/api-test-report.md`。
3. 架构、数据库、部署、安全、测试相关变更分别更新对应文档（见 [docs/README.md](docs/README.md)）；涉及数据库表结构时同步 `db/mysql/` 增量脚本与 `docs/database.md`。
4. 有取舍的决策记录到 [docs/decisions.md](docs/decisions.md)。
5. 版本号在 `pom.xml`、`frontend-src/package.json`、`docs/api-contract.md` 三处保持一致；交付包 `app.jar` 与文档中的发布时间口径同步更新。
6. 界面改版后按 [docs/ui-screenshot-guide.md](docs/ui-screenshot-guide.md) 用 `tools/capture-ui-screenshots.mjs` 重截并更新 `docs/user-guide.md` 中的配图与图注。

## 4. 分支与提交

- `main` 为发布分支，改动通过 Pull Request 合入。
- 分支命名建议：`feat/<主题>`、`fix/<主题>`、`docs/<主题>`、`chore/<主题>`。
- 提交信息使用「类型: 说明」，例如 `docs: 新增学绩台产品调研文档`、`fix: 修复刷新丢备注`。
- 一个提交只做一件事；文档与对应代码尽量放在同一提交或相邻提交。

## 5. 提交前检查

提交前在仓库根目录执行：

```powershell
# Java 测试 + 接口路由覆盖检查（同时生成 JaCoCo 报告 target/site/jacoco）
mvn --batch-mode verify -DverifyApiCoverage=true

# 前端单元测试与构建
node --test frontend-src/review.test.js
npm --prefix frontend-src run build

# 浏览器端到端回归（需先构建 target 包或使用根目录 app.jar）
npm --prefix frontend-src ci
npm --prefix frontend-src exec -- playwright install chromium
node frontend-src/e2e.mjs app.jar
```

涉及并发或批量导入性能变化时，按 [docs/testing.md](docs/testing.md) 运行 `tools/load-test.py`（脚本自行启动并停止隔离实例）。重置本地 H2 数据：删除根目录 `data/` 后重新启动。`tools/api-smoke-test.py`、`tools/mysql-check.mjs` 会写入数据，只能对隔离实例执行。

## 6. 代码约定

- `controller` 负责参数收发与角色守卫，业务判定尽量放在 `service`；业务中心控制器（`RequestController`、`RegistrationController`、`InsightsController`、`GradeReviewController`）在方法上用 `@Transactional` 编排事务边界与状态校验，并借助版本号条件更新、唯一约束处理并发，属于既有约定，不要为了形式把事务边界机械拆散。
- 角色校验统一使用 `common/Guards`：`admin()`、`teacher()`、`student()`；越权返回中性 `403 FORBIDDEN`。
- 统一响应壳 `{ code, message, data }`；业务错误通过 `ApiException` 抛出，由 `GlobalExceptionHandler` 转换。
- 涉及批次写入的操作必须带版本号条件更新（见 `BatchService#persist`），冲突返回 `409 VERSION_CONFLICT`；业务中心涉及审批与名额竞争时还需校验审批人归属、重复申请与名额并发，详见 [docs/api-contract.md](docs/api-contract.md) 第 9 节。
- 审计表 `t_change`、`t_status_change` 只允许插入，不提供更新/删除接口。
- 新接口需补充 `src/test` 集成测试，并保证 `-DverifyApiCoverage=true` 覆盖到成功路径。
- 前端页面只读 `store.data`，数据层改造集中在 `frontend-src/src/services/`，不绕过 `http.js` 直接 fetch。
- 不要提交真实业务数据、真实口令或 `XJT_AUTH_SECRET`。

## 7. CI

`.github/workflows/verify.yml` 在推送 `main`、修复分支及 PR 时执行：构建前端并同步到 `src/main/resources/static` →
`mvn verify -DverifyApiCoverage=true` → Playwright 浏览器回归 → 启动打包产物执行 `tools/api-smoke-test.py`，
并上传 `target/xuejitai-backend-1.5.0.jar` 与 `target/api-coverage.txt`。

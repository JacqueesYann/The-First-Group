# 学绩台项目计划

| 项目 | 内容 |
|---|---|
| 文档版本 | v1.5 |
| 更新时间 | 2026-12-26 |
| 当前版本 | 1.5.0（接口契约 v1.8） |
| 相关文档 | [requirements-spec.md](requirements-spec.md)、[risk-register.md](risk-register.md)、[delivery-checklist.md](delivery-checklist.md)、[api-test-report.md](api-test-report.md) |

## 1. 里程碑（据仓库记录整理）

| 阶段 | 时间 | 交付内容 | 证据 |
|---|---|---|---|
| 初版（v1.0.0） | 2026-11-16 | 登录、班级、课程、批次成绩、学生成绩全量接口；六页界面与接口调试台；交付包形态 | 契约 v1.0 版本记录、git 历史 |
| 安全与并发加固 | 2026-12-07 ~ 2026-12-08 | 种子空库导入、PBKDF2 口令、token 版本吊销、登录限流、并发条件更新、CSV 导入导出、统计字段、变更分页、生产档与 CORS 收敛（README 第 1–22 条） | 契约、`README.md` 优化记录 |
| 学籍与复核（v1.1.0） | 2026-12-10 | 学籍档案字段、学籍异动流水与追溯接口、前端学籍界面 | 契约 v1.1、提交 `998c84e` |
| 复核与移动端 | 2026-12-14 前后 | 成绩复核、双窗口并发恢复、移动端交互与五维验收 | `docs/grade-review.md`、提交 `75d1a4b`、`598df89` |
| v1.2.0 | 2026-12-16 | 备注与按字段合并、CSV 批次标识、学籍管理员权限分离、管理员账号维护、学生成绩单导出、真实浏览器回归与 CI、MySQL 迁移脚本 | 契约 v1.2、`acceptance-rubric.md`、`CHANGELOG.md` |
| 文档补齐 | 2026-12-16 | 用户故事、五维验收、产品调研、工程文档集（架构/数据库/部署/安全/测试/使用/决策/需求/风险/交付/演示） | `docs/` 目录 |
| v1.3.0 | 2026-12-21 | 业务中心（申请审批、选课与考试、分析与帮扶）、通知与已读后移到服务端、服务端合并决策、多实例共享登录限流、运行观测 `/api/metrics`、成绩复核闭环 | 契约 v1.3、`db/mysql/07-academic-workflows.sql`、`multi-instance-report.md` |
| v1.4.0 | 2026-12-23 | `com.xuejitai.algo` 算法包与 `/api/algo/*` 五个能力接口、同类产品能力对照矩阵 | 契约 v1.4、`docs/algorithms.md`、`docs/product-research.md` |
| v1.5.0 | 2026-12-23 | 合并决策后移到 `ThreeWayMerge` 与 `/api/desk/merge`、通知统一委托 `/api/desk` + `t_seen`、移除 localStorage 已读 | 契约 v1.5、`CHANGELOG.md` |
| 文档与验证补强 | 2026-12-23 ~ 2026-12-26 | 文档与代码一致性 P0/P1 修订；UI 截图规范与 14 张界面图嵌入用户手册；64 条路由逐条实测成功报告；MySQL 增量脚本编号去重 | `docs/ui-screenshot-guide.md`、`docs/api-test-report.md`、`docs/images/ui/`、`CHANGELOG.md` |

## 2. 当前状态

- 功能：[requirements-spec.md](requirements-spec.md) FR-01~FR-31 已实现，包括 FR-22 服务端通知已读、FR-23 成绩复核闭环、FR-24~FR-29 业务中心、FR-30 算法能力接口与 FR-31 运行观测。
- 质量：118 项 Java 测试通过、64/64 条 API 路由均有 2xx 成功路径（90 次真实 HTTP 调用全部成功）、JaCoCo 行/分支/方法覆盖 93.1% / 72.9% / 95.9%；前端单测与构建、Playwright 浏览器回归、隔离 MySQL 验证与冒烟脚本均已建立，结果记录在 [acceptance-rubric.md](acceptance-rubric.md) 与 [api-test-report.md](api-test-report.md)。
- 发布：`main` 分支保持可构建；CI 在推送/PR 时执行构建与回归，远端结论以对应提交的 Actions 运行记录为准。

## 3. 团队分工

> 以下分工需由团队按实际参与情况填写，不预填姓名。

| 角色 | 职责 | 成员 | 主要产出 |
|---|---|---|---|
| 项目负责人 | 范围与进度、里程碑确认、对外沟通 | 待填写 | 项目计划、验收记录 |
| 后端开发 | 接口、业务规则、数据库脚本与迁移 | 待填写 | `src/main`、`db/mysql` |
| 前端开发 | 页面交互、CSV 与冲突合并、窄屏适配 | 待填写 | `frontend-src` |
| 测试与验收 | 用例、回归脚本、验收证据 | 待填写 | `src/test`、`e2e.mjs`、`acceptance-rubric.md` |
| 产品与文档 | 调研、用户故事、使用手册、演示脚本 | 待填写 | `docs/` |

## 4. 协作流程

1. 需求与接口变更：先改 `docs/api-contract.md` 并升版本，再改代码与测试。
2. 分支开发，提交信息采用「类型: 说明」，通过 PR 合入 `main`。
3. 提交前执行 `mvn verify -DverifyApiCoverage=true`、前端单测与构建；涉及界面的改动补跑浏览器回归。
4. 每次优化在 `README.md`「优化修改记录」追加一行并单独提交（沿用既有约定），版本发布时同步 `CHANGELOG.md`。
5. 验收结果写入 `docs/acceptance-rubric.md`，未验证项列入 `docs/risk-register.md`。

## 5. 后续迭代计划

| 优先级 | 事项 | 说明 | 依赖 |
|---|---|---|---|
| P1 | 真实课程试点 | 1–2 门课程、2–3 名教师、1 个班级，2 周试点，记录耗时与返工次数并访谈 | 需真实课程数据与教师配合 |
| P1 | 成绩复核申请增强（FR-23） | 在已实现闭环基础上补充附件上传、多人会签、跨学期批量复核 | 试点反馈 |
| P1 | 生产数据初始化与权限配置 | 按学校名单初始化班级/学生/教师/学期，核对 `owner_no` 与 `credits` | 学校提供数据 |
| P1 | 业务中心 MySQL 增量脚本实测 | 在隔离 MySQL 8.4 上执行 `05-upgrade-login-attempt.sql` ~ `07-academic-workflows.sql` 并核对 6 张新表 | 隔离 MySQL 环境 |
| P2 | 多实例部署与备份运维规范化 | 共享登录限流已实现；补齐健康探测、备份恢复演练与运维手册 | 部署环境确定 |
| P2 | 性能与可访问性专项 | 大名单与并发用户压测；键盘导航与读屏检查 | 试点反馈 |
| P2 | 管理员账号界面 | 受控的账号管理入口，替代手工 SQL 授权 | 权限模型评审 |

## 6. 交付节奏

| 节点 | 检查 |
|---|---|
| 每次提交 | Java 测试与前端单测通过；文档与契约同步 |
| 每次合入 `main` | CI 全部步骤通过；`app.jar` 与静态资源同步 |
| 发布版本 | 更新版本号三处、`CHANGELOG.md`、`acceptance-rubric.md`、交付清单 |

## 2026-12-29 业务中心契约与回归

已完成四模块十条接口契约、64 条路由索引、退课提示修复与隔离回归。前后端统一打包与静态文件校验已完成，详见[交付流程](deployment.md)。[MySQL 名额、审批与帮扶并发验证](mysql-concurrency.md)已完成。历史验收记录保留原日期和版本。

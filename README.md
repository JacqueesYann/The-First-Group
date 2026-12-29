# 学绩台（完整系统：Spring Boot 2.7 + MyBatis-Plus + 六页界面）

## 2026-12-29 业务中心契约与回归

业务中心联调请查阅[接口契约 v1.7](docs/api-contract.md)和[回归结果](docs/acceptance-rubric.md)。软件版本仍为 1.5.0，仓库根目录 app.jar 未随本轮源码验证更新。

## 2026-12-21 更新 · 业务中心

启动系统并登录后，点击顶部 **业务中心**。该入口只在连接后端的 API 模式下显示。

| 入口 | 学生 | 教师及管理员 |
|---|---|---|
| 申请审批 | 对已公布的批次申请复核，提交休学或复学申请，查看处理意见 | 任课教师提交成绩审核、处理复核。学籍管理员审批成绩发布和学籍异动 |
| 选课与考试 | 选退本班开放课程，为不及格课程报名补考或重修 | 教师设置总名额，填 0 停止选课。补考和重修单独记分，保留原成绩 |
| 分析与帮扶 | 查看学期均分和预警，向教师反馈学习进度 | 教师核查异常分布、制定帮扶方案，收到反馈后记录结果并结案 |

**成绩发布与复核**  首次送审后，该批次每个新版本都需要独立审批。通过后由教师在课程工作台确认发布。通过学生复核申请会撤回整批成绩，教师核对修正后需重新发布。

**选课与预警规则**  学生只能退出自己选修且尚未录入分数和备注的课程，0 分也算已录入。学期分析只统计已公布的课程批次，低于 60 分触发跟进提示。至少有 3 条成绩时，全班同分或至少半数不及格会提示教师复核。

**已有数据库升级**  H2 启动时自动补表。使用已有 MySQL 1.2 库时，请先备份并确认目标库，再执行[业务中心增量脚本](db/mysql/07-academic-workflows.sql)。该脚本新增 6 张表，本轮尚未在 MySQL 上实测。

**本地验证**  隔离 H2 下 118 项 Java 测试通过，64/64 条 API 路由均有 2xx 成功路径，90 次真实 HTTP 调用全部成功；JaCoCo 行/分支/方法覆盖 93.1% / 72.9% / 95.9%。前端单元测试与随包 Java 8 的 [Playwright 回归](frontend-src/e2e.mjs)通过，包括教师桌面端、学生手机宽度和成绩冲突处理。详见[全接口测试报告](docs/api-test-report.md)与[测试说明](docs/testing.md)。

## 2026-12-16 更新：M1–M5 界面与交互重构

本轮覆盖登录页、教师端四个工作页面和学生成绩页。教师可以从首页待办进入对应班级，核对修改前后的分数，保存草稿并确认公布。学生可以按学期查看已公布成绩。原有角色权限、接口和数据库结构保持不变。

| 阶段 | 页面或模块 | 主要改动 |
|---|---|---|
| M1 | 品牌与设计系统 | 统一折页标志、线性图标、暖白背景和石墨色主按钮。中文沿用系统字体，英文和数字使用本地 Geist。集中定义字号、间距、圆角、状态色、焦点及动效。 |
| M2 | 全局工作区 | 统一顶栏、面包屑、用户区和内容边距。教师侧边栏标明当前课程，窄屏改用横向导航。学生使用独立导航。 |
| M3-1 | 教师首页 | 优先展示待办及对应课程、班级和操作入口。课程批次展示录入进度，成绩分布和最近变更辅助复核。 |
| M3-2 | 班级与学生 | 班级按有学生和空班分组，支持班级搜索。名册可组合筛选姓名、学号、学籍和账号状态。学籍管理员点击姓名打开学籍档案抽屉，分开查看基础信息和异动记录。 |
| M3-3 | 我的课程 | 课程卡片突出名称、代码、学期和批次状态。可组合搜索课程与班级，展开详情查看各班进度，直接进入录入区或成员管理。 |
| M3-4 | 课程工作台 | 固定表头和学生列，合并检索与状态筛选。编辑时标明原分、新分及未保存数量。补强 CSV 预览、版本冲突核对和公布前二次确认。可刷新本课程最近 50 条变更记录。 |
| M4-1 | 我的成绩 | 学期概览显示平均分、公布进度和及格情况。课程默认按成绩降序排列，待公布课程置后且隐藏分值。支持搜索、筛选、排序和展开详情。 |
| M4-2 | 登录 | 采用居中单栏布局，增加口令显隐、验证中反馈和折叠帮助。错误集中在表单内显示。演示账号仅在 MOCK 模式出现，填充后仍需提交验证。 |
| M5 | 全局精修与验收 | 修复窄屏弹窗和拒绝访问页越界，统一弹窗键盘焦点管理，补充辅助名称，改善文字对比度和减少动态效果支持，清理旧布局样式。 |

### 教师录入与公布

| 快捷键 | 操作 |
|---|---|
| `/` | 在非输入区域聚焦学生搜索框 |
| `Enter` 或 `↓` | 下一行 |
| `Shift + Enter` 或 `↑` | 上一行 |
| `Esc` | 在成绩格内还原该格最近保存的值 |
| `Ctrl + S` 或 `⌘ + S` | 手动保存全班草稿，包括筛选隐藏的修改 |

- **成绩口径**：空白和纯空格按未录入处理。0 分是有效成绩，计入不及格。当前没有独立缺考字段，输入“缺考”会阻止保存。学生平均分只统计已公布课程，包含 0 分。
- **公布流程**：全班成绩有效后可确认。若仍有未保存的修改，二次确认后先保存再公布。公布后该批次只读，需更正时可退回草稿，学生暂时看不到该批次成绩。
- **批量操作**：CSV 导出读取服务器已保存数据。导入前先保存本地草稿，核对覆盖、空分和跨及格线的变化。发生版本冲突时对比原值、本地值和服务器值，应用选择后再次保存。含分数的行必须保留正确的学号和姓名，详见[成绩复核步骤](docs/grade-review.md)。

### 验收与交接

以下为合并前个人分支的验收记录，启动包校验值对应当时的构建。合并主线后保留教师备注、管理员权限、班均与 GPA 统计、全学期成绩单导出。

本轮在 Windows Chrome、隔离 H2 和 Vite MOCK 环境验收。前端构建通过，前端合并测试 2 项、Maven 测试 72 项、API 冒烟测试 62 项均通过。浏览器检查覆盖 390 至 1920px 的六种宽度，并验证了教师保存、确认公布和学生查分流程。M5 未复测真实 MySQL、其他浏览器或移动真机。

- [完整验收报告](docs/M5-acceptance.md) · [测试证据与启动包校验值](docs/M5-evidence.json)
- [开发交接说明](docs/DEV.md) · [设计源文件](docs/Xuejitai-Design.pen) · [组员交接包](docs/Xuejitai-Handoff.zip)。登录页和学生页的设计画板仍是旧版，交接包内 `previews/` 为 M5 阶段界面快照；当前 1.5.0 界面见 [用户手册](docs/user-guide.md) 中嵌入的 14 张截图与 [UI 截图规范](docs/ui-screenshot-guide.md)。
- [M1–M3-4 提交](https://github.com/JacqueesYann/The-First-Group/commit/fecef17cded6308f0bfc21613905fa11d366f14c) · [M4–M5 提交](https://github.com/JacqueesYann/The-First-Group/commit/6b20c1220b3fc24890d895afbbaa1fa048844843)

教师在「课程工作台」可先导出 CSV，再用「导入 CSV → 预览并核对」检查覆盖分数、跨及格线变化和漏报。**请保留模板首行的学期、课程与批次标识。旧文件需重新导出模板后复制成绩。** **有成绩的行必须保留正确的学号和姓名**。保存草稿遇到版本冲突时，点击「对比并合并」，选择需要保留的分数，再保存。详见[复测步骤及结果](docs/grade-review.md)。

## 文档导航

完整文档索引与权威级别见 [docs/README.md](docs/README.md)。

| 类别 | 文档 |
|---|---|
| 产品与需求 | [产品调研](docs/product-research.md)、[需求规格](docs/requirements-spec.md)、[用户故事与验收标准](docs/user-stories.md) |
| 接口与设计 | [接口契约（唯一事实源）](docs/api-contract.md)、[架构设计](docs/architecture.md)、[数据库设计](docs/database.md)、[算法说明](docs/algorithms.md)、[关键决策记录](docs/decisions.md) |
| 质量与验收 | [测试说明](docs/testing.md)、[全接口测试报告](docs/api-test-report.md)、[五维验收记录](docs/acceptance-rubric.md)、[H2/MySQL 压测对比](docs/load-test-comparison.md)、[多实例一致性验证](docs/multi-instance-report.md)、[运行观测](docs/performance-observability.md)、[成绩复核说明](docs/grade-review.md)、[风险登记册](docs/risk-register.md)、[UI 截图规范](docs/ui-screenshot-guide.md) |
| 业务流程 | [成绩复核申请](docs/grade-review-flow.md) |
| 部署与使用 | [部署运维手册](docs/deployment.md)、[使用手册](docs/user-guide.md)、[演示脚本](docs/demo-script.md)、[交付清单](docs/delivery-checklist.md) |
| 协作与治理 | [贡献指南](CONTRIBUTING.md)、[变更日志](CHANGELOG.md)、[项目计划](docs/project-plan.md)、[MIT License](LICENSE) |

## 浏览器端到端回归

在根目录执行 `npm ci --prefix frontend-src` 和 `npm exec --prefix frontend-src -- playwright install chromium`，再执行 `node frontend-src/e2e.mjs app.jar`。本机有 Chrome 时可设置环境变量 XJT_BROWSER=chrome 并跳过 Chromium 安装。脚本启动独立内存库和随机本机端口，退出时关闭浏览器与应用。

## 2026-12-16 发布前复测

基于 `a11c4d3` 加本地修复。[五维验收记录](docs/acceptance-rubric.md)列出学籍接口的独立用例、MySQL 回查结果与交付边界。三列 CSV 只更新成绩，保留教师备注。

## 学籍管理员和教师权限

普通教师仅可查看本人负责或已有教学批次关联的班级，成绩操作仍限本人课程。未分班学生、学籍流水、班级和学生维护由学籍管理员负责。管理员保留本人授课功能，不能改其他教师的成绩。首次建立授课关系可由教务在 t_class.owner_no 指定负责教师或预分配批次。

系统不自动授权管理员。由数据库维护者核准已修改初始口令的教师账号，在目标库使用参数化 SQL 更新单个账号，核对影响行数为 1 后重新登录。授权语句为 `UPDATE t_user SET role='admin', token_version=COALESCE(token_version,0)+1 WHERE username=? AND role='teacher' AND status='active'`。撤销时对调角色并同样递增版本号。演示库与生产库分开管理。

## 已有 MySQL 成绩表升级

先备份并在副本演练。选择目标库，使用具备 ALTER 权限的维护账号依次执行 [03-grade-remark.sql](db/mysql/03-grade-remark.sql) 与 [04-upgrade-1.2.sql](db/mysql/04-upgrade-1.2.sql)，核对负责教师与学分（新增列默认未分配和 2 学分），核对原分数和备注后再启动新版。脚本仅补缺失列，可重复执行。已存在但类型不符的列需单独评估。旧库禁止重跑清库建表脚本。

## 真实 MySQL 隔离验证

Windows 下使用 Node.js 20 以上、MySQL Server 8.4 和随包 JRE。在项目根目录运行 `node tools/mysql-check.mjs`。默认使用 `C:/Program Files/MySQL/MySQL Server 8.4/bin`，其他安装位置可设置环境变量 `MYSQL_BIN` 指向含 mysqld.exe 和 mysql.exe 的目录。

脚本在 target 下创建全新的数据目录，使用随机本机端口，核实数据目录后才执行建表与示例数据脚本。应用以 `mysql,prod` 和专用读写账号通过 TLS 连接。脚本测试当前根目录的 app.jar，重启独立实例检查持久性，正常关闭后移除临时数据库，在 target/mysql-check-* 保留运行日志。不会切换双击启动时的默认数据库。

## 预发布配置

使用 `mysql,prod` 启动前，由维护账号完成 SQL 初始化或旧库迁移。应用账号使用单独的连接凭据，仅授予目标库的 `SELECT`、`INSERT`、`UPDATE`、`DELETE` 权限。通过环境注入 `XJT_DB_URL`、`XJT_DB_USERNAME`、`XJT_DB_PASSWORD` 和 `XJT_AUTH_SECRET`。签名密钥应独立随机生成，至少 32 字节。跨主机连接应配置数据库 TLS。生产库的初始化资料应来自批准的学校数据，演示种子仅用于隔离验收库。生产启动不执行初始化 SQL、演示种子或批量姓名校正。

在预发布网关验证 HTTPS。健康接口 `/api/health` 在数据库不可用时返回 503。生产配置关闭两个调试台入口并忽略模拟故障请求头。对隔离的样本库可以运行 `python tools/api-smoke-test.py http://127.0.0.1:8090 --production` 检查主流程。脚本会写入样本成绩，勿用于业务库。

## 旧库升级（按批次确认学期）

先停止应用，并备份 H2 数据文件或导出 MySQL 数据库。新库使用现有建库脚本。旧 MySQL 库使用迁移工具，因为 `db/mysql/01-schema.sql` 用于全新初始化，会重建表。

用 JDK 17 启动 `tools/BatchTermMigration.java`，在 classpath 中提供与数据库对应的 JDBC 驱动。H2 的用户名通常为 `sa`，密码沿用原库配置。以下是 PowerShell 示例：

```powershell
$driver = 'C:\path\to\h2-2.1.214.jar'
$url = 'jdbc:h2:file:./data/xuejitai;MODE=MySQL;DATABASE_TO_LOWER=TRUE;CASE_INSENSITIVE_IDENTIFIERS=TRUE;IFEXISTS=TRUE'
$env:XJT_DB_USER = 'sa'
java -cp $driver tools/BatchTermMigration.java $url report pending-batches.tsv
# 审核后，将报告另存为 confirmed-batches.tsv，为每行填写 semester_id。
java -cp $driver tools/BatchTermMigration.java $url apply confirmed-batches.tsv
```

MySQL 使用 Connector/J 和现有 JDBC URL，用户名与口令通过 `XJT_DB_USER`、`XJT_DB_PASSWORD` 传入。缺少映射、未知学期、重复映射、越界成绩或孤儿批次关系会阻止升级。旧库已物理删除的班级按批次创建归档身份，其名称与成员仍可查看。迁移保留原批次主键及成绩行。旧课程日志保留在数据库；由于旧记录未保存可靠的课程所有者，这些记录需由维护者先核对归属才可对教师展示。完成后核对批次、成员和成绩数量，再启动新版应用。MySQL 的 DDL 会自动提交，整库恢复应从预先制作的备份完成。

开发演示请在 Vite 开发地址上显式添加 `?mock=1`。正常运行时后端不可达会显示重试入口。新建学生首次登录时须修改初始口令，退出登录会请求服务端注销该账号所有设备的会话。


后端 + 前端界面已经打在一起：**启动后打开 `http://localhost:8090` 就是完整系统**，六个页面用的是真实接口和真实数据库，不再是 MOCK 数据。

接口：登录鉴权与改密、教师首页概览、班级与学生、学籍档案与异动记录、课程与批次、成绩录入/保存/确认/只读/CSV 导入导出、成员增删、变更记录、学生成绩与成绩单导出、业务中心（申请审批/选课与考试/分析与帮扶）、成绩复核、通知与服务端权威合并、算法能力与运行观测。

- 接口契约（唯一事实源）：[docs/api-contract.md](docs/api-contract.md)
- 用户故事与验收标准：[docs/user-stories.md](docs/user-stories.md)
- 全部文档索引：[docs/README.md](docs/README.md)
- 技术栈：Java 8 · Spring Boot 2.7.18 · MyBatis-Plus 3.5.3.2 · H2（MySQL 兼容模式，免安装）
- 真实 MySQL：`db/mysql/01-schema.sql` + `02-seed.sql`，切换见下文

> 为什么不是 Spring Boot 3：SB3 要求 JDK 17+，本机只有 JDK 8。除 `javax→jakarta` 外，代码与 SB3 写法一致，换 JDK 17 后改父版本即可。

## 0. 打开哪个地址

| 地址 | 是什么 | 给谁用 |
|---|---|---|
| **<http://localhost:8090>** | **六页可视化界面**（真实数据）：登录 → 教师首页 / 班级与学生 / 我的课程 / 课程工作台 / 我的成绩 | 演示、验收 |
| <http://localhost:8090/console.html> | 接口调试台：点按钮登录、点接口看 JSON | 联调、排查 |
| <http://localhost:8090/h2-console> | 数据库控制台（JDBC URL 见下） | 看表、改数据 |
| <http://localhost:8090/api/health> | 探活 | 脚本 |

常见误操作：

| 你看到的 | 原因 | 正确做法 |
|---|---|---|
| 满屏 XML（`<project ...>`） | 你把 **`pom.xml`** 拖进了浏览器，它是 Maven 配置 | 不用打开它。启动用 `启动系统.cmd` |
| H2 控制台报 `<数据库> not found` | 用了默认的 `jdbc:h2:~/test`，那是用户目录下一个不存在的库 | JDBC URL 改成 **`jdbc:h2:file:./data/xuejitai`**，用户 `sa`，密码留空 |
| 在文件夹里找 `http://localhost:8090` | **它是网页地址，不是文件**，文件夹里没有也不会有 | 先启动服务（桌面双击 **`学绩台系统-双击启动.cmd`**），再在**浏览器地址栏**输入该地址。一键脚本会自动启动并打开浏览器 |

> 提示：不要用浏览器打开 `src/`、`pom.xml`、`*.java` 这些源文件——想看代码请用 IDEA / Eclipse / VS Code 打开整个文件夹。

## 1. 启动

**双击 `启动系统.cmd`** —— 用包内自带的 JRE 启动，自动打开浏览器（已启动时只开浏览器）。

> 交付包形态：`app.jar`（前后端一体）+ `jre\`（内置 Temurin JRE 8）+ `data\`（首次运行自动生成）。
> 目标机器**不需要安装 Java、不需要联网、不需要数据库**。

开发者要自己改代码重新打包，才需要 Maven + JDK。在**仓库根目录**执行：

```powershell
mvn package -DskipTests
# PowerShell 下 -D... 必须加引号，否则会报「找不到或无法加载主类 .encoding=UTF-8」
java "-Dfile.encoding=UTF-8" -jar target/xuejitai-backend-1.5.0.jar
```

> `启动系统.cmd` 启动的是根目录 **`app.jar`**，不是 `target/` 里的包。改完代码后若仍双击启动，需先把新包拷过去：  
> `Copy-Item -Force target\xuejitai-backend-1.5.0.jar app.jar`，再关掉旧进程后重新双击。
> cmd.exe 里也可以写成：`java -Dfile.encoding=UTF-8 -jar target\xuejitai-backend-1.5.0.jar`（cmd 不强制引号）。

- **可视化界面**：<http://localhost:8090> —— 六个页面 + 真实接口（前端产物已打进 jar）
- **接口调试台**：<http://localhost:8090/console.html>
- 服务：<http://localhost:8090/api/health>
- H2 控制台：<http://localhost:8090/h2-console>，**JDBC URL 必须改成** `jdbc:h2:file:./data/xuejitai`（默认的 `~/test` 会报 `Test not found`），用户 `sa`，口令空
- 数据落在 `data/` 目录，**删掉 `data/` 再启动就回到初始种子**

首次启动会自动建表并写入种子数据（`schema-h2.sql` + `data-h2.sql`，幂等，重启不重复插入）。

## 2. 账号

| 身份 | 登录名 | 口令 | 说明 |
|---|---|---|---|
| 教师 | `T0012` | `123456` | 四门课程、8 个批次 |
| 学生 | `20230101` | `123456` | 李明，计算机2101 |
| 停用学生 | `20230110` | `123456` | 郑楠：账号停用 + 无班级归属 |

学号即登录名；在班级页新增学生时账号会同步创建（初始口令为随机生成的 10 位数字，仅向创建者展示一次）。新学生首次登录会强制修改口令，未改密前仅可调用 `/api/auth/password` 与 `/api/auth/logout`。

> 根路径 `/` 是六页可视化界面（`src/main/resources/static/index.html`）；接口调试台是 `/console.html`（`src/main/resources/static/console.html`），可以直接点按钮登录并查看各接口的真实返回。

## 3. 接口一览（全部 `/api` 前缀）

| 方法 | 路径 | 说明 |
|---|---|---|
| GET | `/desk` | 查询教师待办、分布或学生成绩通知 |
| POST | `/desk/read` | 按账号保存通知已读状态 |
| POST | `/desk/compare` | 核对冲突批次的最新成绩与变更记录 |
| POST | `/desk/merge` | 服务端向量时钟三方合并，给出权威合并建议 |
| GET | `/requests` | 查询可申请批次和审批记录 |
| POST | `/requests` | 提交送审、复核或休复学申请 |
| POST | `/requests/{id}/decision` | 审批并保存处理意见 |
| GET | `/registration` | 查询选课名额、未及格课程及考试记录 |
| POST | `/registration/{id}` | 设置名额、选退课、报名或登记考试结果 |
| GET | `/insights` | 查询学期趋势、异常提示与帮扶记录 |
| POST | `/insights/{id}` | 制定方案、提交反馈或结案 |
| GET | `/student/reviews` | 学生查询本人的成绩复核申请 |
| POST | `/student/reviews` | 学生提交成绩复核申请 |
| GET | `/teacher/reviews` | 教师查询待核准或已处理的复核申请 |
| POST | `/teacher/reviews/{id}/approve` | 教师核准复核申请（批次退回草稿） |
| POST | `/teacher/reviews/{id}/reject` | 教师驳回复核申请 |
| GET | `/algo/stats` · `/algo/risk` | 统计排名、分布与学业风险/窗口异常 |
| POST | `/algo/cell-merge` · `/algo/csv-analyze` · `/algo/schedule` | 单元格 CRDT 合并、CSV 清洗与约束求解 |
| GET | `/metrics` | 运行观测：耗时分布、JVM 内存与慢 SQL（仅 admin） |
| POST | `/admin/users/{username}/unlock` | 管理员解锁账号并清零失败次数 |
| POST | `/admin/users/{username}/reset-password` | 管理员重置口令（随机初始口令） |
| POST | `/auth/login` | 登录，返回 token（`X-Simulate-Failure: 1` 可演示 500） |
| POST | `/auth/logout` | 退出（当前账号所有设备的 token 立即失效） |
| GET | `/auth/me` | 当前身份 |
| GET | `/health` | 探活（无需 token） |
| GET | `/teacher/bootstrap` | 一次性取全量（班级+名单、课程+批次+成绩、变更、无归属）**联调用** |
| GET | `/teacher/overview` | 首页 KPI + 批次树 + 待办 + 变更 |
| GET/POST | `/classes` | 班级列表 / 新建 |
| GET | `/classes/{name}/students` | 名单 |
| PATCH/DELETE | `/classes/{name}` | 重命名 / 删除（只删关系） |
| POST | `/classes/{name}/students` | 添加学生（学号重复 409） |
| PATCH | `/students/{no}` | 改姓名 |
| POST | `/students/{no}/transfer` | 转班 |
| GET | `/students/unassigned` | 无班级归属名单 |
| PATCH | `/students/{no}/enrollment` | 编辑学籍档案（入学年份/专业/状态），原因必填、逐项留痕 |
| GET | `/status-changes?student=&limit=` | 学籍异动流水（按学号或全部） |
| GET/POST | `/courses` | 课程列表 / 新建（代码重复 409） |
| GET | `/courses/{code}` `/stats` | 课程详情 / 课程级统计 |
| GET | `/courses/{code}/batches/{klass}` | 批次详情（成绩、成员、变更） |
| PUT | `.../grades` | 阶段性保存（版本冲突 409、非法值 400） |
| POST | `.../confirm` | 最终确认（缺项 400 逐条点名） |
| POST | `.../members` | 加入成员（已确认批次自动退回草稿） |
| DELETE | `.../members/{no}` | 移出成员（已确认 403） |
| GET | `/semesters` · `/student/grades?semester=` | 学生学期与成绩 |
| GET | `/student/transcript.csv` | 导出学生全学期成绩单 CSV（仅本人） |
| POST | `/auth/password` | 修改口令（校验原口令，成功后旧 token 失效） |
| GET | `/changes` · `/changes/page` | 变更记录（仅教师；page 支持筛选与分页） |
| PATCH/DELETE | `/courses/{code}` | 课程改名 / 删除（有批次的课程不能删） |
| POST/DELETE | `/courses/{code}/batches` · `.../batches/{klass}` | 开设 / 删除批次（有成绩的批次不能删） |
| POST | `.../batches/{klass}/reopen` | 已确认批次退回草稿（仅教师，版本冲突 409） |
| GET | `.../batches/{klass}/grades.csv` | 导出成绩 CSV（UTF-8 BOM，Excel 不乱码） |
| POST | `.../batches/{klass}/grades/preview?version=N` | 预览 CSV 导入差异与冲突（不写入数据库） |
| POST | `.../batches/{klass}/grades/import?version=N` | 导入 CSV（整份校验，出错全部不写入） |

请求/响应细节、错误码、字段含义见 [docs/api-contract.md](docs/api-contract.md)；全部 64 条路由的实测成功记录见 [docs/api-test-report.md](docs/api-test-report.md)。

## 4. 业务红线落在哪

| 规则 | 实现位置 |
|---|---|
| 留空 ≠ 0；未录入不计不及格 | `common/ScoreUtil` + `common/Stats` |
| 只有已确认批次学生才可见 | `service/StudentGradeService`（pending 行强制 `score = null`） |
| 全班合法才可确认 | `service/BatchService#confirm`（返回 `offenders`） |
| 保存 ≠ 公布 | `BatchService#saveGrades` 只改草稿与版本号 |
| 已确认只读 | `BatchService` 对 `confirmed` 返回 403 `CONFIRMED_LOCKED` |
| 已确认批次加成员退回草稿 | `BatchService#addMembers` |
| 并发冲突 | `BatchService#checkVersion`（409 + 双版本号） |
| 审批留痕 | `service/ChangeService`（只有 insert，没有改/删接口） |
| 学籍异动留痕 | `service/ClassService#logStatusChange` + `t_status_change`（只增不改；编辑学籍、入学、转班、删班自动写入） |
| 删除班级不级联 | `service/ClassService#delete`（学生置空、批次保留） |

## 5. 自测

```bash
python tools/api-smoke-test.py
```

按契约逐条断言：登录四种结果、越权 401/403、KPI 与种子一致、班级 CRUD 与重复拒绝、成绩非法值、版本冲突、缺项确认、只读、加成员退回草稿、学生端公布口径、历史学期。当前 **63 项全部通过**（详见 [测试说明](docs/testing.md)）；v1.5 新增接口由 `ApiIntegrationTest` 与 [全接口测试报告](docs/api-test-report.md) 覆盖。

> 脚本会改数据；只对隔离实例执行，跑完删 `data/` 重启即可复位。

## 6. 切到真实 MySQL 5.7

已用独立 MySQL 8.4.9 样本库验证新库初始化、旧库备份还原、批次迁移和 62 项 API 冒烟检查。实际部署账号、目标数据库版本和生产数据映射需要在预发布环境分别验证。

1. DBeaver / Navicat 里依次执行 `db/mysql/01-schema.sql`、`db/mysql/02-seed.sql`
2. 改 `src/main/resources/application-mysql.yml` 里的连接信息
3. 启动加参数（PowerShell）：`java -jar target/xuejitai-backend-1.5.0.jar --spring.profiles.active=mysql`

MySQL 档里已把 `spring.sql.init.mode` 设为 `never`，避免应用反复执行 DDL。

## 7. 目录

```
xuejitai-backend/
├─ docs/api-contract.md        接口契约（先改这里再改代码）
├─ db/mysql/                   01-schema.sql、02-seed.sql 及 03~07 增量迁移脚本
├─ tools/gen-seed.py           生成 H2/MySQL 两份种子（同一数据源）
├─ tools/api-smoke-test.py     接口自测
├─ tools/capture-ui-screenshots.mjs  采集 14 张 UI 截图到 docs/images/ui/
├─ src/main/resources/static/index.html      根路径：六页可视化界面（前端构建产物）
├─ src/main/resources/static/assets/         界面用到的 JS/CSS
├─ src/main/resources/static/console.html    接口调试台
├─ 启动系统.cmd                一键启动（双击）
└─ src/main/java/com/xuejitai/
   ├─ controller/              参数收发与角色守卫（Auth/Teacher/Class/Course/Student/Desk/Request/Registration/Insights/Algo/Metrics/Admin/Review 等）
   ├─ service/                 判定与业务规则（含 GradeReviewService）
   ├─ algo/                    向量时钟 CRDT、统计排名、CSV 清洗、学业风险与约束求解
   ├─ mapper/                  MyBatis-Plus BaseMapper
   ├─ entity/                  表结构映射
   ├─ common/                  统一响应、异常、统计口径、角色守卫
   └─ config/                  token、拦截器、CORS
```

## 8. 前端怎么接进来的

前端源码在本仓库的 `frontend-src/`，构建产物放进 `src/main/resources/static/`，由 Spring Boot **同源托管**（浏览器只访问 `http://localhost:8090`）。数据层改造集中在：

| 文件 | 作用 |
|---|---|
| `frontend-src/src/services/http.js` | fetch 封装，把后端的 `{code,message,data}` 归一化成与 MOCK 相同的 `{status,code,message,data}` |
| `frontend-src/src/services/remote.js` | 取数映射（bootstrap / 学期成绩）+ 写接口封装 |
| `frontend-src/src/services/boot.js` | 默认使用 API 模式，后端不可达时提示重试。仅 Vite 开发环境显式添加 `?mock=1` 时启用 MOCK |
| `frontend-src/src/services/store.js` | `store.mode`；页面只读 `store.data` |

**两种跑法**：

- **交付 / 演示**：后端托管（`http://localhost:8090`）→ 真实数据，右下角显示「真实后端」，状态切换器隐藏；
- **日常开发**：`frontend-src` 里 `npm run dev`（Vite，默认 `http://localhost:5173`）+ 后端 `8090`；`vite.config.js` 已把 `/api` 代理到后端，探测成功后进入 API 模式；后端不可达时显示重试入口。开发预览可显式添加 `?mock=1`。

写操作：成绩格等即时编辑场景先给出本地反馈，提交以服务端响应为准，提交期间按钮置为待处理；被拒绝则提示并重新拉取。**确认公布前会先把未保存成绩存草稿**——后端按库校验，不按界面。

### 8.1 日常开发（推荐：前后端分开跑）

日常改代码**不要**每次 `build` → 拷 `static/` → `mvn package` → 覆盖 `app.jar`。那是交付步骤。

首次拉前端依赖（只需一次）：

```powershell
cd frontend-src
npm install
```

开两个终端，都在仓库相关目录执行：

**终端 A — 后端（改 Java / yml / SQL 后重启本终端）**

```powershell
# 仓库根目录
mvn spring-boot:run
# 或已有 jar 时：
# java "-Dfile.encoding=UTF-8" -jar target/xuejitai-backend-1.5.0.jar
```

**终端 B — 前端（改 Vue 自动热更新，一般不必重启）**

```powershell
cd frontend-src
npm run dev
```

浏览器打开 Vite 提示的地址（一般是 **<http://localhost:5173>**）。右下角应显示「真实后端」。

| 你改了什么 | 日常怎么做 |
|---|---|
| **只改前端**（`frontend-src/`） | 保存即可热更新；**不要** `npm run build`，也**不要**拷到 `static/` |
| **只改后端**（Java / yml / SQL） | 重启终端 A（或 IDE 里重启应用）；前端终端不用动 |
| **只想看 MOCK 原型** | 只开终端 B、不启后端即可 |

> - 代理已在 `frontend-src/vite.config.js` 配置：`/api` → `http://localhost:8090`。  
> - 后端 CORS 已放行 `http://localhost:5173`（有代理时浏览器仍视为同源请求）。  
> - 日常改后端不必 `mvn clean`；`clean` 会清空 `target/`，只在构建异常时再用。

### 8.2 交付 / 更新双击启动（合并进 jar）

演示、验收、或要用 `启动系统.cmd` / 根目录 `app.jar` 时，再走下面步骤。所有命令在**仓库根目录**执行。

| 你要做什么 | 步骤 |
|---|---|
| **打交付包 / 更新双击启动** | 同步前端 → `mvn package -DskipTests` → 覆盖 `app.jar` → 关掉旧进程再双击 `启动系统.cmd` |
| **只验证 target 包** | 同步前端（若改了界面）→ `mvn package -DskipTests` → 直接跑 `target/*.jar`（不必覆盖 `app.jar`） |

前端构建并同步到后端静态目录（PowerShell）：

```powershell
cd frontend-src
npm run build
cd ..
# 只覆盖界面产物，保留 console.html；先清旧的 hashed 资源避免残留
Remove-Item src\main\resources\static\assets\* -Force -ErrorAction SilentlyContinue
Copy-Item -Force frontend-src\dist\index.html src\main\resources\static\index.html
Copy-Item -Force frontend-src\dist\assets\* src\main\resources\static\assets\
```

打包并用新包启动（PowerShell）：

```powershell
mvn package -DskipTests
# 开发直接跑 target 包：
java "-Dfile.encoding=UTF-8" -jar target/xuejitai-backend-1.5.0.jar
# 若仍用「启动系统.cmd」，必须先覆盖交付副本：
Copy-Item -Force target\xuejitai-backend-1.5.0.jar app.jar
```

> - **PowerShell** 里 JVM 参数 `-D...` 要加引号；漏掉会报 `找不到或无法加载主类 .encoding=UTF-8`。  
> - **cmd.exe** 可用：`java -Dfile.encoding=UTF-8 -jar target\xuejitai-backend-1.5.0.jar`。
> - `启动系统.cmd` 只认根目录 `app.jar`：只更新 `static/` 或只生成 `target/*.jar` 而不覆盖 `app.jar`，双击启动仍是旧界面。  
> - 换包前先关掉旧的「Xuejitai server」窗口，避免 8090 仍被旧进程占用；浏览器建议 Ctrl+F5。

## 优化修改记录

> 以下为 2026-12-07 ~ 2026-12-23 的历史记录；每完成一项优化，在此追加一行并单独提交一次。当前状态以正文及 [CHANGELOG.md](CHANGELOG.md) 为准。

| 序号 | 修改时间 | 对应优化项 | 修改内容 |
|---|---|---|---|
| 1 | 2026-12-07 14:58 | 重启会覆盖已修改的数据 | 新增 `SeedInitializer`：种子数据 `data-h2.sql` 仅在 `t_user` 为空（空库）时导入一次；`application.yml` 移除 `spring.sql.init.data-locations`，不再每次启动执行 `MERGE` 覆盖教师改过的成绩、已确认的批次和学生口令。想回到初始种子：删除 `data/` 目录再启动。MySQL profile 不受影响。 |
| 2 | 2026-12-07 15:05 | 已确认批次无法退回草稿 | 新增接口 `POST /api/courses/{code}/batches/{klass}/reopen`（请求体 `{version}`，仅教师）：已确认批次退回草稿，版本号 +1，清空 `confirmed_at`，公布随之撤销；非已确认批次返回 400；版本号落后返回 409；写入一条变更记录。已在临时库验证：确认 → 退回 → 改分全部符合预期。前端暂未加按钮。 |
| 3 | 2026-12-07 15:10 | 口令明文存储；token 密钥写死 | 1）新增 `PasswordHasher`：口令改用 PBKDF2-HMAC-SHA256 + 随机盐存储（格式 `pbkdf2$迭代$盐$哈希`，JDK 自带，无新增依赖）；登录校验通过后，旧明文口令自动升级为哈希；新建学生的初始口令 `123456` 也以哈希存储。2）`t_user.password` 扩为 `VARCHAR(160)`，`schema-h2.sql` 中加入幂等的 `ALTER`，旧库自动放宽；`db/mysql/01-schema.sql` 同步修改，已有 MySQL 库需手动执行 `ALTER TABLE t_user MODIFY password VARCHAR(160) NOT NULL`。3）token 密钥改为读取环境变量 `XJT_AUTH_SECRET`，未设置时仍用演示密钥，但启动日志会告警。已在旧库副本上验证：旧账号登录后升级为哈希、新建学生可登录、重启后登录与错误口令拒绝均正常。 |
| 4 | 2026-12-07 15:17 | 学生改名后成绩表仍显示旧名字（原第 15 项） | 1）`ClassService.renameStudent` 在更新学生与账号之外，同步更新 `t_grade.student_name`；2）新增 `NameReconciler`：启动时一次性校正历史上已不一致的姓名（只更新不一致的行，可重复执行）。已在旧库副本上验证：手工制造的 2 条不一致启动后被校正；改名后批次详情与 `bootstrap` 均显示新名字。 |
| 5 | 2026-12-07 15:22 | 成绩查询全表加载（原第 10、12 项） | `CourseService` 中三处 `gradeMapper.selectList(null)` + 重复的分组代码，合并为私有方法 `gradesByBatchIds`：只按所需批次 ID（`IN`）查询成绩。其中 `detail(code)` 原先会加载全库成绩，现在只取该课程批次的成绩；`list()` / `listWithGrades()` 本就要覆盖全部批次，查询范围不变，但不再重复代码。对同一份库副本用旧、新代码抓取 `/api/courses`、`/api/courses/CS101`、`/stats`、`/api/teacher/bootstrap`、`/overview` 五个接口，响应逐字节一致。 |
| 6 | 2026-12-07 15:28 | 直接关窗口 / 强杀进程会丢最近的写入（第 1、3 项验证中发现） | H2 连接串加 `WRITE_DELAY=0`：每次提交立即写入数据文件，默认的延迟落盘（约 0.5~1 秒）会让刚保存的成绩、刚建的账号在强杀后丢失。用同一套测试对比：连续新建 8 个学生后立即强杀进程并重启，修复前仍存在 0 个，修复后仍存在 8 个。注意：仓库里的 `app.jar` 是旧构建，需要重新 `mvn package` 才会带上第 1~6 项的全部修改。 |
| 7 | 2026-12-07 15:33 | 完全没有测试（原第 21 项） | 新增 26 个自动化测试，`mvn test` 运行：`ScoreRulesTest`（成绩判定边界、未录入与不及格分开计数、0 分合法）、`PasswordHasherTest`（哈希、加盐、旧明文兼容、畸形输入）、`ApiIntegrationTest`（内存 H2 + 真实种子，每个用例事务回滚）：登录成功/错误口令/停用账号/缺字段/旧明文升级、无 token 与角色越权、非法分数整批拒绝且不写库、版本冲突、保存递增版本、0 分与清空、未录入时拒绝确认、确认后只读、退回草稿、已确认批次加成员退回草稿、草稿分数不泄漏给学生、确认公布与退回撤销、改名同步、重启种子不覆盖。测试同时发现并修复第 2 项的一个 bug：`reopen` 接口响应里的 `confirmedAt` 仍是旧值（库里已清空，响应用的是内存对象）。 |
| 8 | 2026-12-07 15:37 | 成绩保存的并发竞争（原第 3 项） | `BatchService` 新增 `persist`：保存、确认、退回、加/移成员五处写回批次时，统一带 `WHERE version = 读取时的版本` 条件并 +1，更新 0 行即抛 409 `VERSION_CONFLICT` 并回滚事务，避免版本检查与写回之间被别的请求抢先提交后出现后写覆盖先写。新增 `ConcurrencyTest`：6 个线程用同一版本号并发保存，只允许 1 个成功、其余 5 个返回 409。已做反向验证：临时去掉版本条件后该测试失败（6 个全部成功）。 |
| 9 | 2026-12-07 15:38 | 删除班级逐个学生 UPDATE 并逐条写日志（原第 4 项） | `ClassService.delete`：学生与批次的班级归属各改为一条批量 `UPDATE`，原来「每个学生一次 UPDATE + 一条变更记录」改为只写一条汇总记录（含涉及学生姓名，最多列 8 人）。行为不变：学生、成绩、批次全部保留，学生记住原班级。新增集成测试：删除班级后成绩/批次数量不变、学生变为无归属并记住原班级、变更记录只新增 1 条。 |
| 10 | 2026-12-07 15:40 | SQL 日志一直打到标准输出（原第 22 项） | `application.yml` 去掉 `mybatis-plus.configuration.log-impl: StdOutImpl`，新增 `application-sqllog.yml`；排查问题时加启动参数 `--spring.profiles.active=sqllog` 才打印 SQL。已验证：默认启动并访问接口，日志中 SQL 行数为 0；加 `sqllog` 后有 10 行。 |
| 11 | 2026-12-07 15:41 | `.gitignore` 缺少常见忽略项（原第 23 项，部分） | `.gitignore` 增加 `.vs/`（Visual Studio 缓存，此前一直显示为未跟踪文件）与 `node_modules/`。**未处理**：`jre/`（175 个文件）、`app.jar`、`frontend-src/node_modules/`（735 个文件）早已被仓库跟踪，忽略规则对已跟踪文件无效；是否用 `git rm --cached` 把它们移出仓库需要确认，因为 README 把 `app.jar + jre/` 作为交付包形态。 |
| 12 | 2026-12-07 15:44 | 没有登录限流，口令可被暴力尝试（原第 7 项） | 新增 `LoginAttemptService`：同一登录名连续失败 5 次后锁定 5 分钟，返回 429 `TOO_MANY_ATTEMPTS`，锁定期间连正确口令也拒绝；登录成功清零；登录名统一小写（大小写不能绕过）；不存在的账号同样计数（不能靠是否被锁探测账号是否存在）。次数与时长可通过 `xjt.auth.max-failures` / `lock-minutes` 调整。状态在内存，重启清空。取舍：按登录名统计意味着别人故意输错可以把某账号锁几分钟。新增 4 个测试（锁定、成功清零、大小写、未知账号）；同时补充 `docs/api-contract.md` 的 429 与 `reopen` 接口说明。 |
| 13 | 2026-12-07 15:47 | 班级名单 N+1 查询（原第 11 项，部分） | `ClassService.roster` 的账号状态改为一次 `IN` 查询取回（`accountStatuses`），原来每个学生单独查一次 `t_user`；`/api/classes/{name}/students` 与 `/api/teacher/bootstrap` 因此不再随学生人数增加查询次数。新增回归测试：用 MyBatis 拦截器统计 `UserMapper` 查询次数，名单接口最多 2 次（鉴权 1 + 名单 1）。已做反向验证：换回旧代码后 9 个学生需要 10 次查询，测试失败。**未处理**：`CourseService.teacherName`（按课程查教师名，课程数很少）、`StudentGradeService.derivedRows`（按课程查成绩，仅限单个学生的课程数）仍有循环单查。 |
| 14 | 2026-12-07 15:50 | `node_modules` 被仓库跟踪（原第 23 项，剩余部分） | 执行 `git rm -r --cached frontend-src/node_modules`，将 735 个依赖文件移出版本库，本地文件保留（`.gitignore` 已有 `node_modules/`，此后不再被跟踪）。`jre/` 与 `app.jar` 未动，因为它们是 README 描述的交付包形态。注意：历史提交中仍保留这些文件，仓库体积不会因此减小。克隆后需先执行 `npm install` 再构建前端。 |
| 15 | 2026-12-07 15:55 | CORS 全开放、H2 控制台、数据库口令写死（原第 8 项） | 1）CORS 由 `allowedOriginPatterns("*")` 改为读取 `xjt.cors.allowed-origins`，默认只放行本机 Vite 开发端口 `5173`（前端由本服务同源托管，正常使用不需要跨域）；置空则完全不开放。2）H2 控制台默认保留（README 中的演示功能），显式 `web-allow-others: false` 只允许本机访问。3）新增 `application-prod.yml`（`--spring.profiles.active=prod`）：关闭 H2 控制台、不开放跨域、未设置 `XJT_AUTH_SECRET` 时拒绝启动。4）`application-mysql.yml` 的账号口令支持 `XJT_DB_USERNAME` / `XJT_DB_PASSWORD` 覆盖。新增测试：跨域预检只放行 5173、陌生来源 403；`TokenServiceTest` 验证 prod 拒绝演示密钥。已实际启动验证：prod 无密钥时拒绝启动，有密钥时 `/h2-console` 返回 404、跨域预检 403。 |
| 16 | 2026-12-07 16:02 | token 无法吊销、缺少修改口令接口（原第 9 项、第 5 项剩余部分） | 1）`t_user` 新增 `token_version`、`must_change_password` 两列（H2 启动时 `ADD COLUMN IF NOT EXISTS` 自动补齐，MySQL 建表脚本同步）。token 载荷加入版本号，鉴权拦截器比对账号当前版本，不一致返回 401。2）`POST /api/auth/logout` 由"只回成功"改为版本 +1，该账号所有设备的 token 立即失效。3）新增 `POST /api/auth/password`：校验原口令（与登录共用失败计数和锁定）、新口令 6～32 位且不能与原口令或初始口令相同；成功后版本 +1 并返回新 token。4）教师新建的学生标记"需改密"，登录和 `/api/auth/me` 返回 `mustChangePassword`；**只做提示不强制拦截**，因为前端暂无改密页面，强制会让新学生无法使用。5）兼容：升级前的三段式 token 按版本 0 处理，已登录用户不会被踢下线。新增 7 个测试（共 45 个全部通过）；临时去掉版本比对后其中 3 个失败。另用旧版 `app.jar` 建库后换新代码启动验证：自动加列成功、旧 token 继续可用、退出登录后旧 token 和其他会话均返回 401。前端退出按钮目前只清本地登录态，未调用该接口。 |
| 17 | 2026-12-07 16:04 | 变更记录只能取最近 N 条（原第 16 项） | 新增 `GET /api/changes/page`（仅教师）：支持按课程、类型（`score` / `batch`）、关键字（匹配对象、变更内容、原因、操作人）、起止时间筛选，分页返回 `items / total / page / size / pages`，每页上限 200。原有 `GET /api/changes` 返回格式不变，仅把 `limit` 上限设为 200，避免一次拉取全表。新增 3 个测试：逐页遍历无重复、无遗漏且按时间倒序；各筛选条件的结果数与数据库直接统计一致；超大页长被截断、学生访问返回 403。共 48 个测试全部通过。 |
| 18 | 2026-12-07 16:10 | 成绩只能逐个录入，不能批量导入导出（原第 17 项） | 1）新增 `GET …/batches/{klass}/grades.csv` 导出：带 UTF-8 BOM，Excel 直接打开不乱码；中文文件名按 RFC 5987 编码；以 `= + - @` 开头的单元格加前缀 `'`，防止 CSV 公式注入。2）新增 `POST …/batches/{klass}/grades/import?version=N` 导入：请求体为 CSV 原文，自动识别 UTF-8 和 Excel 默认的 GBK；空成绩行跳过、不清空已有分数；校验、版本号、已确认只读全部复用原有保存逻辑，任何一处出错整份不写入；变更记录原因记为「CSV 导入」。暂未改前端，需要通过接口调用。新增 9 个测试（导出格式、往返导入、GBK、空格跳过、6 类非法输入、版本冲突、已确认锁定、转义与防公式注入），共 57 个全部通过。另启动打包后的 jar 实测：下载响应头、BOM 和 GBK 导入均正常。 |
| 19 | 2026-12-07 16:13 | 课程只能创建、批次没有开设入口（原第 18 项的低风险部分） | 1）`PATCH /api/courses/{code}` 修改课程名称（代码不可改），当前学期学生端立即显示新名称，历史学期保持原名。2）`DELETE /api/courses/{code}` 只能删除没有批次的课程。3）`POST /api/courses/{code}/batches` 按班级开设批次，自动加入该班当前学生，本班学生当前学期立即看到这门课（未公布）。4）`DELETE /api/courses/{code}/batches/{klass}` 只能删除未确认且一个成绩都没录入的批次，不提供级联删除，删除带版本条件防并发。以上操作均写变更记录。**未做教师账号管理**：系统没有管理员角色，直接开放会让任一教师都能停用其他教师，属于高风险，已在文档注明。新增 3 个测试，共 60 个全部通过；临时去掉"有成绩不能删"的保护后相应测试失败。 |
| 20 | 2026-12-07 16:34 | 学生转班的口径没有文档（原第 19 项） | 在 `docs/api-contract.md` 4.3 节补充「转班口径」表：转班只改学生当前归属，原班批次的成员与成绩不动，不会自动加入新班批次，历史学期不受影响，当前学期课程列表改为按新班批次推导；同时注明已知限制（新班已确认批次未加入该生时，学生端显示已公布但分数为空）和操作建议。第 6 节业务规则表新增一行。新增 1 个测试锁定该口径（成绩行不增不减、原班分数与版本不变、新班批次不自动出现该生），共 61 个测试全部通过。 |
| 21 | 2026-12-07 16:36 | 课程统计只有计数，没有平均分和分数段（原第 20 项） | `/api/courses/{code}/stats` 与批次详情的 `batch` 对象新增 `avg`（保留一位小数）、`max`、`min` 和 `bands`（不及格 / 60-69 / 70-79 / 80-89 / 90-100，100 分归入最后一段）。只统计合法成绩，未录入和非法值不计入，全部未录入时三项为 `null`；原有字段含义不变，前端不改也能继续工作。新增 5 个测试：边界分数（0、59、60、69、100）的分段、未录入与非法值排除、平均分四舍五入、空列表安全，以及接口端到端（含学生访问 403）。共 66 个测试全部通过。 |
| 22 | 2026-12-08 09:55 | README 接口一览与代码不同步 | 补齐第 2、16、17、18、19 项优化新增的 7 个接口；修正 `/auth/logout` 已不是"token 无状态"的旧说明。 |
| 23 | 2026-12-10 11:30 | 缺少学籍档案与异动追溯 | `t_student` 新增 `enroll_year` / `major` / `status` / `status_updated_at`（H2 用 `ALTER ... IF NOT EXISTS` 兼容老库），新增只增表 `t_status_change`。新增 `PATCH /api/students/{no}/enrollment`（入学年份/专业/学籍状态，原因必填、逐项留痕，非法状态 400 `INVALID_STATUS`）与 `GET /api/status-changes`（按学号或全部）。新生入学、转班、删除班级自动写入异动。教师端「班级与学生」页新增学籍状态列、学籍编辑弹窗与异动流水面板，MOCK/API 双模式同步。契约升至 v1.1。 |
| 24 | 2026-12-16 | 统一版本基线并修正过时说明 | 后端 `pom.xml`、前端 `package.json`、接口契约统一为 `1.2.0` / v1.2；第 2、16、18、19 条中“前端暂未加按钮 / 只做提示不强制 / 暂未改前端 / 未做教师账号管理”等表述已被后续提交取代，以当前代码与契约为准；登录响应透传 `mustChangePassword`，新学生首次登录会进入强制改密流程。 |
| 25 | 2026-12-16 | P0 修复批次 | 修复强制改密标记透传；统一版本基线；班级/学生新增 `owner_no` 并按教师归属过滤与校验；课程新增学分，学生成绩接口返回学分、绩点、班均、排名，前端展示真实口径；新生初始口令改为随机生成；登录失败次数与锁定时间持久化；新增管理员解锁/重置口令接口与账号审计。 |
| 26 | 2026-12-16 10:22 | 补齐学籍验证与 CSV 备注保留并同步交付包 | 补录上一轮本地修改。76 项 Java、2 项前端、62 项 H2 冒烟通过，MySQL 8.0.44 样本库核验学籍与并发。 |
| 27 | 2026-12-16 10:23 | 明确转班成绩所属班级并隔离批次通知 | 沿用原批次成员规则。转入同课已公布班级时仅显示原班 88 分，不产生空成绩。接口集成 55 项通过。 |
| 28 | 2026-12-16 10:24 | 按字段合并并发成绩和教师备注 | 加载成绩保留备注，分数与备注各自做三方比较。冲突可逐字段选择，清空、同值、改名与锁定均有回归测试。前端 3 项与构建通过。 |
| 29 | 2026-12-16 10:25 | 为既有 MySQL 成绩表提供可重复执行的备注迁移 | 新增 03-grade-remark.sql，在隔离 MySQL 8.0.44 重建缺列样本，执行两次并核对原成绩、备注与重启结果。未操作业务库。 |
| 30 | 2026-12-16 10:27 | 阻止 CSV 跨学期、课程和批次误导入 | 导出增加批次标识，预览与提交均拒绝缺失和不匹配的文件。旧表需换用新模板。56 项接口集成通过，拒绝时版本和分数不变。 |
| 31 | 2026-12-16 10:30 | 区分学籍管理员与任课教师的数据权限 | admin 管理班级与学籍，教师按已有授课批次读取班级。聚合数据、全局审计和添加成员同步限制。57 项接口集成与前端构建通过，未自动授权已有账号。 |
| 32 | 2026-12-16 10:32 | 补齐全部 API 成功路径并启用路由覆盖检查 | 新增健康探测、概览、学期、班级生命周期、未分班与移除成员用例。mvn verify -DverifyApiCoverage=true 实测 83 项通过，target/api-coverage.txt 记录 39/39 条 API 的 2xx 与实际错误码。 |
| 33 | 2026-12-16 10:35 | 加入真实浏览器端到端回归并修复刷新丢备注 | Playwright 在随包 JRE 和隔离 H2 上验证双窗口冲突、刷新备注、跨学期 CSV 拦截、导入回查、学生草稿隔离与 390px 查分。补齐教师聚合接口的备注返回，CI 执行浏览器回归。 |
| 34 | 2026-12-16 10:39 | 合并主线 1.2 并验证学籍权限、统计与旧库升级 | 保留主线账号维护、随机初始口令和学分统计。按班级负责人或授课批次授权，不预置管理员。未公布成绩不返回班均。新增 04 迁移，隔离 MySQL 升级及重启回查通过。84 项 Java、41 条接口、63 项冒烟和 Playwright 回归通过。 |
| 35 | 2026-12-16 10:40 | 启用修复分支 CI 并记录隔离部署验收 | 推送修复分支触发构建、路由覆盖检查、浏览器回归与打包冒烟，上传 JAR 和接口报告。本机 mysql,prod 独立样本部署通过，远端结论按提交对应的 Actions 运行记录核对。 |
| 36 | 2026-12-16 10:42 | 修正跨学期 GPA 串用与真实班均缺失时的显示 | 浏览器复现当前学期 GPA 应为 1.25 却显示 3.20。按学期保存摘要，缺失班均时隐藏对比，零分与持平正常处理。Playwright 逐学期核对 GPA，84 项 Java 通过。前一轮远端 CI 49703550623 全部通过。 |
| 37 | 2026-12-16 11:05 | 同步主线成绩单导出并补齐接口覆盖 | 合入 7cb08b9，验证仅本人可导出，历史成绩与绩点正确，草稿不含分数和绩点，未登录返回 401，教师与管理员返回 403。86 项 Java 通过，42/42 条 API 具备成功路径。 |
| 38 | 2026-12-16 11:05 | 修复随包 Java 8 下载成绩单时的 HTTP 500 | 替换 Java 8 缺失的文件名编码方法，CI 使用 Java 8 API 编译检查。Playwright 从 390px 学生页面实际下载并核对 CSV 通过，已同步静态资源与 app.jar。 |
| 39 | 2026-12-16 | 用户故事文档对齐当前进度 | 新增 `docs/user-stories.md`：按游客、学生、教师、学籍管理员重写 14 条用户故事，覆盖登录改密、班级/课程管理、成绩录入与备注、CSV 导入导出、确认公布、学生查分、成绩单导出、管理员维护等已实现能力；区分教师只读班级名单与学籍管理员维护职责；明确通知面板为部分实现、学生成绩复核申请为待实现。 |
| 40 | 2026-12-16 | 补齐工程文档并修正旧描述 | 新增工程文档集：`docs/README.md`（索引）、`architecture.md`、`database.md`、`deployment.md`、`security.md`、`testing.md`、`user-guide.md`、`decisions.md`、`requirements-spec.md`、`project-plan.md`、`risk-register.md`、`delivery-checklist.md`、`demo-script.md`，以及根目录 `LICENSE`、`CHANGELOG.md`、`CONTRIBUTING.md`；README 增加文档导航；更正 `docs/api-contract.md` 中初始口令、强制改密拦截与登录限流的过时表述（接口结构未变，版本仍为 v1.2）。 |
| 41 | 2026-12-16 | M1–M3-4 设计系统与教师工作区 | 统一品牌、导航及组件，重构教师首页、班级与学生、我的课程和课程工作台，更新设计稿与交接包。 |
| 42 | 2026-12-16 | M4–M5 学生端、登录与全局验收 | 重构学生成绩和登录页面，修复窄屏布局、键盘焦点与对比度问题，同步静态资源和启动包。详见[验收报告](docs/M5-acceptance.md)。 |
| 43 | 2026-12-17 | 压测证据、覆盖率报告与多实例限流 | 新增 `tools/load-test.py` 与 `docs/load-test-report.md`：隔离 H2 上 2000 行 CSV 导入 0.23 s（8708 行/s）、200 并发同版本保存 1×200 / 199×409 / 0 其他（0.74 s）。`pom.xml` 接入 JaCoCo 0.8.12，CI 上传 `jacoco-report` artifact，行/分支/方法覆盖 92.8% / 73.8% / 96.1%。登录失败锁定改为以 `t_user` 表为唯一事实源、原子递增共享状态（不存在账号仍用进程内计数防探测）。86 项 Java 测试通过。 |
| 44 | 2026-12-21 | 教师工作台与通知 | 后端汇总待办与成绩分布，保存已读状态，核对冲突记录，兼容 H2 旧库。 |
| 45 | 2026-12-21 | 申请审批 | 增加送审、复核、休复学审批及版本校验。 |
| 46 | 2026-12-21 | 选课与考试 | 并发争抢最后一个名额时仅一人成功。补考与重修独立记分。 |
| 47 | 2026-12-21 | 分析与帮扶 | 新增学期趋势、异常提示与帮扶反馈，更新交付包。详见 [PR #8](https://github.com/JacqueesYann/The-First-Group/pull/8)。 |
| 48 | 2026-12-21 | 多实例一致性、运行观测与成绩复核闭环 | 新增 `t_login_attempt` 共享表并迁移未知账号限流，彻底消除多实例差异；`tools/multi-instance-check.py` 两实例验证通过。新增 H2/MySQL 压测对比、JVM 内存/请求耗时/慢 SQL 观测接口 `GET /api/metrics`。实现学生成绩复核申请闭环（提交/核准/驳回/重新确认完成）与审计，接口契约升至 v1.3，应用版本统一为 1.3.0。 |
| 49 | 2026-12-23 | 同类产品描述汇总 | 将分散在验收、复核、决策文档的同类产品描述汇总到 `docs/product-research.md` 第 6 节：逐项描述 Moodle 成绩簿、教学平台、教务系统、Excel/共享表格、邮件/聊天工具的类型定位、成绩能力、局限与差异化，新增 8 维能力对照矩阵与定位边界总结，其余文档改为交叉引用。 |
| 50 | 2026-12-23 | 五个算法方向落地 | 新增 `com.xuejitai.algo` 算法包与 `/api/algo/*` 五个无持久化副作用的算法能力接口（2 个 GET、3 个 POST）：单元格级向量时钟 CRDT 合并、统计排名升级（并列排名/分位数/标准差/Z-score/Welford 增量）、CSV 智能清洗（编辑距离/模糊列映射/IQR 离群）、学业风险与审计窗口异常、约束求解（稳定匹配/区间图着色/回溯 CSP）。版本统一为 1.4.0；115 项测试通过、64 条路由覆盖、行覆盖 93.0%。详见 [算法说明](docs/algorithms.md)。 |
| 51 | 2026-12-23 | 通知与合并决策后移 | 新增 `ThreeWayMerge` 与 `POST /api/desk/merge`，合并决策由服务端以向量时钟三方比较产出（含 CRDT 建议），前端仅交互预览，最终保存仍经服务端版本校验；`notifications.js` 统一委托 `/api/desk` + `t_seen`，移除 localStorage 已读状态，消除跨设备口径分裂。版本统一为 1.5.0；118 项测试通过、64 条路由覆盖、行覆盖 93.2%（当时快照；最新复测见 [全接口测试报告](docs/api-test-report.md)）。 |

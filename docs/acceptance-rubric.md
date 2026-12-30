# 五维验收记录

## 2026-12-30 导入冲突与公布回查

本次为项目内部复核。正式复评由任课教师发起，尚未收到新的分项成绩。下表列出可直接检查的证据和适用范围。

| 维度 | 验证方法 | 可核对的结果与边界 |
|---|---|---|
| 实用性 25% | [双窗口导入](grade-review.md)中先让另一窗口保存 | e10308c 中被拒绝的 62 分回到 59 分。本轮保留两项待保存变化，教师只需裁定一项，无需重选文件。未测量真实教师工时。 |
| 创新性 15% | [同类产品对照](../product-research.md)与[帮扶验收](support-verification.md) | 可演示跨及格线预览、按字段合并、原分与复测结果并列。示例分差不能用来推断实际教学效果。 |
| 完整度 25% | [浏览器回归](../frontend-src/e2e.mjs)覆盖错误文件、写入冲突、手动保存、缺分阻断、取消、公布和回查 | 发布前学生页面及导出均隐藏草稿。发布后页面与成绩单一致，教师刷新后只读。使用 Chrome 和隔离 H2。 |
| 难度 15% | [合并入口](../frontend-src/src/pages/WorkspacePage.vue)与[并发脚本](../tools/mysql-races.mjs) | 预览前和写入时的 409 分开处理，后者只合并已核对的差异。独立 MySQL 8.4.9 三轮 987 次业务竞争，18 次成功、969 次预期冲突，重启后 18 项 SQL 校验通过。并发统计覆盖六类业务，不代表 987 次 CSV 导入。 |
| 团队合作与项目管理 20% | [基线 GitHub Actions](https://github.com/JacqueesYann/The-First-Group/actions/runs/52663202580/job/162976405413)及仓库提交记录 | 基线 e10308c 构建通过。本轮结果来自本机，成员参与和分工由实际记录核验。 |

本轮交付包 SHA-256 为 `53d764c2134f2d2c12e869d3ee5af406cdb367571708ae45863bd3edc07c69fb`。旧报告中的哈希与测试数量对应当时版本。

| 本轮复跑 | 结果 |
|---|---|
| `node tools/release.mjs` 和 `node tools/release.mjs --check` | Java 124/124，前端 7/7，接口 64/64 有 2xx 成功路径，生产构建及 10 个静态文件校验通过 |
| `node frontend-src/e2e.mjs app.jar` | Chrome 9 组通过。开启截图的第二次执行也通过 |
| `tools/api-smoke-test.py` | 独立 H2 实例 63/63 通过。脚本会写数据，只能在隔离样本库复跑 |
| `node tools/mysql-check.mjs --concurrency` | 临时 MySQL 实例通过旧库升级、并发、事务回滚、重启回查 |

## 2026-12-30 帮扶与复测

[场景、截图及自动化验证](support-verification.md)覆盖 FR-32 / US-18。与 395edf2 的同一案例相比，教师与学生合计跨栏目切换从 4 次降到 0 次。Java 124/124、前端 7/7、浏览器 6 组、冒烟 63/63、MySQL 重启后 18 项业务断言通过。[具名产品对照](../product-research.md)记录了对照范围。

## 2026-12-26 全接口实测复核

基于根目录 `app.jar` 在隔离实例（端口 18091、全新 H2 文件库）逐条实测，64/64 条 API 路由返回 2xx 且 `code=OK`，共 90 次成功 HTTP 调用、0 失败；JaCoCo 行/分支/方法 93.1% / 72.9% / 95.9%。明细与复跑方式见 [api-test-report.md](api-test-report.md)。

## 2026-12-23 v1.5 通知与合并决策后移验收

| 检查 | 结果 |
|---|---|
| `mvn verify -DverifyApiCoverage=true` | 118 项测试通过；64 条 API 路由均有 2xx 成功路径 |
| JaCoCo 覆盖率 | 行 2999/3217（93.2%）、分支 1310/1796（72.9%）、方法 631/657（96.0%） |
| 通知后移 | `notifications.js` 统一委托 `/api/desk` + `t_seen`，移除 localStorage 已读；集成测试验证标记已读后读回为 `read=true` |
| 合并决策后移 | `ThreeWayMerge` + `POST /api/desk/merge` 产出服务端权威 retained/decisions 与 `crdtWinner`；前端仅交互预览，最终保存仍经版本校验 |

## 2026-12-23 v1.4 算法能力验收

| 检查 | 结果 |
|---|---|
| `mvn verify -DverifyApiCoverage=true` | 115 项测试通过；64 条 API 路由均有 2xx 成功路径，明细在 `target/api-coverage.txt` |
| JaCoCo 覆盖率 | 行 2915/3136（93.0%）、分支 1274/1748（72.9%）、方法 624/650（96.0%） |
| 五个算法方向 | 单元格 CRDT 收敛性（全排列验证）、统计排名升级、CSV 智能清洗、学业风险与审计异常、约束求解，单元与集成测试均通过，见 [algorithms.md](algorithms.md) |

## 2026-12-23 业务中心补验（覆盖 1.3–1.5）

业务中心随 1.3.0 交付时未单列验收条目；以下依据 v1.5 代码、自动化测试与 H2 迁移脚本补验，并标注未验证边界。

| 检查 | 结果 |
|---|---|
| 申请审批（`/api/requests`） | `ApiIntegrationTest` 覆盖：学生休学申请提交、重复提交 409 `PENDING`、本人审批 403、管理员通过后 `t_student.status` 变为 `suspended`、重复处理 409 `CLOSED`；教师发布审核提交与管理员审批后由教师确认发布；`review` 申请经任课教师通过后批次退回 `draft` |
| 选课与考试（`/api/registration`） | `ApiIntegrationTest.selectionAndMakeup`：名额设置、选课、重复选 409、退课、再选、0 分不可退 400、补考报名、教师录入结果且原成绩仍为 0；`ConcurrencyTest.lastSeatGoesToOnlyOneStudent`：并发争抢最后名额仅一人成功 |
| 分析与帮扶（`/api/insights`） | `ApiIntegrationTest.supportNeedsFeedbackAndIsScopedToStudent`：制定方案、未反馈结案 409、他人成绩 404、学生反馈后教师结案并可读回结果 |
| 浏览器端 | `frontend-src/e2e.mjs` 验证教师（1366px）与学生（390px）打开业务中心弹窗、进入「选课与考试」「分析与帮扶」页签接口返回 200，弹窗无横向溢出；审批与帮扶的完整点击流程未纳入自动化 |
| 路由覆盖 | v1.5 基线 64 条 API 路由均具备 2xx 成功路径（含业务中心、复核、算法、指标与 desk 合并）；90 次真实 HTTP 调用逐条实测见 [api-test-report.md](api-test-report.md) |
| 数据库 | H2 启动执行 `schema-h2.sql` 自动创建 `t_seen`、`t_request`、`t_offering`、`t_exam`、`t_elective`、`t_support` 6 表；MySQL 增量脚本 `db/mysql/07-academic-workflows.sql` 尚未在 MySQL 实测，已登记于 [risk-register.md](risk-register.md) R-12 |

## 2026-12-21 v1.3 增强验收

补充说明：本版本同时交付业务中心四阶段功能，其验收记录见上方「2026-12-23 业务中心补验」。

| 检查 | 结果 |
|---|---|
| `mvn verify -DverifyApiCoverage=true` | 98 项测试通过；59 条 API 路由均有 2xx 成功路径，明细在 `target/api-coverage.txt` |
| JaCoCo 覆盖率 | 行 2450/2652（92.4%）、分支 979/1342（73.0%）、方法 568/589（96.4%） |
| 多实例一致性 | 两进程共享 H2 文件库：同账号 A 失败 3 次 + B 失败 2 次后两实例均 429；未知账号同样；清零后两实例均可登录，见 [multi-instance-report.md](multi-instance-report.md) |
| H2 / MySQL 压测 | 2000 行 CSV 导入 0.29 s / 1.22 s；200 并发同版本保存均为 1×200、199×409、0 其他，见 [load-test-comparison.md](load-test-comparison.md) |
| 运行观测 | `GET /api/metrics` 返回请求耗时分布、JVM 内存与慢 SQL 摘要；实测快照见 [performance-observability.md](performance-observability.md) |
| 成绩复核闭环 | 集成测试覆盖提交→核准（批次退回草稿并更正）→重新确认→自动完成→再次申请驳回→越权 403，全过程审计 |

## 2026-12-17 并发负载与覆盖率补测

| 检查 | 结果 |
|---|---|
| `mvn verify -DverifyApiCoverage=true` | 86 项测试通过，路由覆盖检查随 verify 执行，明细在 `target/api-coverage.txt`。 |
| JaCoCo 覆盖率 | 行 1965/2117（92.8%）、分支 781/1058（73.8%）、方法 465/484（96.1%）；报告在 `target/site/jacoco`，CI 上传为 `jacoco-report` artifact。 |
| `python tools/load-test.py`（隔离 H2，2000 名学生） | 建号 8.22 s；2000 行 CSV 导入 0.23 s（8708 行/s，`imported=2000`、`changed=2000`）；200 并发同版本保存：1 个 200、199 个 409、0 个其他状态，总耗时 0.74 s。 |
| 边界 | 单机 H2 隔离库，未做 MySQL 与多实例压测；200 并发使用同一版本号，验证的是乐观锁冲突路径而非吞吐上限。 |

明细与复跑命令见 [并发与负载压测记录](load-test-report.md) 与 [测试说明](testing.md)。

## 2026-12-16 v1.2 合并后发布核验

使用 JDK 17、随包 JRE 和 Node.js，先构建并同步 Vue 静态资源。后续结果以本节为准。

| 检查 | 结果 |
|---|---|
| `mvn verify -DverifyApiCoverage=true` | 84 项通过，41/41 条 Spring API 具备实际成功响应，明细在 target/api-coverage.txt。未穷举参数和异常组合。 |
| `node --test frontend-src/review.test.js` | 3 项通过，含分数和备注冲突 |
| `node frontend-src/e2e.mjs app.jar` | 两个浏览器会话、CSV 和手机查分通过 |
| 隔离 H2 上执行 tools/api-smoke-test.py | 63 项通过，含教师学籍写入拒绝 |
| MySQL 8.0.44 上执行 tools/mysql-check.mjs | 隔离旧表重复执行 03 和 04，mysql,prod 启动。普通教师访问异动拒绝，变更角色后旧会话失效。并发仅一次成功，重启后成绩 69、版本 11。 |
| 发布边界 | GitHub Actions 在修复分支推送后另行运行，远端结果以对应 SHA 的运行记录为准。仅验证独立样本部署，未接入真实业务库或外部站点。 |

## 2026-12-16 学籍与成绩回归（历史基线）

基线为 `a11c4d3`，包含本地修复。以下为本机执行结果。测试数与已测接口数分别统计，不能用测试数推算接口覆盖率。

| 核查对象 | 可复跑的证据 | 本次结果 |
|---|---|---|
| PATCH /api/students/{no}/enrollment | ApiIntegrationTest.enrollmentUpdateRecordsEachChangedField、enrollmentRejectsInvalidChangesWithoutHistory | 修改专业与状态产生两条流水，非法状态及空白原因返回 400，拒绝操作不新增流水 |
| GET /api/status-changes | enrollmentUpdateRecordsEachChangedField、studentsCannotEditEnrollmentOrReadStatusChanges | 按学号取最近两条，核对顺序、原因和专业。学生查询及修改均为 403 |
| 成绩备注 | csvPreservesRemarkUntilExplicitlyCleared | 修复前导入后备注为空。修复后分数从 80 改到 86 时保留备注，显式提交空字符串可清空 |
| 打包 | `node --test frontend-src/review.test.js`、`npm.cmd --prefix frontend-src run build`、同步静态资源后 `mvn -o verify`（需已缓存依赖） | 前端 2 项通过，构建成功，Java 76 项通过，0 跳过 |
| 随包 JRE 与 H2 内存样本库 | 启动新包后执行 `python tools/api-smoke-test.py <隔离实例地址>` | 62 项通过，首页引用本次构建的 JS。已同步根目录 app.jar |
| MySQL 8.0.44 独立样本库 | 设置 MYSQL_BIN 后执行 `node tools/mysql-check.mjs` | 学生读写拒绝、原因必填、教师修改专业和异动回查通过，SQL 核对专业。并发返回 200 和 409，仅新增一条成绩审计。重启数据库和应用后 SQL 与学生端均读到 65 分，版本 11 |

MySQL 复测使用新库。已有 MySQL 库升级前需检查 `t_grade.remark`，缺列时备份并在测试副本验证 `ALTER TABLE t_grade ADD COLUMN remark VARCHAR(200) NULL`。本轮未执行旧库迁移。学生真实数据、教师试用耗时和远端 CI 结果均未纳入本机验证。

## CSV 与窄屏查分验收

适用范围为学绩台本机试用版。本轮补齐教师成绩 CSV 入口和学生窄屏查分。评分以可复测证据为准。

| 维度 | 权重 | 本轮交付与验收 | 仍需证据 |
|---|---:|---|---|
| 实用性 | 25% | 教师从课程工作台导出当前学期班级的成绩，编辑后直接导回，免逐条抄录。学生可用窄屏切换学期并查分。 | 由试点教师记录同一份名单的处理时间、返工次数和意见。 |
| 创新性 | 15% | 对照 Moodle 成绩簿的文件导入、预览与字段映射。学绩台针对固定学号、姓名、成绩三列，在所选学期和班级导入，沿用批次版本检查，并把导入草稿与最终公布分开。 | 用实际教师任务确认固定字段模板和批次工作流的价值。 |
| 完整度 | 25% | 正常入口覆盖下载、上传、拒绝非法分数、导入草稿、刷新核对，以及学生端的跨学期查看。沿用真实 API 和持久化数据库。 | 将浏览器回归纳入远端 CI，记录实际试点结果。 |
| 难度 | 15% | CSV 沿用服务端事务校验、批次隔离和乐观版本检查。空分跳过，非法导入整批拒绝。 | 用同时操作同一批次的教师样本复测冲突提示。 |
| 团队合作与项目管理 | 20% | 任务范围、验收条件与未完成事项已记录。发布前测试可复跑，交付保留 Git 提交。 | 成员负责人及参与度由实际分工与评审记录填报，远端集成以上线仓库的 CI 结果为准。 |

## 复测路径

1. 教师进入课程工作台并选定学期与班级。导出 CSV，确认文件名包含目标学期。
2. 导入含非法分数的 CSV，确认提示错误，刷新后成绩维持原值。
3. 纠正文件并导入，刷新后检查分数。确认公布前学生仍只看到待公布状态。
4. 学生打开成绩页并切换历史学期。在 390 像素视口确认页面不横向滚动，课程表可在自身区域滚动。
5. 执行 Maven 回归、前端构建与现有生产 API 冒烟流程，记录实际结果。

同类参照（具名产品描述与能力对照矩阵见 [产品调研 §6](product-research.md#6-同类产品与替代方案汇总)）：[Moodle 成绩导入](https://docs.moodle.org/503/en/Grade_import)、[Moodle 成绩导出](https://docs.moodle.org/503/en/Grade_export)。

## 2026-12-29 业务中心契约与回归

本机 main 基线 7ca1e89 加本轮工作区改动，非发行包验收。修改前 Maven 118/118，修改后 122/122，无跳过。两次成功路径均为 64/64。JaCoCo 指令 93.22% → 93.47%，分支 72.88% → 73.83%，行 93.06% → 93.31%，复杂度 68.87% → 69.90%，方法 95.89% 和类 98.80% 不变。

另起独立 H2 内存库执行 tools/api-smoke-test.py，63 项通过，0 项失败。前端 3/3，Vite 构建通过，仍有大块警告。Chrome + H2 通过业务中心、并发冲突、导入导出、成绩单及窄屏学期切换五组脚本。MySQL 8.4.9 隔离实例通过旧库升级、学籍回读、成绩并发、重启后已读与公布成绩回查。两套环境使用同一份新构建副本。未对真实业务库、MySQL 8.0.44、所有角色组合或全部异常分支作出结论。

## 2026-12-29 统一交付包与真实 MySQL 补验

根目录 app.jar 已重建，统一交付脚本核验 10 个 HTTP 静态文件。最终包 Java 122/122、API 成功路径 64/64、前端单测 3/3、API 冒烟 63/63、浏览器 5 组均通过。MySQL 8.4.9 实测 18 组单胜者竞争、6 组受控事务交错、2 项回滚场景、重启后 15 项新增 SQL 断言均通过。[并发报告](mysql-concurrency.md)包含复现步骤和统计口径。上述结果来自本机，未计入远端 CI。

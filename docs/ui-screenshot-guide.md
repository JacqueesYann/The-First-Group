# 学绩台 UI 截图规范

| 项目 | 内容 |
|---|---|
| 文档版本 | v1.1 |
| 更新时间 | 2026-12-23 |
| 适用版本 | 1.5.0 |
| 相关文档 | [user-guide.md](user-guide.md)、[demo-script.md](demo-script.md)、[grade-review-flow.md](grade-review-flow.md)、[design-system-m1.md](design-system-m1.md) |

本文约定 UI 界面截图的整理、采集、命名、存放与嵌入方式，保证截图清晰、与文字说明紧密关联，并与项目文档风格统一。

## 1. 文档类型与用途

| 项目 | 约定 |
|---|---|
| 主载体 | [user-guide.md](user-guide.md)（用户手册，面向教师、学籍管理员、学生），用途是「操作教学与界面识别」，不是需求或架构证明 |
| 辅助载体 | [demo-script.md](demo-script.md)（演示脚本）、[grade-review-flow.md](grade-review-flow.md)（成绩复核状态流转）；**复用主载体同一批图片**，不另存副本 |
| 不嵌入 | `api-contract.md`、`requirements-spec.md`、`architecture.md`、`algorithms.md`、`database.md`、`security.md` 等契约/设计类文档保持纯文字与表格；历史验收记录 `M5-acceptance.md`、`DEV.md` 保持原样 |
| 版本对齐 | 文档「适用版本」须与 `pom.xml` 一致；界面改版后先重截再更新元数据，避免图文版本漂移 |

## 2. 截图覆盖的界面范围与数量

按 `App.vue` 实际路由与用户手册章节一一对应，**主文档 12–14 张，全项目不超过 15 张**，同一视图的近似状态不重复：

| 序号 | 界面 / 状态 | 页面路由 | 对应章节 | 角色 |
|---|---|---|---|---|
| 01 | 登录页默认态 | `login` | user-guide §1 | 游客 |
| 02 | 首次登录强制改密 | `login` | §1.1 | 学生/教师 |
| 03 | 教师首页（KPI、待办、最近操作） | `teacher-home` | §2.1 | 教师 |
| 04 | 我的课程与批次 | `courses` | §2.2 | 教师 |
| 05 | 课程工作台成绩录入（草稿、含 0 分/留空/备注） | `workspace` | §2.3 | 教师 |
| 06 | CSV 导入预览与核对 | `workspace` | §2.4 | 教师 |
| 07 | 并发冲突「对比并合并」 | `workspace` | §2.5 | 教师 |
| 08 | 确认公布 / 退回草稿（已确认态） | `workspace` | §2.6 | 教师 |
| 09 | 成绩统计与分数段 | `workspace` | §2.9 | 教师 |
| 10 | 班级与学生、学籍异动记录 | `classes` | §3.1–3.2 | 学籍管理员 |
| 11 | 「我的成绩」桌面端（含摘要与公布状态） | `my-grades` | §5.1 | 学生 |
| 12 | 「我的成绩」390px 窄屏 | `my-grades` | §5.1 | 学生 |
| 13 | 学生成绩复核申请与状态 | `my-grades` | §5.3 / `grade-review-flow.md` | 学生 |
| 14 | 顶栏通知面板（派生提醒与已读） | `teacher-home` | §5.4 / US-12 | 教师 |

可选补充（不强制）：越权统一拒绝页 `denied`、账号锁定 429 提示、管理员解锁/重置口令。业务中心为顶栏弹窗（user-guide §4），当前以文字操作说明为主，不纳入 14 张主截图；如需补充，按第 3 节命名规范以两位序号续编（如 15）并同步更新 `user-guide.md`。原型状态目录 `directory` 仅存在于 MOCK 模式，**不纳入正式截图**。

## 3. 命名规范与存放路径

- **路径**：统一存于 `docs/images/ui/`，文档中一律用相对路径 `images/ui/<文件名>` 引用；同一张图被多文档引用时只保留一份文件。
- **命名**：`<两位序号>-<页面>-<状态>.png`，全小写 kebab-case，序号与文档出现顺序一致。页面名取 `App.vue` 路由名（`login`、`teacher-home`、`classes`、`courses`、`workspace`、`my-grades`、`denied`），状态用简短英文：
  - `01-login-default.png`
  - `05-workspace-grade-draft.png`
  - `06-workspace-csv-preview.png`
  - `07-workspace-conflict-merge.png`
  - `12-my-grades-mobile-390.png`（窄屏以 `-mobile-390` 结尾）
- **格式与来源**：PNG 无损；桌面视口 `1440×900`（对齐 [design-system-m1.md](design-system-m1.md) 与 M5 验收的 1440px），窄屏 `390×844`；单张不超过 800 KB。必须来自 **API 模式 + 隔离种子实例** 的真实运行界面，不得用 MOCK 原型状态或 `Xuejitai-Design.pen` 画板代替。
- **脱敏**：仅使用演示种子账号（`T0012`、`20230101`），不得出现真实姓名/学号、口令明文、token 或内网地址；浏览器缩放 100%，无地址栏/插件遮挡。

## 4. 文档中图片的排版方式

- **语法与尺寸**：`<p align="center"><img src="images/ui/xx.png" alt="简短说明"><br>图 N <简短标题>（<角色> · <界面/状态>）</p>`，不设固定宽高，由渲染器自适应（上限 100%）；`<p align="center">` 是全项目唯一 HTML 例外，用于保证图片与图注一同居中，且兼容 GitHub 渲染。源图尺寸本身即为显示规格。
- **对齐**：图片与图注均居中。
- **图注**：置于图片正下方，格式 `图 N <简短标题>（<角色> · <界面/状态>）`，例如 `图 5 课程工作台成绩录入（教师 · 草稿态）`；编号在各文档内分别从 1 连续递增。
- **图文关联**：每张图前先有文字说明「做什么、应看到什么」，图紧随该段之后，图注中的按钮名/状态名与正文一致；禁止把多张图集中堆在章节末尾。
- **清晰度**：1440px 下正文 14px、标题 28px 必须可辨，关键按钮、Toast 反馈、表格滚动区域不被截断；模糊或过密的长表改用局部截取并配文字说明。

## 5. 采集与复跑

采集脚本为 `tools/capture-ui-screenshots.mjs`：启动隔离内存 H2 的 API 模式实例（与 `e2e.mjs` 一致，不接触真实业务数据），用 Playwright 按角色登录并逐页截图。本机有 Chrome 时可设置 `XJT_BROWSER=chrome` 跳过 Chromium 安装。

```powershell
$env:XJT_BROWSER = 'chrome'
node tools/capture-ui-screenshots.mjs app.jar
```

## 6. 一致性验收清单

1. `docs/images/ui/` 下每张图都被文档引用，无孤立文件；文档中无失效图片链接。
2. 截图来源版本 = 文档「适用版本」= `pom.xml` 版本（`1.5.0`）；界面文案、配色、字号与 [design-system-m1.md](design-system-m1.md) 一致。
3. 页面改版后同步重截并更新图注与文档元数据；在 [README.md](README.md) 维护约定中登记本规范。

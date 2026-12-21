# 学生成绩复核申请说明

| 项目 | 内容 |
|---|---|
| 文档版本 | v1.0 |
| 更新时间 | 2026-12-21 |
| 关联需求 | `docs/requirements-spec.md` FR-23 / `docs/user-stories.md` US-13 |
| 接口事实源 | `docs/api-contract.md` v1.3 |

## 1. 业务闭环

```
学生提交（pending）
   ↓
任课教师核准（approved，批次自动退回草稿并更正成绩）
   ├─ 核准 → 教师重新确认批次 → 申请自动 completed，学生看到更正成绩
   └─ 驳回（rejected）→ 维持原成绩，学生可重新申请
```

- 只有**已公布且已录入**的成绩可以申请复核；草稿或未录入成绩不可申请。
- 同一批次存在 `pending` 或 `approved` 申请时不能重复提交；`rejected` 后可再次提交。
- 核准不会直接公布：批次自动退回草稿，教师必须重新确认，学生端才显示更正后的分数。
- 重新确认时，系统自动把该批次所有 `approved` 申请置为 `completed`，保证申请状态与公布状态一致。

## 2. 接口

| 角色 | 接口 | 说明 |
|---|---|---|
| 学生 | `POST /api/student/reviews` | `{ batchId, reason }`，理由 5–300 字 |
| 学生 | `GET /api/student/reviews` | 本人申请列表 |
| 教师 | `GET /api/teacher/reviews?status=pending` | 本人任课课程的待处理申请 |
| 教师 | `POST /api/teacher/reviews/{id}/approve` | `{ newScore, reply }`，核准并更正成绩 |
| 教师 | `POST /api/teacher/reviews/{id}/reject` | `{ reply }`，驳回并维持原成绩 |

错误码：`REVIEW_EXISTS`（409，重复申请）、`REVIEW_NOT_ALLOWED`（400，成绩未公布）、`REVIEW_ALREADY_HANDLED`（400，重复处理）、`NEW_SCORE_INVALID`（400，核准成绩非法）。

## 3. 数据

表 `t_grade_review` 记录申请学号、姓名快照、课程、批次、学期、原成绩、理由、状态、核准成绩、教师回复、处理人与时间。
状态为 `pending` / `approved` / `rejected` / `completed`。迁移脚本：

- H2：`schema-h2.sql` 启动时自动建表；
- MySQL 新库：`db/mysql/01-schema.sql`；
- MySQL 旧库：`db/mysql/06-upgrade-grade-review.sql`（可重复执行，先备份）。

## 4. 审计

以下事件均写入只增不改的 `t_change`，`kind = review`，`course_owner` 为任课教师：

- 学生提交申请（记录原成绩与理由）；
- 教师核准或驳回（记录处理意见与核准成绩）；
- 批次重新确认后复核完成（记录更正成绩已公布）。

教师只能在本人课程的操作记录中看到这些条目；学生不能直接读取审计日志，只能在自己的申请列表中看到状态与回复。

## 5. 前端

- 学生「我的成绩」：已公布课程详情中提供「申请复核」按钮；页面下方列出本人申请及状态、教师回复。
- 教师「课程工作台」：变更记录下方新增「成绩复核申请」面板，可填写核准成绩与处理意见，执行核准或驳回；核准后自动刷新批次数据，提示教师重新确认公布。

## 6. 边界

- 复核申请不自动改变已公布成绩，必须经教师核准、更正并重新确认。
- 只允许教师处理本人任课课程的申请；管理员不能修改其他教师课程的复核申请。
- 每门课程同一批次只允许一个未结束的申请；历史申请保留，可追溯。
- 未实现附件上传、多人会签或跨学期批量复核。

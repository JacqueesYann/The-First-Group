# 学绩台全接口测试报告

| 项目 | 内容 |
|---|---|
| 文档版本 | v1.0 |
| 测试日期 | 2026-12-26 |
| 适用版本 | 1.5.0（契约 v1.6） |
| 测试结论 | **全部通过**：64/64 条 API 路由返回 2xx 且 `code=OK`，共 90 次成功 HTTP 调用 |
| 相关文档 | [api-contract.md](api-contract.md)、[testing.md](testing.md)、[acceptance-rubric.md](acceptance-rubric.md) |

## 1. 测试环境与方法

- 独立隔离实例：基于根目录 `app.jar`，在端口 `18091` 启动，使用全新 H2 文件库 `target/api-live-check/`，**不改动正在 8090 运行的演示库**。
- 账号准备：教师 `T0012`、学生 `20230101` / `20230102` / `20230103`，并在隔离库中通过 H2 Shell 插入管理员 `A0001`；新学生 `20230198` 由新增学生接口创建并走首登强制改密。
- 测试方式：按角色获取 token，通过真实 HTTP 请求逐条调用所有 Spring 路由；每个用例断言 HTTP 2xx 与响应壳 `code=OK`（CSV 导出/成绩单下载断言 200 与文本内容）。
- 自动化回归：`mvn --batch-mode verify -DverifyApiCoverage=true` 通过（118 项 Java 测试，0 失败/0 错误/0 跳过），`target/api-coverage.txt` 显示 `2xx: 64/64`；JaCoCo 行/分支/方法覆盖 93.1% / 72.9% / 95.9%。

## 2. 结果总览

| 指标 | 结果 |
|---|---:|
| Spring API 路由模板总数 | 64 |
| 实测返回 2xx 且 `code=OK` 的路由 | 64 |
| 成功 HTTP 调用总次数 | 90 |
| 失败调用 | 0 |
| Java 自动化测试 | 118 项通过 |

## 3. 全接口实测明细

按 `METHOD /api/...` 字母序排列；「实测请求」为已成功执行的真实路径示例，完整状态码集合见 `target/api-coverage.txt`。

| # | 方法 | 路由模板 | 角色 | 实测请求 | HTTP | 结果 |
|---:|---|---|---|---|---:|---|
| 1 | `DELETE` | `/api/classes/{name}` | teacher（含 admin） | `/api/classes/%E6%B5%8B%E8%AF%95%E7%8F%AD%E7%BA%A7A` | 200 | 通过 |
| 2 | `DELETE` | `/api/courses/{code}` | teacher（含 admin） | `/api/courses/CS109` | 200 | 通过 |
| 3 | `DELETE` | `/api/courses/{code}/batches/{klass}` | teacher（含 admin） | `/api/courses/CS109/batches/id-2136712265718476801` | 200 | 通过 |
| 4 | `DELETE` | `/api/courses/{code}/batches/{klass}/members/{no}` | teacher（含 admin） | `/api/courses/CS101/batches/id-3001/members/20230198` | 200 | 通过 |
| 5 | `GET` | `/api/algo/risk` | teacher（含 admin） | `/api/algo/risk` | 200 | 通过 |
| 6 | `GET` | `/api/algo/stats` | teacher（含 admin） | `/api/algo/stats?code=CS101&klass=%E8%AE%A1%E7%AE%97%E6%9C%BA2101` | 200 | 通过 |
| 7 | `GET` | `/api/auth/me` | teacher（含 admin） | `/api/auth/me` | 200 | 通过 |
| 8 | `GET` | `/api/changes` | teacher（含 admin） | `/api/changes?course=CS101&limit=3` | 200 | 通过 |
| 9 | `GET` | `/api/changes/page` | teacher（含 admin） | `/api/changes/page?course=CS101&size=5` | 200 | 通过 |
| 10 | `GET` | `/api/classes` | teacher（含 admin） | `/api/classes` | 200 | 通过 |
| 11 | `GET` | `/api/classes/{name}/students` | teacher（含 admin） | `/api/classes/%E8%AE%A1%E7%AE%97%E6%9C%BA2101/students` | 200 | 通过 |
| 12 | `GET` | `/api/courses` | teacher（含 admin） | `/api/courses` | 200 | 通过 |
| 13 | `GET` | `/api/courses/{code}` | teacher（含 admin） | `/api/courses/CS101` | 200 | 通过 |
| 14 | `GET` | `/api/courses/{code}/batches/{klass}` | teacher（含 admin） | `/api/courses/CS101/batches/id-3001` | 200 | 通过 |
| 15 | `GET` | `/api/courses/{code}/batches/{klass}/grades.csv` | teacher（含 admin） | `/api/courses/CS101/batches/id-3001/grades.csv（CSV 导出）` | 200 | 通过 |
| 16 | `GET` | `/api/courses/{code}/stats` | teacher（含 admin） | `/api/courses/CS101/stats` | 200 | 通过 |
| 17 | `GET` | `/api/desk` | 已登录（按角色） | `/api/desk` | 200 | 通过 |
| 18 | `GET` | `/api/health` | teacher（含 admin） | `/api/health（无需登录）` | 200 | 通过 |
| 19 | `GET` | `/api/insights` | teacher（含 admin） | `/api/insights` | 200 | 通过 |
| 20 | `GET` | `/api/metrics` | teacher（含 admin） | `/api/metrics` | 200 | 通过 |
| 21 | `GET` | `/api/registration` | teacher（含 admin） | `/api/registration` | 200 | 通过 |
| 22 | `GET` | `/api/requests` | teacher（含 admin） | `/api/requests` | 200 | 通过 |
| 23 | `GET` | `/api/semesters` | teacher（含 admin） | `/api/semesters` | 200 | 通过 |
| 24 | `GET` | `/api/status-changes` | teacher（含 admin） | `/api/status-changes?limit=10` | 200 | 通过 |
| 25 | `GET` | `/api/student/grades` | teacher（含 admin） | `/api/student/grades?semester=2026-1` | 200 | 通过 |
| 26 | `GET` | `/api/student/reviews` | teacher（含 admin） | `/api/student/reviews` | 200 | 通过 |
| 27 | `GET` | `/api/student/transcript.csv` | teacher（含 admin） | `/api/student/transcript.csv（成绩单导出）` | 200 | 通过 |
| 28 | `GET` | `/api/students/unassigned` | teacher（含 admin） | `/api/students/unassigned` | 200 | 通过 |
| 29 | `GET` | `/api/teacher/bootstrap` | teacher（含 admin） | `/api/teacher/bootstrap` | 200 | 通过 |
| 30 | `GET` | `/api/teacher/overview` | teacher（含 admin） | `/api/teacher/overview` | 200 | 通过 |
| 31 | `GET` | `/api/teacher/reviews` | teacher（含 admin） | `/api/teacher/reviews?status=pending` | 200 | 通过 |
| 32 | `PATCH` | `/api/classes/{name}` | teacher（含 admin） | `/api/classes/%E6%B5%8B%E8%AF%95%E7%8F%AD%E7%BA%A7` | 200 | 通过 |
| 33 | `PATCH` | `/api/courses/{code}` | teacher（含 admin） | `/api/courses/CS109` | 200 | 通过 |
| 34 | `PATCH` | `/api/students/{no}` | teacher（含 admin） | `/api/students/20230199` | 200 | 通过 |
| 35 | `PATCH` | `/api/students/{no}/enrollment` | teacher（含 admin） | `/api/students/20230199/enrollment` | 200 | 通过 |
| 36 | `POST` | `/api/admin/users/{username}/reset-password` | teacher（含 admin） | `/api/admin/users/20230103/reset-password` | 200 | 通过 |
| 37 | `POST` | `/api/admin/users/{username}/unlock` | teacher（含 admin） | `/api/admin/users/20230103/unlock` | 200 | 通过 |
| 38 | `POST` | `/api/algo/cell-merge` | teacher（含 admin） | `/api/algo/cell-merge` | 200 | 通过 |
| 39 | `POST` | `/api/algo/csv-analyze` | teacher（含 admin） | `/api/algo/csv-analyze` | 200 | 通过 |
| 40 | `POST` | `/api/algo/schedule` | teacher（含 admin） | `/api/algo/schedule` | 200 | 通过 |
| 41 | `POST` | `/api/auth/login` | teacher（含 admin） | `/api/auth/login（教师登录）` | 200 | 通过 |
| 42 | `POST` | `/api/auth/logout` | teacher（含 admin） | `/api/auth/logout` | 200 | 通过 |
| 43 | `POST` | `/api/auth/password` | teacher（含 admin） | `/api/auth/password（新学生首次强制改密）` | 200 | 通过 |
| 44 | `POST` | `/api/classes` | teacher（含 admin） | `/api/classes` | 201 | 通过 |
| 45 | `POST` | `/api/classes/{name}/students` | teacher（含 admin） | `/api/classes/%E8%AE%A1%E7%AE%97%E6%9C%BA2101/students` | 201 | 通过 |
| 46 | `POST` | `/api/courses` | teacher（含 admin） | `/api/courses` | 201 | 通过 |
| 47 | `POST` | `/api/courses/{code}/batches` | teacher（含 admin） | `/api/courses/CS109/batches` | 201 | 通过 |
| 48 | `POST` | `/api/courses/{code}/batches/{klass}/confirm` | teacher（含 admin） | `/api/courses/CS102/batches/id-3005/confirm` | 200 | 通过 |
| 49 | `POST` | `/api/courses/{code}/batches/{klass}/grades/import` | teacher（含 admin） | `/api/courses/CS101/batches/id-3001/grades/import?version=8（CSV 导入）` | 200 | 通过 |
| 50 | `POST` | `/api/courses/{code}/batches/{klass}/grades/preview` | teacher（含 admin） | `/api/courses/CS101/batches/id-3001/grades/preview?version=8（CSV 预览）` | 200 | 通过 |
| 51 | `POST` | `/api/courses/{code}/batches/{klass}/members` | teacher（含 admin） | `/api/courses/CS101/batches/id-3001/members` | 200 | 通过 |
| 52 | `POST` | `/api/courses/{code}/batches/{klass}/reopen` | teacher（含 admin） | `/api/courses/CS102/batches/id-3005/reopen` | 200 | 通过 |
| 53 | `POST` | `/api/desk/compare` | teacher（含 admin） | `/api/desk/compare?code=CS101&batch=3001` | 200 | 通过 |
| 54 | `POST` | `/api/desk/merge` | teacher（含 admin） | `/api/desk/merge?code=CS101&batch=3001` | 200 | 通过 |
| 55 | `POST` | `/api/desk/read` | 已登录（按角色） | `/api/desk/read` | 200 | 通过 |
| 56 | `POST` | `/api/insights/{id}` | teacher（含 admin） | `/api/insights/6080` | 200 | 通过 |
| 57 | `POST` | `/api/registration/{id}` | teacher（含 admin） | `/api/registration/3001` | 200 | 通过 |
| 58 | `POST` | `/api/requests` | teacher（含 admin） | `/api/requests（发布审核）` | 200 | 通过 |
| 59 | `POST` | `/api/requests/{id}/decision` | teacher（含 admin） | `/api/requests/6dd5a8b2-728f-46a5-bb6b-2a379da6c726/decision（发布审核审批）` | 200 | 通过 |
| 60 | `POST` | `/api/student/reviews` | teacher（含 admin） | `/api/student/reviews` | 200 | 通过 |
| 61 | `POST` | `/api/students/{no}/transfer` | teacher（含 admin） | `/api/students/20230199/transfer` | 200 | 通过 |
| 62 | `POST` | `/api/teacher/reviews/{id}/approve` | teacher（含 admin） | `/api/teacher/reviews/2136712269245886466/approve` | 200 | 通过 |
| 63 | `POST` | `/api/teacher/reviews/{id}/reject` | teacher（含 admin） | `/api/teacher/reviews/2136712269568847874/reject` | 200 | 通过 |
| 64 | `PUT` | `/api/courses/{code}/batches/{klass}/grades` | teacher（含 admin） | `/api/courses/CS101/batches/id-3001/grades` | 200 | 通过 |

## 4. 重点场景说明

- **认证与账号生命周期**：登录、当前身份、强制改密（新学生 `20230198` 首次登录后改密）、修改口令、管理员解锁与重置口令、退出登录全部通过；退出后旧 token 失效。
- **成绩主链路**：草稿保存、CSV 导出/预览/导入、成员加入与移出、确认公布与退回草稿、变更记录查询与分页、课程/批次统计、学生查分与成绩单导出全部通过。
- **业务中心**：发布审核提交与管理员审批、休学申请与审批、申请中心成绩复核与审批、选课名额与选退课、补考/重修报名与结果录入、学期趋势与异常分布、帮扶「方案→反馈→结案」闭环全部通过。
- **成绩复核闭环**：学生提交、教师核准（批次退回草稿并更正成绩）、重新确认后完成、再次申请并驳回全部通过。
- **算法与观测**：`/api/algo/*` 五个无持久化副作用的算法能力接口（2 个 GET、3 个 POST）、`/api/desk` 派生通知与已读、`/api/desk/compare`、`/api/desk/merge` 服务端权威合并、`/api/metrics`（admin）全部通过。
- **异常与越权路径**：错误码与权限拒绝由 `ApiIntegrationTest` 与 `tools/api-smoke-test.py` 覆盖；`target/api-coverage.txt` 同时记录了各路由出现的 400/401/403/404/409/429 等状态码。

## 5. 复跑方式

```bash
# 1. Java 全量测试 + 64 条路由 2xx 覆盖校验
mvn --batch-mode verify -DverifyApiCoverage=true

# 2. 在隔离实例上执行契约冒烟（会写入隔离库，不要指向真实业务库）
java -Dfile.encoding=UTF-8 -jar app.jar --server.port=18091
python tools/api-smoke-test.py http://127.0.0.1:18091
```

> 本次 64 路由逐条实测脚本位于构建目录 `target/api-live-test.py`，实测明细保存在 `target/api-live-results.json`（均为构建产物，不入库）。

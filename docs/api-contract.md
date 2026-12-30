# 学绩台 · 后端接口契约 v1.8

## 角色边界（2026-12-23）

教师端含学籍管理员 admin。普通教师的班级列表与名单按负责班级或教学批次授权，班级写入、学生档案写入、学籍流水及未分班名单仅 admin 可访问。教师聚合接口对后两项返回空数组。课程、成绩及课程审计均按任课人隔离。


> 状态：v1.8（2026-12-30）
> 适用：`xuejitai-backend`（Spring Boot 2.7 + MyBatis-Plus + H2/MySQL）
> 联调基线为 main 的 395edf2 加本轮学业帮扶改动。修改接口时同步调整契约和测试，文档版本与发行版本独立。


## 验收修订

- 账号带 `mustChangePassword=true` 时，仅允许查询自身会话、改密和注销，其余认证接口返回 403 `PASSWORD_CHANGE_REQUIRED`。注销将使该账号所有设备的旧凭据失效。

- 教师只可读取和修改本人名下课程、批次、成绩和课程事件。不存在与非本人课程统一返回 404 `NOT_FOUND`。名册按负责班级和教学批次授权，学籍流水限管理员。
- 批次以 `(courseId, classId, semesterId)` 唯一标识。响应带 `id`、`classId`、`semesterId`。路径段支持 `id-{批次ID}`，旧班名路径只解析当前学期且必须指向现有班级。开设请求可传 `classId` 与 `semesterId`，兼容旧客户端的 `klass` 字段，遗漏学期时使用当前学期。教师聚合携带各批次学期，页面按所选学期筛选。
- 归档班级时学生转为无班级，批次持有原班级身份。允许创建同名新班，原批次仍可按批次 ID 查询。旧批次先导出待确认清单，再逐批提交学期映射。
- 学生端按批次成员关系查询。转班不迁移原有成员或成绩，新班由教师手动加人。已确认且有合法分数才返回 `published`，待公布分数为空。平均分、排名、不及格数只统计合法公布分数。
- 保存请求拒绝重复学号和空条目，整单原子失败并返回 400 `BAD_REQUEST`。零人批次确认返回 400 `EMPTY_BATCH`。移出末位成员回到 `empty`。已确认批次加人撤销公布并清除确认时间。
- 生产界面使用真实 API。开发环境可通过 `?mock=1` 开启演示模式。登录失败限制按账号、单实例内存保存。
---

## 1. 通用约定

| 项 | 约定 |
|---|---|
| Base Path | `/api` |
| 编码 | UTF-8，`Content-Type: application/json` |
| 认证 | 登录后拿到 `token`，后续请求带 `Authorization: Bearer <token>` |
| 时间 | 字符串 `yyyy-MM-dd HH:mm`（服务端生成，前端只展示） |
| 金额/分数 | 整数；`score = null` 表示**未录入**，与 `0` 严格区分 |
| 会话 | 无状态签名 token（HMAC-SHA256，载荷含 `token_version`），有效期 12 小时；不做会话存储；按账号的登录失败限流（默认连续 5 次锁 5 分钟）已实现，见 3.1 与 1.2 |

### 1.1 统一响应壳

所有接口返回同一外壳，HTTP 状态码与 `code` 双重表达结果：

```json
{ "code": "OK", "message": "登录成功", "data": { } }
```

### 1.2 错误码

| HTTP | code | 场景 |
|---|---|---|
| 200 | `OK` | 成功 |
| 400 | `BAD_REQUEST` | 参数缺失/格式错误 |
| 400 | `INVALID_SCORE` | 成绩不是 0–100 的整数 |
| 400 | `INVALID_STATUS` | 学籍状态不在 `enrolled/suspended/withdrawn/graduated` 之内 |
| 400 | `INCOMPLETE` | 最终确认时仍有未录入/非法值（`data.offenders` 逐条点名） |
| 401 | `UNAUTHORIZED` | 无 token / token 失效 |
| 401 | `INVALID_CREDENTIALS` | 账号或口令不匹配 |
| 401 | `ACCOUNT_DISABLED` | 账号已停用 |
| 429 | `TOO_MANY_ATTEMPTS` | 同一登录名连续失败 5 次后锁定 5 分钟（`xjt.auth.max-failures` / `lock-minutes` 可调），锁定期间连正确口令也拒绝 |
| 403 | `FORBIDDEN` | 角色不符（学生访问教师接口、教师访问学生接口、非管理员访问学籍写入或 `/api/admin/**`） |
| 403 | `PASSWORD_CHANGE_REQUIRED` | 账号仍在使用初始口令且尝试访问会话/改密/注销以外的接口 |
| 403 | `CONFIRMED_LOCKED` | 已确认批次尝试改分或移出成员 |
| 404 | `NOT_FOUND` | 资源不存在（统一中性表述，不泄漏细节） |
| 409 | `CLASS_EXISTS` / `STUDENT_NO_EXISTS` / `COURSE_CODE_EXISTS` | 唯一键冲突 |
| 409 | `VERSION_CONFLICT` | 批次版本落后（`data.serverVersion` / `data.clientVersion`） |
| 409 | `STALE` | 申请关联的批次已变化，需驳回后重新申请或刷新批次 |
| 409 | `PENDING` | 同类型、同申请人、同批次已有待处理申请 |
| 409 | `CLOSED` | 申请已处理，不可重复审批 |
| 409 | `UNAVAILABLE` | 选课不可选、名额已满或已选课 |
| 409 | `EXISTS` | 该成绩已有帮扶方案 |
| 409 | `STATE` | 帮扶进度已变化，请刷新 |
| 500 | `SIMULATED_FAILURE` | 开发模式专用：请求头 `X-Simulate-Failure: 1` 时登录返回该错误 |
| 500 | `INTERNAL_ERROR` | 未预期异常，统一中性文案，不返回堆栈细节 |
| 503 | `SERVICE_UNAVAILABLE` | 服务就绪探测失败（数据库连接不可用，`data.status = "DOWN"`） |

---

## 2. 数据模型

### 2.1 Batch（课程 × 班级批次）

```json
{
  "klass": "计算机2101",
  "status": "draft",
  "version": 7,
  "total": 8,
  "entered": 6,
  "missing": 2,
  "fail": 2,
  "invalid": 0,
  "pct": 75,
  "savedAt": "09-28 15:42",
  "confirmedAt": "2026-09-24 11:12"
}
```

status 取 draft、confirmed 或 empty。total 为成员数，missing 为留空人数，fail 仅计入低于 60 的有效成绩（含 0）。

### 2.2 Course（含批次）

```json
{
  "code": "CS101",
  "name": "数据结构",
  "tone": "primary",
  "teacher": "王建国",
  "batches": []
}
```

batches 数组元素见 Batch。

### 2.3 Grade（成绩行）

```json
{ "no": "20230101", "name": "李明", "score": 88, "judge": "pass" }
```
`judge` 由服务端判定，取值：`missing`（留空）/`invalid`/`fail`/`pass`。

### 2.4 Class / Student

```json
{
  "id": 1,
  "name": "计算机2101",
  "tone": "primary",
  "studentCount": 9
}
```

学生对象示例

```json
{
  "no": "20230101",
  "name": "李明",
  "klass": "计算机2101",
  "accountStatus": "active",
  "enrollYear": "2023",
  "major": "计算机科学与技术",
  "status": "enrolled",
  "statusLabel": "在读",
  "statusUpdatedAt": null
}
```
`accountStatus`：`active` / `disabled` / `none`（无登录账号）。
`status`：学籍状态，`enrolled` 在读 / `suspended` 休学 / `withdrawn` 退学 / `graduated` 毕业；`statusLabel` 为中文展示。

### 2.5 StatusChange（学籍异动，只增不改）

```json
{ "id": 8002, "no": "20230110", "name": "郑楠", "type": "status",
  "typeLabel": "学籍状态", "from": "在读", "to": "休学",
  "reason": "个人申请休学，登录账号同步停用", "who": "王建国", "time": "2026-09-20 10:00" }
```
`type`：`enroll` 入学注册 / `profile` 档案更正 / `major` 专业调整 / `status` 学籍状态 / `transfer` 转班 / `class` 班级归属。
与 `Change` 并行：`Change` 是全局动态，`StatusChange` 可按学号完整追溯学籍轨迹。

### 2.6 Change（变更记录，只增不改）

```json
{
  "id": 12, "time": "2026-09-28 15:52", "who": "王建国",
  "target": "CS101 × 计算机2101", "change": "批次状态 已确认 → 草稿",
  "from": "已确认", "to": "草稿", "reason": "加入成员郑楠，已确认批次自动退回草稿",
  "tone": "amber", "kind": "batch"
}
```

---

## 3. 认证与服务就绪

### 3.0 `GET /api/health`

无需 token，探测应用与数据库连通性，不泄漏连接串、驱动异常或数据库账号。

```json
{
  "code": "OK",
  "message": "ok",
  "data": {
    "status": "UP",
    "app": "xuejitai-backend",
    "time": "2026-12-26 14:30"
  }
}
```

```json
{
  "code": "SERVICE_UNAVAILABLE",
  "message": "服务暂时不可用",
  "data": {
    "status": "DOWN"
  }
}
```

以上分别为数据库可用（200）和不可用（503）时的响应。

### 3.1 `POST /api/auth/login`

```json
{
  "username": "T0012",
  "password": "<示例旧密码>"
}
```

```json
{
  "code": "OK",
  "message": "登录成功",
  "data": {
    "token": "…",
    "username": "T0012",
    "role": "teacher",
    "displayName": "王建国",
    "mustChangePassword": false
  }
}
```

以上分别为请求和 HTTP 200 响应。

`mustChangePassword = true` 表示账号仍在使用系统分配的初始口令（教师新建学生时为 `true`），
服务端仅放行 `/api/auth/me`、`/api/auth/password`、`/api/auth/logout`，其余认证接口返回 403 `PASSWORD_CHANGE_REQUIRED`，强制先改密。

判定顺序（服务端）：① 字段缺失 → 400 `BAD_REQUEST`；② 开发模式下 `X-Simulate-Failure: 1` → 500 `SIMULATED_FAILURE`（生产忽略该头）；
③ 该登录名处于锁定期 → 429 `TOO_MANY_ATTEMPTS`；
④ 账号不存在或口令不匹配 → 401 `INVALID_CREDENTIALS`（计入失败次数，不存在的账号同样计数）；
⑤ `status = disabled` → 401 `ACCOUNT_DISABLED`；⑥ 通过（失败计数清零）。
**角色来自数据库记录，绝不按登录名格式推断。**

### 3.2 `POST /api/auth/logout`
无请求体；返回 200 `OK`。服务端把账号的 `token_version` +1，该账号此前签发的**所有** token（含其他设备）立即失效，
再用旧 token 请求 → 401 `UNAUTHORIZED`「登录状态已失效，请重新登录。」。不维护会话表。

### 3.3 `GET /api/auth/me`
返回当前身份 `{ username, role, displayName, mustChangePassword }`；token 失效 → 401 `UNAUTHORIZED`。

### 3.4 `POST /api/auth/password`（修改口令）

```json
{
  "oldPassword": "<示例旧密码>",
  "newPassword": "<示例新密码>"
}
```

```json
{
  "code": "OK",
  "message": "口令已修改，其他设备需重新登录",
  "data": {
    "token": "…新 token…",
    "mustChangePassword": false
  }
}
```

以上分别为请求和 HTTP 200 响应。

| 状态 | code | 场景 |
|---|---|---|
| 400 | `BAD_REQUEST` | 原口令或新口令为空 |
| 400 | `INVALID_OLD_PASSWORD` | 原口令不正确（与登录共用失败计数） |
| 400 | `INVALID_NEW_PASSWORD` | 新口令长度不在 6～32 位、与原口令相同、或等于初始口令 `123456` |
| 429 | `TOO_MANY_ATTEMPTS` | 连续输错原口令达到上限，锁定期内拒绝 |

成功后写入新哈希、清除 `mustChangePassword`、`token_version` +1：旧 token 全部失效，客户端改用响应里的新 token。

> token 格式：`base64url(username|role|过期时间|token_version).签名`。升级前签发的三段式 token 视为版本 0，
> 账号未退出/未改口令时继续有效，升级不会把已登录用户踢下线。

---

## 4. 教师端

### 4.1 `GET /api/teacher/overview`
首页聚合：KPI + 课程批次树 + 变更记录。

```json
{
  "code": "OK",
  "data": {
    "kpi": {
      "courses": 4,
      "batches": 8,
      "confirmed": 2,
      "missing": 52,
      "fail": 13
    },
    "courses": [],
    "changes": [],
    "todos": [
      {
        "title": "CS101 × 计算机2102",
        "text": "全班 30 人均未录入",
        "action": "去录入",
        "course": "CS101",
        "kind": "missing"
      }
    ]
  },
  "message": "success"
}
```

以上为结构示意，省略内容包括 Course，Change，最多 4 条。

#### `GET /api/teacher/bootstrap`（一次性取数）

角色：teacher（含 admin）。前端启动时一次拉取全量数据，避免逐页多次请求；学生返回 403 `FORBIDDEN`。

```json
{
  "code": "OK",
  "data": {
    "classes": [
      {
        "id": "1",
        "name": "计算机2101",
        "tone": "primary",
        "count": 9,
        "students": []
      }
    ],
    "courses": [],
    "changes": [],
    "statusChanges": [],
    "unassigned": []
  },
  "message": "success"
}
```

以上为结构示意，省略内容包括 Student，含 enrollYear / major / status / statusLabel / statusUpdatedAt，Course，含批次与成绩，Change，最近 20 条，StatusChange，最近 50 条，无班级归属的 Student，含学籍字段。

- `classes` 按教师授权范围返回，每个班级内联完整名单；普通教师仅见其负责班级或教学批次涉及的班级。
- `changes` 与 `statusChanges` 分别为 `GET /api/changes?limit=20` 与 `GET /api/status-changes?limit=50` 的等价快照，只读。
- 该接口为联调/首屏取数聚合，不替代各业务接口的写入与校验；写操作仍须走对应接口。

### 4.2 班级

| 方法 | 路径 | 说明 |
|---|---|---|
| GET | `/api/classes` | `{ classes: [Class], totalStudents, unassigned: [Student] }` |
| GET | `/api/classes/{name}/students` | `{ klass, students: [Student] }`（按学号排序） |
| POST | `/api/classes` | `{ name }` → 201；重名 409 `CLASS_EXISTS` |
| PATCH | `/api/classes/{name}` | `{ name }` → 只改名；名单与批次成员、成绩不变 |
| DELETE | `/api/classes/{name}` | 归档班级：学生转为「无班级归属」，课程批次保留旧班级 ID。返回 `{ movedStudents, keptBatches }` |
| POST | `/api/classes/{name}/students` | `{ no, name }` → 201；学号重复 409 `STUDENT_NO_EXISTS`；同时创建登录账号，初始口令为随机生成的 10 位数字，在响应 `initialPassword` 中仅返回一次，并标记 `mustChangePassword = true` |

### 4.3 学生

| 方法 | 路径 | 说明 |
|---|---|---|
| PATCH | `/api/students/{no}` | `{ name }` 改姓名（不动账号与成绩） |
| POST | `/api/students/{no}/transfer` | `{ toClass }` 只改当前归属，历史课程关系与成绩不变 |
| GET | `/api/students/unassigned` | 无班级归属成员列表 |
| PATCH | `/api/students/{no}/enrollment` | `{ enrollYear, major, status, reason }` 编辑学籍档案；有变化才保存，`reason` 必填；逐项写异动记录 |
| GET | `/api/status-changes?student=&limit=` | 学籍异动流水（按时间倒序），`student` 为空返回全部，`limit` 上限 200 |

#### 学籍档案口径（`PATCH /api/students/{no}/enrollment`）

- 只提交需要修改的字段，未提交的字段保持原值；`reason` 必填且不为空。
- `enrollYear` 为 4 位数字，`major` 非空，`status` 为 `enrolled/suspended/withdrawn/graduated` 之一，否则 400 `INVALID_STATUS`。
- 无任何字段变化 → 400 `BAD_REQUEST`（`学籍信息没有变化，无需保存`）。
- 每变化一项写一条 `StatusChange`，另写一条 `Change` 汇总；只增不改。
- 新生入学、转班、删除班级也会自动写入对应异动记录。

> 学籍状态不参与成绩与课程成员判定：休学/退学的学生成绩仍保留，公布口径不变。

转班仅更新当前班级，原班成绩继续按批次显示；新班由教师手动加入。

### 4.4 课程

| 方法 | 路径 | 说明 |
|---|---|---|
| GET | `/api/courses` | `[Course]`（含批次） |
| POST | `/api/courses` | `{ code, name }` → 201；代码重复 409 `COURSE_CODE_EXISTS` |
| GET | `/api/courses/{code}` | 单门课程详情（含批次） |
| PATCH | `/api/courses/{code}` | `{ name }` 修改课程名称；代码不可改。当前学期学生端立即显示新名称，历史学期保持原名 |
| DELETE | `/api/courses/{code}` | 删除课程；课程下还有批次 → 409 `COURSE_HAS_BATCHES` |
| POST | `/api/courses/{code}/batches` | `{ klass }` 开设批次 → 201，该班当前学生全部加入（成绩未录入）；班级无学生时状态为 `empty`。已存在 → 409 `BATCH_EXISTS`；班级不存在 → 404 |
| DELETE | `/api/courses/{code}/batches/{klass}` | 删除批次及其成员行；已确认 → 403 `CONFIRMED_LOCKED`；已录入任何成绩 → 409 `BATCH_HAS_SCORES`（不提供级联删除成绩） |
| GET | `/api/courses/{code}/stats` | 课程级统计，见下方「统计字段」 |

#### 统计字段

`/stats` 与批次详情里的 `batch` 都包含以下字段（只增不改，旧字段含义不变）：

| 字段 | 说明 |
|---|---|
| `avg` | 已录入合法成绩的平均分，保留一位小数；全部未录入时为 `null` |
| `max` / `min` | 最高 / 最低分；全部未录入时为 `null` |
| `bands` | 分数段人数：`fail`（<60）、`60-69`、`70-79`、`80-89`、`90-100`（含 100 分） |

未录入（`null`）和非法值不计入平均分与分数段；`fail` 段人数与原有的 `fail` 字段一致。

> 教师账号的新增 / 停用暂未提供接口：当前管理员提供解锁及重置口令功能。

### 4.5 批次与成绩（工作台核心）

#### `GET /api/courses/{code}/batches/{klass}`

```json
{
  "code": "OK",
  "data": {
    "course": {
      "code": "CS101",
      "name": "数据结构",
      "teacher": "王建国"
    },
    "batch": {},
    "grades": [],
    "members": [
      {
        "no": "20230101",
        "name": "李明",
        "klass": "计算机2101"
      }
    ],
    "unassigned": [
      {
        "no": "20230110",
        "name": "郑楠"
      }
    ],
    "changes": []
  },
  "message": "success"
}
```

以上为结构示意，省略内容包括 Batch，Grade，按学号，Change，最多 6 条。

#### `PUT /api/courses/{code}/batches/{klass}/grades`

阶段性保存（**不等于公布**）。请求：

```json
{ "version": 7, "grades": [ { "no": "20230101", "score": 88 }, { "no": "20230105", "score": null } ] }
```

- 任一 `score` 非 0–100 整数 → 400 `INVALID_SCORE`，`data.offenders` 给出学号；
- `version` 与服务端不一致 → 409 `VERSION_CONFLICT`；
- 成功 → `version + 1`，`savedAt` 更新，写入变更记录（有分数变化时），批次仍为 `draft`；
- 已确认批次 → 403 `CONFIRMED_LOCKED`。

#### `GET /api/courses/{code}/batches/{klass}/grades.csv`
文件首行必须是导出时的批次标识，例如 XJT:2026-1,course:CS101,batch:3001。缺失或与目标不匹配时，预览和提交均返回 400 CSV_BATCH_MISMATCH。其后为可选表头及三列成绩。

导出本批次成绩为 CSV（`text/csv; charset=UTF-8`，带 BOM，Excel 双击打开不乱码），以附件下载。
表头 `学号,姓名,成绩`，成绩为空表示未录入。以 `= + - @` 开头的文本会加前缀 `'`，防止被 Excel 当作公式执行。

#### `POST /api/courses/{code}/batches/{klass}/grades/preview?version=3`

仅教师可用。请求与导入相同，工作台使用 `id-{批次ID}` 标识具体学期的批次。预览不修改成绩、版本或日志。响应包含以下字段。

- `changes[]` 包含记录序号 record、学号 no、姓名 name、原分 from、新分 to 和跨及格线标志 crossing。新增成绩的原分为 null。
- `added`、`crossed`、`unchanged`、`skipped` 分别统计新增、跨线、未变、空分跳过数量。覆盖数等于变化总数减新增数。
- `absentMissing[]` 仅列出未出现于文件且库中仍无成绩的学生。`offenders[]` 汇总非法分数及名单问题。结构错误直接返回 400。存在问题或没有变化时，工作台禁用提交。
- 复核后用相同文件和原版本提交。预览不锁定数据，提交时重新验证。

#### `POST /api/courses/{code}/batches/{klass}/grades/import?version=3`
请求体为 CSV 文件原始内容（`Content-Type: text/csv`），格式同导出；支持 UTF-8（可带 BOM）和 Excel 默认的 GBK，最大 1MB / 2000 行。

- 非空分数按学号和批次名单中的姓名双重核对，错人或非本批次成员返回 400 `ROSTER_MISMATCH`。允许省略精确表头，每条记录必须恰有三列，带引号字段可包含换行。
- **成绩为空的行跳过、不清空已有成绩**；只想改几个人时，表里只放这几行即可。
- 接受 0–100 的十进制整数及仅带零小数位的写法。非法值返回 400 `INVALID_SCORE`（附 `offenders`）。全部同分时返回成功且不增加版本。
  版本不一致 → 409 `VERSION_CONFLICT`；已确认 → 403 `CONFIRMED_LOCKED`。
  学号重复、列数不符、引号畸形或编码无效 → 400 `INVALID_CSV`。任何一处出错整份文件都不写入。没有有效非空成绩返回 400 `EMPTY_IMPORT`，不增加版本。
- 成功响应在保存结果基础上增加 `imported`（导入行数）、`skipped`（空成绩跳过行数），变更记录原因记为「CSV 导入」。`changed` 为分数实际变化的行数。

#### `POST /api/courses/{code}/batches/{klass}/confirm`

```json
{ "version": 8 }
```
- 有未录入或非法值 → 400 `INCOMPLETE`，`data.offenders = [{ no, name, reason }]`；
- 全部合法 → 批次 `status = confirmed`，记录 `confirmedAt`，写变更记录；
- 版本冲突 → 409；已确认 → 直接返回当前状态（幂等）。

#### `POST /api/courses/{code}/batches/{klass}/reopen`

```json
{ "version": 9 }
```
- 仅**已确认**批次可退回；草稿 / 暂无学生 → 400 `BAD_REQUEST`；
- 退回后 `status = draft`、`confirmedAt = null`、版本 +1，**公布随之撤销**（学生端回到「待公布」，不再带分数），写变更记录；
- 版本落后 → 409 `VERSION_CONFLICT`。

#### `POST /api/courses/{code}/batches/{klass}/members`

```json
{ "nos": ["20230110"] }
```
- 已确认批次加成员 → **自动退回草稿**并写变更记录；
- 新成员成绩为 `null`（未录入）；
- 返回更新后的 `batch` 与 `added`。

#### `DELETE /api/courses/{code}/batches/{klass}/members/{no}`
- 草稿批次：移出成功并留记录；
- 已确认批次：403 `CONFIRMED_LOCKED`，数据不变。

#### `GET /api/changes?course=CS101&limit=10`
变更记录（按时间倒序，只读），`data` 为数组。`limit` 上限 200。

#### `GET /api/changes/page`
变更记录分页 + 筛选（仅教师）。参数均可选：

| 参数 | 说明 |
|---|---|
| `course` | 课程代码，精确匹配 |
| `kind` | 类型：`score`（改分）/ `batch`（批次、成员、班级） |
| `keyword` | 在对象、变更内容、原因、操作人中模糊匹配 |
| `from` / `to` | 时间范围，`yyyy-MM-dd` 或 `yyyy-MM-dd HH:mm`；`to` 只给日期时包含当天 |
| `page` / `size` | 页码从 1 开始，默认 1；每页默认 20，上限 200 |

```json
{
  "code": "OK",
  "data": {
    "items": [],
    "total": 57,
    "page": 1,
    "size": 20,
    "pages": 3
  },
  "message": "success"
}
```

以上为结构示意，省略内容包括 Change。

#### 成绩复核申请（教师侧）

| 方法 | 路径 | 说明 |
|---|---|---|
| GET | `/api/teacher/reviews?status=pending` | 本人任课课程的复核申请，按时间倒序；`status` 可选 `pending` / `approved` / `rejected` / `completed` |
| POST | `/api/teacher/reviews/{id}/approve` | `{ "newScore": 76, "reply": "已核对卷面分，更正为 76 分。" }`；核准后批次自动退回草稿并更正该生成绩，教师需**重新确认**后学生才看到更正结果 |
| POST | `/api/teacher/reviews/{id}/reject` | `{ "reply": "经核对原成绩无误。" }`；维持原成绩 |

- 只能处理本人任课课程的申请；无权或不存在统一返回 404 `NOT_FOUND`。
- 非 `pending` 状态再次处理 → 400 `REVIEW_ALREADY_HANDLED`；处理意见 2–300 字；核准成绩必须为 0–100 整数。
- 批次重新确认后，已核准申请自动变为 `completed`，全过程写入 `kind=review` 的只增不改审计。

---

## 5. 学生端

### 5.1 `GET /api/semesters`
`[ { id, label, year, term, current } ]`

### 5.2 `GET /api/student/grades?semester=2026-1`

```json
{ "code": "OK", "data": {
  "semester": { "id": "2026-1", "label": "2026-2027 学年 第一学期", "current": true },
  "grades": [ { "batchId": "3001", "klass": "计算机2101", "code": "CS101", "name": "数据结构", "teacher": "王建国", "status": "published", "score": 88,
                "credits": 3, "point": 3, "classAvg": 78.5, "rank": 3, "classSize": 30 } ],
  "summary": { "total": 6, "published": 4, "pending": 2, "fail": 2, "avg": 54.8,
               "gpa": 1.35, "classAvg": 72.3,
               "top3": [ { "code": "GE101", "name": "大学英语（三）", "score": 86 } ] }
} }
```

**公布口径**：以所选学期的批次成员关系为准。快照在没有同课批次成员记录时保留。

### 5.3 管理员账号维护（仅 admin）

```http
POST /api/admin/users/{username}/unlock
POST /api/admin/users/{username}/reset-password
{ "password": "新口令（6–32 位）", "reason": "重置原因" }
```

解锁会清零持久化失败次数并允许重新登录；重置口令会激活账号、要求首次登录改密、递增 `token_version` 使旧 token 失效，并写入账号审计。

### 5.4 `GET /api/student/transcript.csv`

导出学生本人全学期成绩单（UTF-8 BOM CSV）。仅学生角色可访问，未公布课程不输出分数，列：学号、姓名、班级、学期、课程代码、课程名称、任课教师、学分、成绩、绩点、等级、公布状态。

### 5.5 成绩复核申请（学生侧）

| 方法 | 路径 | 说明 |
|---|---|---|
| GET | `/api/student/reviews` | 本人申请列表（含状态、原成绩、核准成绩、教师回复） |
| POST | `/api/student/reviews` | `{ "batchId": "3001", "reason": "申请复核该门课程成绩，核对卷面分。" }` → 200；理由 5–300 字 |

- 只能对**已公布且已录入**的成绩申请；同一批次已有 `pending` 或 `approved` 申请时返回 409 `REVIEW_EXISTS`；`rejected` 后可重新申请。
- 申请状态：`pending` 待处理 → `approved` 已核准 / `rejected` 已驳回；核准后教师重新确认批次变为 `completed`。
- 学生只能读自己的申请；访问教师复核接口返回 403。

### 5.6 `GET /api/metrics`（仅 admin）

运行指标快照：`data.http` 含 `count/errors/avgMs/p50Ms/p90Ms/p95Ms/p99Ms/maxMs`，`data.jvm` 含 `heapUsedMb/heapCommittedMb/heapMaxMb/processors/uptimeSec`，`data.slowSql` 为最近 50 条超过 `xjt.metrics.slow-sql-ms`（默认 200 ms）的 SQL 摘要（不含参数值）。详见 [performance-observability.md](performance-observability.md)。

---

## 6. 服务端承担的业务规则

| 规则 | 落点 |
|---|---|
| 留空≠0 | `score` 允许为 NULL；统计时 NULL 计 missing，0 计 fail（<60）且计入不及格 |
| 未录入不并入不及格 | `Batch.missing` 与 `Batch.fail` 分开计算 |
| 草稿不公布 | 学生端只返回 `confirmed` 批次的分数；其余 `score = null` |
| 全班合法才可确认 | `confirm` 前置校验，逐条返回 `offenders` |
| 保存≠公布 | `PUT grades` 只改草稿与版本，不改 `status` |
| 已确认只读 | `PUT grades` / `DELETE member` 对 `confirmed` 返回 403 |
| 审批留痕 | `t_change` 只插入，不提供更新/删除接口 |
| 账号与角色 | `t_user` 单表；角色取自库，登录名只作为 key |
| 归档班级不级联 | 学生 `class_id` 置空，批次保持原班级 ID，成绩保留 |
| 转班不迁移成绩 | 只改学生当前归属；原班批次成员与成绩不动，不自动加入新班批次（详见 4.3 转班口径） |
| 送审先审后发 | 发布审核通过只校验批次版本与归属，不改变批次状态；仍需任课教师在工作台确认公布 |
| 复核通过撤公布 | 申请中心 `review` 通过后整批退回草稿（撤销公布），教师修正并重新确认后才重新可见 |
| 选课名额与在读约束 | 仅本班在读学生可选；名额为 0 或已满不可选；只能退本人选修且未录入分数与备注的课程 |
| 补考重修保留原成绩 | `t_exam` 单独记录报名与结果，不回写 `t_grade.score` |
| 帮扶闭环 | 低于 60 分才可制定方案；方案 → 学生反馈 → 教师结案逐级推进，不允许跳步或重复 |

---

## 7. 与前端原型状态的对应

| 原型状态 | 真实接口如何产生 |
|---|---|
| 登录 · 提交中 / 凭据错 / 停用 / 请求失败 | `/auth/login` 的 200 / 401 / 401 / 500 |
| 加载中 / 加载失败 | 前端请求 pending / 网络或 5xx 错误（原型可用 `?state=` 强制复现） |
| 学号重复 / 课程代码重复 | 409 `STUDENT_NO_EXISTS` / `COURSE_CODE_EXISTS` |
| 非法值逐条点名 | 400 `INVALID_SCORE` + `data.offenders` |
| 最终确认被拒 | 400 `INCOMPLETE` + `data.offenders` |
| 并发冲突 | 409 `VERSION_CONFLICT` + `data.serverVersion` |
| 已确认只读 / 移出被拒 | 403 `CONFIRMED_LOCKED` |
| 未公布 | 学生端 `status = pending`，`score = null` |
| 统一拒绝 | 403 `FORBIDDEN` / 404 `NOT_FOUND`（中性文案） |

---

## 8. 算法与服务端权威决策接口（2026-12-23）

算法方向落在 `com.xuejitai.algo`，通过以下接口提供可复测计算；均为只读、不改动业务数据，越权返回 403 `FORBIDDEN`。算法设计与验证见 [algorithms.md](algorithms.md)。

| 方法 | 路径 | 角色 | 说明 |
|---|---|---|---|
| GET | `/api/algo/stats?code=&klass=` | teacher | 批次成绩统计升级：`moments`（均值/方差/标准差/偏度/P25/P50/P75/IQR）、`rows`（competitionRank/denseRank/zScore/dynamicGrade） |
| POST | `/api/algo/cell-merge` | teacher | `{ left, right }` 为带向量时钟的单元格版本数组，返回收敛后的 `merged` 与需人工决策的 `conflicts` |
| POST | `/api/algo/csv-analyze` | teacher | `{ rows }` 为 CSV 行数组，返回模糊列映射 `columns` 与 IQR 离群提示 `outliers`（只读建议） |
| GET | `/api/algo/risk` | teacher / student | 基于本人/本人课程各学期已公布成绩的 `assessment`（风险分/等级/斜率/口径）与 `terms` |
| POST | `/api/algo/schedule` | teacher | `{ intervals }` 为 `[[start,end],...]` 时间区间，返回最少资源数 `minRooms` 与无冲突时段分配 `slots` |

### 8.1 服务端权威合并决策

| 方法 | 路径 | 角色 | 说明 |
|---|---|---|---|
| POST | `/api/desk/compare?code=&batch=` | teacher | 请求体为打开工作台时的成绩快照数组 `[{ no, name, score, remark }]`；服务端按 `batch` 批次 ID（`id-{batch}`）读取最新成绩，逐条比对 `score` / `remark` / `name` 并返回 `changed`（发生差异或已不存在的学号数组）。只读，不写库 |
| POST | `/api/desk/merge?code=&batch=` | teacher | `{ original, scores, remarks }` 为客户端打开时的成绩快照与未保存编辑；服务端以向量时钟三方比较产出 `retained` / `retainedRemarks` / `decisions`（含 `crdtWinner` 建议）、`autoMerged`、`conflicts`、`authoritative=true` |

- `POST /api/desk/compare` 返回批次详情（同 `GET /api/courses/{code}/batches/{klass}`）并在 `data` 中附加 `changed`；`code` 为课程代码，`batch` 为批次数字 ID，学生返回 403 `FORBIDDEN`。
- 合并决策由服务端产出，前端只做交互预览；最终保存仍经 `PUT /courses/{code}/batches/{klass}/grades` 的版本号条件更新与审计。
- 通知与已读状态统一以后端 `GET /api/desk`（读 `t_seen`）与 `POST /api/desk/read`（写 `t_seen`，请求体为 `batch-{id}-{version}` 通知编号数组，单次最多 500 条）为准，前端不再用 localStorage 记录已读。

---

## 9. 业务中心接口（v1.6 补录）

业务中心由顶部「业务中心」弹窗承载，包含申请审批、选课与考试、分析与帮扶三组接口。接口实现随 1.5.0 交付，本文补录并对应契约 v1.6。

### 9.1 申请审批 `/api/requests`

#### `GET /api/requests`

角色：已登录教师 / 管理员 / 学生。返回当前账号可见的申请记录与可申请批次选项。

```json
{
  "code": "OK",
  "message": "success",
  "data": {
    "admin": true,
    "records": [
      {
        "id": "00000000-0000-4000-8000-000000000001",
        "kind": "publish",
        "applicant": "T0012",
        "handler": null,
        "batch_id": 3001,
        "batch_ref": "3001",
        "revision": 7,
        "subject": "数据结构",
        "reason": "核对发布",
        "state": "pending",
        "answer": null,
        "created_at": "2026-12-29T01:00:00.000+00:00",
        "handled_at": null,
        "pending_key": "publish:T0012:3001",
        "preview": [
          {
            "student_no": "20230101",
            "score": 88
          }
        ]
      }
    ],
    "options": []
  }
}
```

- `records` 范围为「本人提交的申请」加「本人审批范围内的申请」：除本人提交外，教师/学生可见 `handler=本人` 的记录；管理员（`admin=true`）可见 `handler=本人` 或 `kind<>'review'` 的记录。按创建时间倒序。
- 管理员查看 `pending` 的 `publish` 申请时，附带 `preview`：仅当前批次版本仍等于 `revision` 时查询实时成绩，版本变化返回空数组，并未持久化快照（`student_no`、`score`，按学号排序）。
- `options`：学生为本人已有成绩的已确认批次；教师/管理员为本人任课的草稿批次。

#### `POST /api/requests`

请求体：

```json
{ "kind": "publish", "reason": "第 7 版草稿送审", "batch": "3001" }
```

| `kind` | 提交角色 | 前置条件 | 需 `batch` |
|---|---|---|---|
| `suspended` 休学 | student | 当前学籍为 `enrolled` | 否 |
| `enrolled` 复学 | student | 当前学籍为 `suspended` | 否 |
| `review` 成绩复核 | student | 批次已确认且本人在该批次有成绩行 | 是 |
| `publish` 发布审核 | teacher（admin 提交返回 400「请由授课教师发起送审」） | 批次为草稿且本人任课 | 是 |

- `reason` 必填，1–300 字，超限或为空返回 400。
- `review` / `publish` 的 `batch` 不在可申请范围时返回 404「无可申请的批次」。提交时对批次行加锁复核版本，版本已变化返回 409 `STALE`；提交时记录的 `revision` 为送审时的批次版本。
- `review` 的审批人 `handler` 记为批次任课教师；`publish` 由学籍管理员审批，待处理时 handler 为 null。
- 同类型、同申请人、同批次仅允许一条待处理申请（`pending_key` 唯一），重复提交返回 409 `PENDING`。
- 成功返回 `data: { "id": "<申请ID>" }`。

#### `POST /api/requests/{id}/decision`

请求体 `{ "answer": "处理意见", "state": "approved" }`：`answer` 1–300 字；`state` 取 `approved` / `rejected`，其他值返回 400。

- 权限：`review` 仅该批次的任课教师（`handler`）可审批，其他教师返回 404「申请不存在」；`publish` / `suspended` / `enrolled` 仅学籍管理员可审批，其他角色返回 403。
- 不可审批本人提交的申请 → 403 `FORBIDDEN`「不可审批本人提交的申请」。
- 申请不是 `pending` → 409 `CLOSED`「已处理」。
- `state=approved` 时：
  - `suspended` / `enrolled`：以 `answer` 为原因更新该生学籍状态，按 4.3 写入异动与变更审计；
  - `publish`：复核批次版本仍为 `revision` 且仍由申请人任课，否则 409 `STALE`「批次已变化，请驳回后重新申请」；通过本身不改变批次状态，由教师在课程工作台确认公布；
  - `review`：复核批次版本仍为 `revision` 且任课教师为当前审批人，否则 409 `STALE`；通过后调用批次 `reopen`，整批退回草稿并撤销公布，教师修正后需重新确认公布。
- 处理完成后写入 `handler`（当前处理人）与 `handled_at`，清空 `pending_key`，同一事项、批次可重新申请。
- 成功返回 `data: { "state": "approved" }`。

### 9.2 选课与考试 `/api/registration`

#### `GET /api/registration`

角色：学生 / 教师 / 管理员。只读返回当前账号范围内的选课与考试数据。

| 字段 | 说明 |
|---|---|
| `courses` | 未确认（`status<>'confirmed'`）批次。`bid`（字符串批次 ID）、`name`、`class_name`、`semester_id`、`capacity`（未设置时为空）、`used_count`（已选人数，即批次成绩行数）、`joined_count`（本人已加入行数）、`removable`（本人选修且分数为 NULL、备注为 NULL 或空串的行数）。学生仅返回 `capacity>0` 且本人在该批次的班级、学籍为在读的批次；教师/管理员仅返回本人任课批次 |
| `failures` | 已确认且 `score<60` 的成绩行：`bid`、`name`、`student_no`、`score`、`semester_id`。学生仅本人，教师仅本人课程 |
| `exams` | 补考/重修记录：`bid`、`name`、`kind`、`student_no`、`original_score`、`result_score`。学生仅本人，教师仅本人课程 |

#### `POST /api/registration/{id}`

请求体 `{ "op": "result", "value": "80", "no": "20230101", "kind": "makeup" }`，成功返回 `data: { "saved": true }`。批次不存在返回 404「无此批次」；写入时对批次行加锁。

| 调用角色 | `op` | 参数 | 规则 |
|---|---|---|---|
| 教师（限本人任课批次，否则 404） | `capacity` | `value` 为 0–9999 的整数字符串 | 设置或更新 `t_offering.capacity`；填 0 表示停止选课（不再对学生开放）。已确认批次，或 `value>0` 且小于当前已选人数 → 400「容量不能小于现有人数」 |
| 教师（限本人任课批次） | `result` | `value`（成绩）、`no`、`kind`（`makeup`/`retake`） | 仅已确认批次；`value` 为 0–100 整数；仅当对应 `t_exam` 记录 `result_score` 为空时写入一次，否则 400「请检查补考记录和分值」。不回写 `t_grade.score` |
| 学生 | `makeup` / `retake` | 无 | 仅已确认批次且本人在该批次成绩 `< 60`；同批次同类型未重复报名。否则 400「已报名或不符合条件」。记录报名时原分 `original_score` |
| 学生 | `join` | 无 | 批次未确认、本人在批次所属班级且学籍为 `enrolled`、名额已设置且未满、本人尚未加入，否则 409 `UNAVAILABLE`。成功后插入空成绩的 `t_grade` 与 `t_elective`，批次状态在 `empty`/`draft` 间同步并 `version+1` |
| 学生 | `drop` | 无 | 仅批次未确认，且只能退本人经 `t_elective` 选修、成绩为 `null` 且备注为空的课程；否则 400「只能退出自己选修且未录入成绩和备注的课程」。0 分视为已录入。成功后批次状态同步并 `version+1` |

- 已确认批次拒绝学生 `join` / `drop`，返回 400「成绩已发布」。
- 角色不符由权限校验返回 403；未知 `op` 返回 400「操作无效」。

### 9.3 分析与帮扶 `/api/insights`

#### `GET /api/insights`

角色：学生 / 教师 / 管理员。只统计 `status='confirmed'` 且 `score is not null` 的成绩；学生限本人，教师/管理员限本人任课课程。

| 字段 | 说明 |
|---|---|
| `terms` | 按 `semester_id` 倒序聚合：`semester_id`、`total`（有效成绩数）、`mean_score`（算术平均分，保留 1 位小数）、`failed`（`<60` 人数） |
| `anomalies` | 仅教师/管理员返回，学生恒为空数组：按批次分组，有效成绩数 ≥ 3 且「全班同分」或「至少半数不及格」；字段 `semester_id`、`name`、`class_name`、`total`、`reason` |
| `cases` | 成绩 `< 60` 或已有帮扶记录的成绩行：`gid`（成绩 ID 字符串）、`semester_id`、`name`、`student_no`、`score`、`plan_text`、`feedback`、`outcome` |

**v1.8 案例补充字段**　每条 cases 记录增加批次号 bid（字符串）、课程代码 code、班级 class_name、姓名 student_name，以及以下两个字段。旧字段、写入权限和请求格式保留。

| 字段 | 类型与规则 |
|---|---|
| assessment | 对象。按当前账号可见范围和该生学号汇总所有已确认非空成绩。学生见本人，教职工只统计本人任课。页面筛选不会重算风险。 |
| assessment.termCount / total / failed | 有效学期数、总门次、低于 60 分门次，均为整数。零分纳入，未录入排除。 |
| assessment.average / trendSlope / failRate | 学期均分等权平均、按有成绩学期顺序拟合的线性斜率、按门次计算的未及格率。单学期斜率为 0，页面不作趋势判断。 |
| assessment.risk / level / basis | 沿用 AcademicRisk.assess 的 0–100 规则分、low / medium / high 和解释文本。30 起为中，60 起为高。只用于排序与建议。 |
| exams | 同批次、同学号的记录数组，无记录为 []。kind 为 makeup 或 retake，original_score 是报名时快照，result_score 为 0–100 整数或 null。按 kind 排序，不覆盖原分。 |

报名及登记结果复用 `POST /api/registration/{id}`，路径使用 bid。方案、反馈及结案使用 gid。按权限读不到案例时不返回关联信息。案例列表与学期统计在同一个只读事务中查询。

#### `POST /api/insights/{id}`

请求体 `{ "action": "plan", "note": "每周安排一次答疑" }`，`note` 1–300 字，成功返回 `data: { "saved": true }`。`{id}` 为成绩 ID，须在当前账号可见范围内，否则 404「未找到可见成绩」。

| `action` | 角色 | 前置状态 | 结果 |
|---|---|---|---|
| `plan` | 教师 / 管理员 | 成绩 `< 60` 且尚无帮扶记录 | 写入 `t_support.plan_text`；成绩 `>=60` → 400「成绩未触发预警」；已有方案 → 409 `EXISTS` |
| `reply` | 学生 | 已有方案且 `feedback` 为空 | 写入学生反馈 `feedback` |
| `close` | 教师 / 管理员 | 已有反馈且 `outcome` 为空 | 写入结案结果 `outcome` |

- 状态不满足（重复反馈、未反馈即结案等）返回 409 `STATE`「进度已变化，请刷新」；其他角色调用对应动作返回 403。

---

### 9.4 工作台与业务中心调用手册

以下十条与 `8 的 merge 配套。示例为独立的虚构场景，沿用 `1 认证及错误响应。GET 无请求体，POST 为 `application/json`，返回 JSON，成功均为 HTTP 200。表内 Header 适用于每个请求，示例省略凭据。

| 参数名 | 所在位置 | 数据类型 | 是否必填 | 默认值 | 取值范围 | 说明 |
|---|---|---|---|---|---|---|
| Authorization | Header | string | 是 | 无 | Bearer 加空格和登录令牌 | 账号及角色由服务端解析 |
| Content-Type | Header | string | POST 是 | 无 | application/json | UTF-8 |

| 入口 | 学生 | 教师 | 学籍管理员 |
|---|---|---|---|
| desk / read | 本人已公布、本人标记 | 本人任课、本人标记 | 同教师 |
| compare / merge | 禁止 | 本人课程 | 本人课程 |
| requests 查询与提交 | 本人、休复学和复核 | 本人及指定复核、发起送审 | 本人、指定复核及全部非复核申请，不发起送审 |
| decision | 禁止 | 指派给自己的复核 | 非复核及指派给自己的复核，禁止自审 |
| registration | 本班开放批次、本人选退和考试 | 任课容量和考试结果 | 同教师 |
| insights | 本人趋势及反馈 | 任课统计、制定和结案 | 同教师 |

| HTTP 状态码 | 业务错误码 | 触发条件 | 建议处理方式 |
|---|---|---|---|
| 401 | UNAUTHORIZED | 未登录或令牌失效 | 重新登录 |
| 403 | PASSWORD_CHANGE_REQUIRED | 需先改密 | 完成改密并换令牌 |
| 403 | FORBIDDEN | 动作角色不符或自审 | 切换到有权限的账号 |
| 404 | NOT_FOUND | 目标缺失或不在指定范围 | 从可见列表重新选择 |
| 400 | BAD_REQUEST | 业务字段不合法 | 按下表修正 |
| 409 | REVIEW_REQUIRED | 启用送审后当前版未获批准，调用 confirm | 重新送审并等待通过 |

**数据约定**　JSON 名称区分大小写。保留 JDBC 的 snake_case 和工作台的 camelCase。计数、版本、分值为数字，标记 read、admin、saved 为布尔，其余文本和编号按示例。路径 id 分别为 UUID、批次号、成绩行号。BIGINT 在 JS 中用字符串传递，优先 batch_ref、bid、gid，勿用 Number 转换 batch_id。空列表返回 []，空分数为 null，0 分参加统计。请求记录的 batch_id、batch_ref、revision 在学籍类为空，handler、answer、handled_at、pending_key 随状态可空，preview 只在管理员查询待发布审核时附加，score 可空。capacity、result_score 及帮扶三段文本可空。时间戳按响应偏移解析并转本地时间，数据库 TIMESTAMP 受连接时区影响，MySQL 验证指定 Asia/Shanghai。批次 savedAt、confirmedAt 为可空展示文本，不能用于版本判断。

**事务与兼容**　各写接口各自提交，异常回滚。列表可能在查询后变化。批次保存用 version 条件更新，409 后保留本地编辑，重读再决定。审批锁申请行，通过时核对批次版本及教师，驳回可释放过期申请。休复学通过调用 ClassService 写学籍及流水。选退锁批次，成功后版本加一，按人数变为 empty 或 draft。容量为零会隐藏学生列表入口，直接退课仍按选修归属、确认状态、分数与备注判断。考试记录独立保存。帮扶锁可见成绩行，再按空字段条件更新。除已读和相同容量设置外，不要盲目重放写请求。v1.8 保留原路径及字段，调用方应容忍附加字段。

#### 工作台 · `GET /api/desk?term=2026-1`

教师按学期精确匹配，批次 ID 降序。空名单加成员，有空分去录入，全录去核对。已确认批次只进分布，有效分数为分母，按 <60、60–69、70–79、80–89、90–100 返回百分比，分别四舍五入到一位，无有效分跳过。items 的 title 为课程代码与班级，action 为按钮，focus、page、params 用于跳转，accent 为样式，read 表示本人已读。

| 参数名 | 所在位置 | 数据类型 | 是否必填 | 默认值 | 取值范围 | 说明 |
|---|---|---|---|---|---|---|
| term | Query | string | 否 | 空串 | 学期编号 | 教师省略不代表全部 |

```http
GET /api/desk?term=2026-1 HTTP/1.1
```

**HTTP 200**

```json
{
  "code": "OK",
  "message": "success",
  "data": {
    "items": [
      {
        "id": "batch-3007-0",
        "read": false,
        "title": "CS103 × 数据科学2202",
        "courseName": "数据库原理",
        "course": "CS103",
        "klass": "数据科学2202",
        "focus": "members",
        "action": "加成员",
        "accent": "accent-primary",
        "text": "请添加课程成员",
        "page": "workspace",
        "params": {
          "course": "CS103",
          "klass": "数据科学2202",
          "focus": "members"
        }
      }
    ],
    "distributions": [
      {
        "name": "CS104 × 软件工程2201",
        "values": [
          9.4,
          21.9,
          25,
          21.9,
          21.9
        ]
      }
    ]
  }
}
```

异常见公共表。

学生忽略 term，按本人成绩行关联所有已确认批次，通知不附带分数，分布为空。操作文字沿用录入计数规则，目标为个人成绩页。

```json
{
  "code": "OK",
  "message": "success",
  "data": {
    "items": [
      {
        "id": "batch-3001-11",
        "read": false,
        "title": "CS101 × 计算机2101",
        "courseName": "数据结构",
        "course": "CS101",
        "klass": "计算机2101",
        "focus": "grades",
        "action": "去核对",
        "accent": "accent-primary",
        "text": "成绩已公布",
        "page": "my-grades",
        "params": {
          "semester": "2026-1",
          "course": "CS101"
        }
      }
    ],
    "distributions": []
  }
}
```

#### 批量已读 · `POST /api/desk/read`

按账号和 batch-批次号-版本号去重写入。版本变化产生新键。只校验格式，不验证事件存在。count 为输入长度，重复键也计数。

| 参数名 | 所在位置 | 数据类型 | 是否必填 | 默认值 | 取值范围 | 说明 |
|---|---|---|---|---|---|---|
| 根数组 | Body | string[] | 是 | 无 | 0–500 项 | 每项 batch-[0-9]+-[0-9]+ |

```http
POST /api/desk/read HTTP/1.1
```

```json
[
  "batch-3001-11"
]
```

**HTTP 200**

```json
{
  "code": "OK",
  "message": "success",
  "data": {
    "count": 1
  }
}
```

异常见公共表。

| HTTP 状态码 | 业务错误码 | 触发条件 | 建议处理方式 |
|---|---|---|---|
| 400 | BAD_REQUEST | 超过 500 或空元素、非法键 | 检查键后分批 |

#### 快照比较 · `POST /api/desk/compare?code=CS101&batch=3001`

只读。按输入顺序返回姓名、分数、备注变化或已移除的学号 changed，备注 null 等同空串，不列仅服务端新增者。其余字段复用第 4 节批次详情，members 为成员，unassigned 为未分班名单，changes 为历史。当前工作台冲突恢复实际调用 `8 的 merge，再由用户决定是否保存。

| 参数名 | 所在位置 | 数据类型 | 是否必填 | 默认值 | 取值范围 | 说明 |
|---|---|---|---|---|---|---|
| code | Query | string | 是 | 无 | 任课代码 | 课程定位 |
| batch | Query | long | 是 | 无 | 数字 ID | 不带 id- |
| 根数组 | Body | object[] | 是 | 无 | 可空数组 | 原始快照 |
| [].no | Body | string | 匹配需要 | 无 | 学号 | 按学号索引 |
| [].name | Body | string | 比较需要 | 无 | 姓名 | 原姓名 |
| [].score | Body | integer 或 null | 否 | null | 0–100 或未录 | 保持数字类型 |
| [].remark | Body | string 或 null | 否 | 空串 | 原备注 | 字段按 Map 比较，不逐项校验 |

```http
POST /api/desk/compare?code=CS101&batch=3001 HTTP/1.1
```

```json
[
  {
    "no": "20230101",
    "name": "示例01",
    "score": 87,
    "remark": ""
  }
]
```

**HTTP 200**

```json
{
  "code": "OK",
  "message": "success",
  "data": {
    "course": {
      "code": "CS101",
      "name": "数据结构",
      "teacher": "示例教师"
    },
    "batch": {
      "id": "3001",
      "classId": "1001",
      "semesterId": "2026-1",
      "klass": "计算机2101",
      "status": "draft",
      "version": 7,
      "total": 8,
      "entered": 6,
      "missing": 2,
      "fail": 2,
      "invalid": 0,
      "pct": 75,
      "savedAt": "09-28 15:42",
      "confirmedAt": null,
      "avg": 62,
      "max": 92,
      "min": 0,
      "bands": {
        "fail": 2,
        "60-69": 1,
        "70-79": 1,
        "80-89": 1,
        "90-100": 1
      }
    },
    "grades": [
      {
        "no": "20230101",
        "name": "示例01",
        "score": 88,
        "remark": "",
        "judge": "pass"
      },
      {
        "no": "20230102",
        "name": "示例02",
        "score": 76,
        "remark": "",
        "judge": "pass"
      },
      {
        "no": "20230103",
        "name": "示例03",
        "score": 92,
        "remark": "",
        "judge": "pass"
      },
      {
        "no": "20230104",
        "name": "示例04",
        "score": 55,
        "remark": "",
        "judge": "fail"
      },
      {
        "no": "20230105",
        "name": "示例05",
        "score": null,
        "remark": "",
        "judge": "missing"
      },
      {
        "no": "20230106",
        "name": "示例06",
        "score": 0,
        "remark": "",
        "judge": "fail"
      },
      {
        "no": "20230107",
        "name": "示例07",
        "score": null,
        "remark": "",
        "judge": "missing"
      },
      {
        "no": "20230108",
        "name": "示例08",
        "score": 61,
        "remark": "",
        "judge": "pass"
      }
    ],
    "members": [
      {
        "no": "20230101",
        "name": "示例01",
        "klass": "计算机2101"
      },
      {
        "no": "20230102",
        "name": "示例02",
        "klass": "计算机2101"
      },
      {
        "no": "20230103",
        "name": "示例03",
        "klass": "计算机2101"
      },
      {
        "no": "20230104",
        "name": "示例04",
        "klass": "计算机2101"
      },
      {
        "no": "20230105",
        "name": "示例05",
        "klass": "计算机2101"
      },
      {
        "no": "20230106",
        "name": "示例06",
        "klass": "计算机2101"
      },
      {
        "no": "20230107",
        "name": "示例07",
        "klass": "计算机2101"
      },
      {
        "no": "20230108",
        "name": "示例08",
        "klass": "计算机2101"
      }
    ],
    "unassigned": [],
    "changes": [],
    "changed": [
      "20230101"
    ]
  }
}
```

异常见公共表。

| HTTP 状态码 | 业务错误码 | 触发条件 | 建议处理方式 |
|---|---|---|---|
| 404 | NOT_FOUND | 课程或批次不可见 | 按本人课程重新选择 |

#### 申请列表 · `GET /api/requests`

范围见 9.1。admin 表示当前角色，records 为按创建时间倒序的申请，options 为可选批次。pending_key 用于防重，客户端不生成。

仅公共 Header，无其他参数。

```http
GET /api/requests HTTP/1.1
```

**HTTP 200**

```json
{
  "code": "OK",
  "message": "success",
  "data": {
    "admin": true,
    "records": [
      {
        "id": "00000000-0000-4000-8000-000000000001",
        "kind": "publish",
        "applicant": "T0012",
        "handler": null,
        "batch_id": 3001,
        "batch_ref": "3001",
        "revision": 7,
        "subject": "数据结构",
        "reason": "核对发布",
        "state": "pending",
        "answer": null,
        "created_at": "2026-12-29T01:00:00.000+00:00",
        "handled_at": null,
        "pending_key": "publish:T0012:3001",
        "preview": [
          {
            "student_no": "20230101",
            "score": 88
          }
        ]
      }
    ],
    "options": []
  }
}
```

异常见公共表。

#### 提交申请 · `POST /api/requests`

前置学籍和批次条件见 9.1。返回申请 UUID。

| 参数名 | 所在位置 | 数据类型 | 是否必填 | 默认值 | 取值范围 | 说明 |
|---|---|---|---|---|---|---|
| kind | Body | string | 是 | 无 | suspended、enrolled、review、publish | 申请类型 |
| reason | Body | string | 是 | 无 | 去首尾空白后 1–300 | 理由 |
| batch | Body | string | 后两类是 | 无 | options.id | 目标批次 |

```http
POST /api/requests HTTP/1.1
```

```json
{
  "kind": "publish",
  "reason": "核对发布",
  "batch": "3001"
}
```

**HTTP 200**

```json
{
  "code": "OK",
  "message": "success",
  "data": {
    "id": "00000000-0000-4000-8000-000000000001"
  }
}
```

异常见公共表。

| HTTP 状态码 | 业务错误码 | 触发条件 | 建议处理方式 |
|---|---|---|---|
| 400 | BAD_REQUEST | 类型、说明或学籍不符 | 检查必填项和当前状态 |
| 404 | NOT_FOUND | 批次不可申请 | 刷新选项 |
| 409 | PENDING | 同事项仍待审 | 等待处理 |
| 409 | STALE | 提交时批次变化 | 重新加载 |

#### 审批 · `POST /api/requests/{id}/decision`

仅 pending，按 9.1 分派，返回最终 state。

| 参数名 | 所在位置 | 数据类型 | 是否必填 | 默认值 | 取值范围 | 说明 |
|---|---|---|---|---|---|---|
| id | Path | string | 是 | 无 | 申请 UUID | 列表记录 |
| state | Body | string | 是 | 无 | approved、rejected | 审批决定 |
| answer | Body | string | 是 | 无 | 去首尾空白后 1–300 | 意见 |

```http
POST /api/requests/00000000-0000-4000-8000-000000000001/decision HTTP/1.1
```

```json
{
  "state": "approved",
  "answer": "核对通过"
}
```

**HTTP 200**

```json
{
  "code": "OK",
  "message": "success",
  "data": {
    "state": "approved"
  }
}
```

异常见公共表。

| HTTP 状态码 | 业务错误码 | 触发条件 | 建议处理方式 |
|---|---|---|---|
| 400 | BAD_REQUEST | 意见空或决定无效 | 修正输入 |
| 404 | NOT_FOUND | 申请缺失或复核未指派 | 刷新 |
| 409 | CLOSED | 已处理 | 查看处理结果 |
| 409 | STALE | 版本或任课人改变 | 驳回并重新提交 |

#### 选课和考试列表 · `GET /api/registration`

各数组范围见 9.2。joined_count、removable 是计数。exams 不按当前公布状态过滤。

仅公共 Header，无其他参数。

```http
GET /api/registration HTTP/1.1
```

**HTTP 200**

```json
{
  "code": "OK",
  "message": "success",
  "data": {
    "courses": [
      {
        "bid": "3001",
        "name": "数据结构",
        "class_name": "计算机2101",
        "semester_id": "2026-1",
        "capacity": 20,
        "used_count": 8,
        "joined_count": 1,
        "removable": 0
      }
    ],
    "failures": [
      {
        "bid": "3002",
        "name": "数据库",
        "student_no": "20230101",
        "score": 0,
        "semester_id": "2025-2"
      }
    ],
    "exams": [
      {
        "bid": "3002",
        "name": "数据库",
        "student_no": "20230101",
        "kind": "retake",
        "original_score": 0,
        "result_score": null
      }
    ]
  }
}
```

异常见公共表。

#### 选课和考试操作 · `POST /api/registration/{id}`

角色和参数组合见 9.2，saved 表示本次事务成功。

| 参数名 | 所在位置 | 数据类型 | 是否必填 | 默认值 | 取值范围 | 说明 |
|---|---|---|---|---|---|---|
| id | Path | long | 是 | 无 | bid | 批次 |
| op | Body | string | 是 | 无 | capacity、join、drop、makeup、retake、result | 动作 |
| value | Body | string | capacity、result 是 | 无 | 1–4 位数字 | 容量或 0–100 成绩 |
| no | Body | string | result 是 | 无 | 报名学号 | 学生 |
| kind | Body | string | result 是 | 无 | makeup、retake | 考试类别 |

```http
POST /api/registration/3001 HTTP/1.1
```

```json
{
  "op": "capacity",
  "value": "20"
}
```

**HTTP 200**

```json
{
  "code": "OK",
  "message": "success",
  "data": {
    "saved": true
  }
}
```

异常见公共表。

| HTTP 状态码 | 业务错误码 | 触发条件 | 建议处理方式 |
|---|---|---|---|
| 400 | BAD_REQUEST | 已公布选退、非本人选修、已有分或备注、考试重复或参数错误 | 核对状态和动作 |
| 404 | NOT_FOUND | 批次缺失或非任课人设置 | 重选 |
| 409 | UNAVAILABLE | 非本班在读、重复或无名额 | 刷新容量和名单 |

#### 教学分析 · `GET /api/insights`

统计见 9.3。按有效成绩行等权，两个异常同时成立优先全班同分。已有帮扶但成绩提高仍可见，撤销公布后暂不可见。

仅公共 Header，无其他参数。

```http
GET /api/insights HTTP/1.1
```

**HTTP 200**

```json
{
  "code": "OK",
  "message": "success",
  "data": {
    "terms": [
      {
        "semester_id": "2026-1",
        "total": 3,
        "mean_score": 60.0,
        "failed": 0
      }
    ],
    "anomalies": [
      {
        "semester_id": "2026-1",
        "name": "数据结构",
        "class_name": "计算机2101",
        "total": 3,
        "reason": "全班同分"
      }
    ],
    "cases": []
  }
}
```

异常见公共表。

学生低分示例

```json
{
  "code": "OK",
  "message": "success",
  "data": {
    "terms": [
      {
        "semester_id": "2026-1",
        "total": 1,
        "mean_score": 0,
        "failed": 1
      }
    ],
    "anomalies": [],
    "cases": [
      {
        "gid": "6001",
        "bid": "3001",
        "code": "CS101",
        "class_name": "计算机2101",
        "student_name": "示例学生",
        "assessment": {
          "termCount": 1, "total": 1, "failed": 1,
          "average": 0, "trendSlope": 0, "failRate": 1,
          "risk": 100, "level": "high",
          "basis": "规则统计模型：均分+不及格率+线性下滑趋势，待试点校验"
        },
        "exams": [{"kind":"makeup","original_score":0,"result_score":null}],
        "semester_id": "2026-1",
        "name": "数据结构",
        "student_no": "20230101",
        "score": 0,
        "plan_text": null,
        "feedback": null,
        "outcome": null
      }
    ]
  }
}
```

#### 帮扶跟进 · `POST /api/insights/{id}`

按 9.3 单向推进，saved 表示已写入。

| 参数名 | 所在位置 | 数据类型 | 是否必填 | 默认值 | 取值范围 | 说明 |
|---|---|---|---|---|---|---|
| id | Path | long | 是 | 无 | gid | 成绩行 |
| action | Body | string | 是 | 无 | plan、reply、close | 动作 |
| note | Body | string | 是 | 无 | 去首尾空白后 1–300 | 方案、反馈或结果 |

```http
POST /api/insights/6001 HTTP/1.1
```

```json
{
  "action": "plan",
  "note": "每周答疑"
}
```

**HTTP 200**

```json
{
  "code": "OK",
  "message": "success",
  "data": {
    "saved": true
  }
}
```

异常见公共表。

| HTTP 状态码 | 业务错误码 | 触发条件 | 建议处理方式 |
|---|---|---|---|
| 400 | BAD_REQUEST | 动作、说明无效或未触发预警 | 检查输入 |
| 404 | NOT_FOUND | 成绩不可见 | 重查列表 |
| 409 | EXISTS | 方案已存在 | 查看方案 |
| 409 | STATE | 无方案、未反馈或重复推进 | 刷新进度 |


### 9.5 状态与追溯

```mermaid
flowchart LR
  A[提交] --> P[pending]
  P -->|驳回| R[rejected]
  P -->|批准| Y[approved]
  P -->|版本过期 STALE| P
  Y --> S[休复学生效]
  Y --> B[发布审核通过等待教师确认]
  Y --> C[复核通过整批撤回]
```

```mermaid
flowchart LR
  A[confirmed 学生可见] -->|申请中心复核通过| B[draft 整批隐藏]
  B --> C[教师核对新版本]
  C -->|曾经送审| D[当前版本重新送审]
  D -->|独立批准| E[教师确认]
  C -->|从未送审| E
  E -->|校验通过| A
```

申请中心 review 的状态止于 approved 或 rejected。`/api/student/reviews` 是另一条 FR-23 流程，重新确认后的完成状态不能套用到 t_request。

```mermaid
flowchart LR
  A[已公布低分] -->|教师 plan| B[待反馈]
  B -->|本人 reply| C[待结案]
  C -->|教师 close| D[已结案]
  B -->|直接 close 返回 STATE| B
```

下表适用于同前缀的读写操作。公共数据来自 t_batch、t_course、t_grade，专表见[数据库设计](database.md)。测试默认在 ApiIntegrationTest。

| 需求与故事 | 实现与专表 | 前端入口 | 测试方法 |
|---|---|---|---|
| FR-22 / US-12 | DeskController.desk、read，JdbcTemplate，t_seen | services/desk.js、notifications.js | deskReadIsPersistent、notificationLimitsAndAccountIsolation、ConcurrencyTest.invalidReadBatchRollsBack |
| FR-14 / US-05、US-06 | DeskController.compare、merge，BatchService.detail | WorkspacePage.vue 使用 merge，compare 为兼容接口 | compareChangedRoster、serverAuthoritativeMergeAndBackendNotificationRead |
| FR-24、FR-25 / US-15 | RequestController.list、submit、decide，ClassService、BatchService，t_request、t_student | BusinessCenter.vue | requestLifecycle、applicationValidationAndResume、submittedBatchRequiresApproval、independentApprovalAndStudentReview、ConcurrencyTest.onlyOneDecisionClosesReview |
| FR-26、FR-27 / US-16 | RegistrationController.list、change，JdbcTemplate、GradeMapper，t_offering、t_exam、t_elective、t_student | RegistrationPanel.vue | selectionAndMakeup、ConcurrencyTest.lastSeatGoesToOnlyOneStudent |
| FR-28、FR-29 / US-17 | InsightsController.insights、follow，JdbcTemplate，t_support | InsightsPanel.vue | supportNeedsFeedbackAndIsScopedToStudent |

### 9.6 全量路由索引

依据 Spring MVC 注册映射及 MockMvc 结果。括号内只列本轮接口覆盖报告实际观察到的 HTTP 状态，不代表全部可能错误。

| 方法与路径 | 观察状态 |
|---|---|
| `DELETE /api/classes/{name}` | 200 |
| `DELETE /api/courses/{code}` | 200, 403, 409 |
| `DELETE /api/courses/{code}/batches/{klass}` | 200, 403, 409 |
| `DELETE /api/courses/{code}/batches/{klass}/members/{no}` | 200, 403 |
| `GET /api/algo/risk` | 200 |
| `GET /api/algo/stats` | 200, 403 |
| `GET /api/auth/me` | 200, 401 |
| `GET /api/changes` | 200, 404 |
| `GET /api/changes/page` | 200, 403 |
| `GET /api/classes` | 200 |
| `GET /api/classes/{name}/students` | 200, 404 |
| `GET /api/courses` | 200, 401, 403 |
| `GET /api/courses/{code}` | 200, 404 |
| `GET /api/courses/{code}/batches/{klass}` | 200, 404 |
| `GET /api/courses/{code}/batches/{klass}/grades.csv` | 200, 403 |
| `GET /api/courses/{code}/stats` | 200, 403, 404 |
| `GET /api/desk` | 200, 401 |
| `GET /api/health` | 200 |
| `GET /api/insights` | 200, 401 |
| `GET /api/metrics` | 200, 403 |
| `GET /api/registration` | 200 |
| `GET /api/requests` | 200 |
| `GET /api/semesters` | 200 |
| `GET /api/status-changes` | 200, 403 |
| `GET /api/student/grades` | 200, 403 |
| `GET /api/student/reviews` | 200 |
| `GET /api/student/transcript.csv` | 200, 401, 403 |
| `GET /api/students/unassigned` | 200, 403 |
| `GET /api/teacher/bootstrap` | 200 |
| `GET /api/teacher/overview` | 200, 403 |
| `GET /api/teacher/reviews` | 200, 403 |
| `PATCH /api/classes/{name}` | 200 |
| `PATCH /api/courses/{code}` | 200, 400, 403 |
| `PATCH /api/students/{no}` | 200 |
| `PATCH /api/students/{no}/enrollment` | 200, 400, 403 |
| `POST /api/admin/users/{username}/reset-password` | 200, 403 |
| `POST /api/admin/users/{username}/unlock` | 200, 403 |
| `POST /api/algo/cell-merge` | 200, 403 |
| `POST /api/algo/csv-analyze` | 200 |
| `POST /api/algo/schedule` | 200, 403 |
| `POST /api/auth/login` | 200, 400, 401, 429 |
| `POST /api/auth/logout` | 200 |
| `POST /api/auth/password` | 200, 400, 429 |
| `POST /api/classes` | 201, 403, 409 |
| `POST /api/classes/{name}/students` | 201 |
| `POST /api/courses` | 201 |
| `POST /api/courses/{code}/batches` | 201, 404, 409 |
| `POST /api/courses/{code}/batches/{klass}/confirm` | 200, 400, 409 |
| `POST /api/courses/{code}/batches/{klass}/grades/import` | 200, 400, 403, 409 |
| `POST /api/courses/{code}/batches/{klass}/grades/preview` | 200, 400 |
| `POST /api/courses/{code}/batches/{klass}/members` | 200, 403 |
| `POST /api/courses/{code}/batches/{klass}/reopen` | 200, 400, 409 |
| `POST /api/desk/compare` | 200, 403 |
| `POST /api/desk/merge` | 200, 403 |
| `POST /api/desk/read` | 200, 400 |
| `POST /api/insights/{id}` | 200, 404, 409 |
| `POST /api/registration/{id}` | 200, 400, 409 |
| `POST /api/requests` | 200, 400, 409 |
| `POST /api/requests/{id}/decision` | 200, 400, 403, 409 |
| `POST /api/student/reviews` | 200, 409 |
| `POST /api/students/{no}/transfer` | 200 |
| `POST /api/teacher/reviews/{id}/approve` | 200 |
| `POST /api/teacher/reviews/{id}/reject` | 200 |
| `PUT /api/courses/{code}/batches/{klass}/grades` | 200, 400, 403, 409 |

## 10. 版本记录

| 版本 | 日期 | 变更 |
|---|---|---|
| v1.0 | 2026-11-16 | 首版：登录、班级、课程、批次成绩、学生成绩全量接口 |
| v1.1 | 2026-12-10 | 学籍档案字段（入学年份/专业/状态）与学籍异动流水；新增 `PATCH /students/{no}/enrollment`、`GET /status-changes` |
| v1.2 | 2026-12-16 | 成绩录入备注、CSV 导入导出、学生成绩复核预览与并发恢复；登录返回 `mustChangePassword`，统一版本基线 |
| v1.3 | 2026-12-21 | 学生成绩复核申请闭环（提交/核准/驳回/重新确认完成）与审计；`GET /api/metrics` 运行指标；未知账号限流改为共享表；学生成绩行补充 `batchId` / `klass` |
| v1.4 | 2026-12-23 | 新增 `/api/algo/*` 五个只读算法能力接口（单元格 CRDT 合并、统计排名升级、CSV 智能建议、学业风险、约束求解），见 [algorithms.md](algorithms.md) |
| v1.5 | 2026-12-23 | 新增 `POST /api/desk/merge` 服务端权威三方合并决策（`ThreeWayMerge`）；通知与已读统一到 `/api/desk` + `t_seen`，前端移除 localStorage 已读 |
| v1.6 | 2026-12-23 | 补录业务中心三组接口：`/api/requests`（申请审批）、`/api/registration`（选课与考试）、`/api/insights`（分析与帮扶）；新增错误码 `STALE`/`PENDING`/`CLOSED`/`UNAVAILABLE`/`EXISTS`/`STATE` 与对应业务规则。接口实现随 1.5.0 交付，本次仅补文档 |
| v1.7 | 2026-12-29 | 补齐十条接口的角色、示例、状态图与 64 条路由索引，修正退课展示条件。软件仍为 1.5.0 |
| v1.8 | 2026-12-30 | 扩展 GET /api/insights 的 cases 字段，关联个人风险依据和补考重修快照。未新增路由 |

> 2026-12-16 文档勘误：更正「不做防爆破」「只提示不拦截」「初始口令 123456」等与当前实现不符的旧表述，补充 `PASSWORD_CHANGE_REQUIRED` 错误码。接口路径与请求响应结构未变化，版本号保持 v1.2。

> 2026-12-27 文档补录：补齐 `GET /api/health`、`GET /api/teacher/bootstrap`、`POST /api/desk/compare` 与 500 `INTERNAL_ERROR` / 503 `SERVICE_UNAVAILABLE`，使契约覆盖 [api-test-report.md](api-test-report.md) 的全部 64 条实测路由；接口实现未变化，版本号保持 v1.6。

# 学绩台数据库设计

| 项目 | 内容 |
|---|---|
| 文档版本 | v1.0 |
| 更新时间 | 2026-12-16 |
| 权威来源 | `src/main/resources/schema-h2.sql`、`db/mysql/01-schema.sql`（字段以脚本为准） |
| 相关文档 | [architecture.md](architecture.md)、[deployment.md](deployment.md) |

## 1. 通用约定

- 库：H2 文件库 `./data/xuejitai`（`MODE=MySQL`）或 MySQL 库 `xuejitai`（utf8mb4）。两套脚本表结构同构。
- 主键：`id BIGINT`，由 MyBatis-Plus `assign_id`（雪花算法）生成，不依赖数据库自增。
- 表之间**不建外键**，引用关系由服务层保证；因此删除操作都是显式业务规则（如删除班级不级联删学生与批次）。
- 时间字段以字符串存储（`VARCHAR`，格式 `yyyy-MM-dd HH:mm` 或 ISO-8601 锁定截止时间），由服务端生成，前端只展示。
- 审计表 `t_change`、`t_status_change` 只增不改，没有更新/删除接口。
- 冗余快照字段：`t_grade.student_name`、`t_batch.class_name`、`t_student.former_class`。姓名在改学生姓名时同步更新，并由 `NameReconciler` 在非生产档启动时兜底校正。

## 2. 表结构

### 2.1 账号 `t_user`

| 字段 | 类型 | 说明 |
|---|---|---|
| `id` | BIGINT PK | 雪花主键 |
| `username` | VARCHAR(32) UK | 登录名：教师工号 / 学生学号，统一小写比较 |
| `password` | VARCHAR(160) | `pbkdf2$迭代次数$盐$哈希`；旧库明文在登录成功后自动升级 |
| `role` | VARCHAR(16) | `teacher` / `student` / `admin`（admin 由数据库维护者手工授予） |
| `display_name` | VARCHAR(50) | 显示名 |
| `status` | VARCHAR(16) | `active` / `disabled` |
| `token_version` | INT | 退出登录、改口令、管理员重置口令时 +1，旧 token 立即失效 |
| `must_change_password` | INT | 1 = 仍在使用初始口令，除会话/改密/注销外接口返回 403 `PASSWORD_CHANGE_REQUIRED` |
| `failed_attempts` | INT | 连续登录失败次数（持久化，重启不清零） |
| `locked_until` | VARCHAR(30) | 锁定截止时间（ISO-8601），可为空 |

索引：`uk_user_username(username)`。

### 2.2 班级 `t_class`

| 字段 | 类型 | 说明 |
|---|---|---|
| `id` | BIGINT PK | |
| `name` | VARCHAR(50) | 班级名；删除（归档）后可重建同名班 |
| `archived_key` | BIGINT | 归档标识，在用班级为 0；归档时写入非 0 值以释放唯一约束 |
| `tone` | VARCHAR(16) | 前端色板标识 |
| `owner_no` | VARCHAR(32) | 归属教师工号；为空表示未分配 |

索引：`uk_class_active_name(name, archived_key)`。

### 2.3 学生 `t_student`

| 字段 | 类型 | 说明 |
|---|---|---|
| `id` | BIGINT PK | |
| `student_no` | VARCHAR(20) UK | 学号，同时是登录名 |
| `name` | VARCHAR(50) | 姓名 |
| `class_id` | BIGINT NULL | 当前归属班级；NULL = 无班级归属（删除班级或未分班） |
| `former_class` | VARCHAR(50) | 原班级名称快照 |
| `enroll_year` | VARCHAR(4) | 入学年份 |
| `major` | VARCHAR(50) | 专业 |
| `status` | VARCHAR(16) | 学籍状态：`enrolled` 在读 / `suspended` 休学 / `withdrawn` 退学 / `graduated` 毕业 |
| `status_updated_at` | VARCHAR(30) | 最近一次学籍状态变更时间 |
| `owner_no` | VARCHAR(32) | 归属教师工号 |

索引：`uk_student_no(student_no)`、`idx_student_class(class_id)`。

### 2.4 课程 `t_course`

| 字段 | 类型 | 说明 |
|---|---|---|
| `id` | BIGINT PK | |
| `code` | VARCHAR(16) UK | 课程代码，不可修改 |
| `name` | VARCHAR(80) | 课程名称，可改 |
| `tone` | VARCHAR(16) | 前端色板标识 |
| `teacher_no` | VARCHAR(20) | 任课教师工号 |
| `credits` | INT | 学分，默认 2 |

索引：`uk_course_code(code)`。

### 2.5 批次 `t_batch`（业务核心：课程 × 班级 × 学期）

| 字段 | 类型 | 说明 |
|---|---|---|
| `id` | BIGINT PK | 路径段 `id-{批次ID}` 用以定位归档班级的历史批次 |
| `course_id` | BIGINT | 所属课程 |
| `class_id` | BIGINT | 所属班级 ID（班级归档后仍保留原 ID） |
| `semester_id` | VARCHAR(16) | 学期 ID，如 `2026-1` |
| `class_name` | VARCHAR(50) | 班级名称快照，用于展示 |
| `status` | VARCHAR(16) | `draft` 草稿 / `confirmed` 已确认公布 / `empty` 暂无成员 |
| `version` | INT | 乐观锁版本；任何写入成功 +1 |
| `saved_at` | VARCHAR(20) | 最近一次阶段性保存时间 |
| `confirmed_at` | VARCHAR(30) | 最终确认时间；退回草稿时清空 |

索引：`uk_batch_course_class_term(course_id, class_id, semester_id)`、`idx_batch_course(course_id)`。

### 2.6 成绩 `t_grade`

| 字段 | 类型 | 说明 |
|---|---|---|
| `id` | BIGINT PK | |
| `batch_id` | BIGINT | 所属批次 |
| `student_no` | VARCHAR(20) | 学号 |
| `student_name` | VARCHAR(50) | 姓名快照（改学生姓名时同步） |
| `score` | INT NULL | **NULL = 未录入**；0 是合法成绩且计入不及格 |
| `remark` | VARCHAR(200) | 教师备注（1.2 新增，旧库需迁移 `03-grade-remark.sql`） |

索引：`uk_grade_batch_student(batch_id, student_no)`。

### 2.7 变更记录 `t_change`

| 字段 | 类型 | 说明 |
|---|---|---|
| `id` | BIGINT PK | |
| `course_code` | VARCHAR(16) | 关联课程代码，账号类事件可为空 |
| `course_owner` | VARCHAR(32) | 课程归属教师工号，用于教师端审计隔离 |
| `target` | VARCHAR(120) | 操作对象，如 `CS101 × 计算机2101` |
| `change_text` | VARCHAR(160) | 变更描述 |
| `from_value` / `to_value` | VARCHAR(120) | 变更前后值 |
| `reason` | VARCHAR(240) | 原因 |
| `tone` | VARCHAR(16) | 前端色值标识 |
| `kind` | VARCHAR(16) | 类型：`score` 改分 / `batch` 批次与成员 / `auth` 账号 |
| `operator` | VARCHAR(50) | 操作人显示名 |
| `created_at` | VARCHAR(30) | 发生时间 |

索引：`idx_change_course(course_code)`。只增不改。

### 2.8 学籍异动 `t_status_change`

| 字段 | 类型 | 说明 |
|---|---|---|
| `id` | BIGINT PK | |
| `student_no` | VARCHAR(20) | 学号 |
| `student_name` | VARCHAR(50) | 姓名快照 |
| `change_type` | VARCHAR(16) | `enroll` 入学注册 / `profile` 档案更正 / `major` 专业调整 / `status` 学籍状态 / `transfer` 转班 / `class` 班级归属 |
| `from_value` / `to_value` | VARCHAR(50) | 变更前后值 |
| `reason` | VARCHAR(240) | 原因 |
| `operator` | VARCHAR(50) | 操作人 |
| `created_at` | VARCHAR(30) | 发生时间 |

索引：`idx_status_change_student(student_no, created_at)`、`idx_status_change_time(created_at)`。只增不改。

### 2.9 学期 `t_semester`

| 字段 | 类型 | 说明 |
|---|---|---|
| `id` | VARCHAR(16) PK | 如 `2026-1` |
| `label` | VARCHAR(60) | 展示名，如 `2026-2027 学年 第一学期` |
| `academic_year` | VARCHAR(16) | 学年（`year` 是 MySQL 保留字，故用该列名） |
| `term` | VARCHAR(16) | 学期 |
| `is_current` | INT | 1 = 当前学期 |

### 2.10 学生选课成绩 `t_student_course`

历史学期与共同课的成绩快照；当前学期若命中本系统批次，以批次成员关系与批次状态为准。

| 字段 | 类型 | 说明 |
|---|---|---|
| `id` | BIGINT PK | |
| `student_no` | VARCHAR(20) | 学号 |
| `semester_id` | VARCHAR(16) | 学期 |
| `course_code` | VARCHAR(16) | 课程代码 |
| `course_name` | VARCHAR(80) | 课程名称 |
| `teacher_name` | VARCHAR(50) | 任课教师 |
| `status` | VARCHAR(16) | `published` / `pending` |
| `score` | INT NULL | 成绩 |

索引：`idx_sc_student_semester(student_no, semester_id)`。

### 2.11 未知账号限流 `t_login_attempt`

| 字段 | 类型 | 说明 |
|---|---|---|
| `username` | VARCHAR(64) PK | 小写登录名；不存在的账号也在此表计数 |
| `failed_attempts` | INT | 连续失败次数，原子递增 |
| `locked_until` | VARCHAR(30) | 锁定截止时间（ISO-8601），可为空 |
| `updated_at` | VARCHAR(30) | 最近更新时间 |

已存在账号的失败计数仍写在 `t_user.failed_attempts / locked_until`；两处都用原子递增 SQL，多实例共享同一份状态。

### 2.12 成绩复核申请 `t_grade_review`

| 字段 | 类型 | 说明 |
|---|---|---|
| `id` | BIGINT PK | 雪花主键 |
| `student_no` / `student_name` | VARCHAR(20/50) | 申请人学号与姓名快照 |
| `course_code` / `course_name` | VARCHAR(16/80) | 课程代码与名称快照 |
| `batch_id` / `klass_name` / `semester_id` | BIGINT / VARCHAR(50) / VARCHAR(16) | 关联批次与班级、学期快照 |
| `score_before` | INT | 申请时已公布成绩 |
| `reason` | VARCHAR(300) | 申请理由（5–300 字） |
| `status` | VARCHAR(16) | `pending` / `approved` / `rejected` / `completed` |
| `new_score` | INT | 教师核准后的成绩 |
| `reply` / `handler` / `handled_at` | VARCHAR(300) / VARCHAR(50) / VARCHAR(30) | 教师回复、处理人、处理时间 |
| `created_at` | VARCHAR(30) | 申请时间 |

索引：`idx_review_student(student_no, created_at)`、`idx_review_course(course_code, status)`、`idx_review_batch(batch_id, status)`。
状态流转与审计见 [grade-review-flow.md](grade-review-flow.md)。

## 3. 逻辑关系

```
t_user(username) ──1:N── t_student(student_no)          （学号即登录名）
t_class(id) ──1:N── t_student(class_id)                  （按班级归属）
t_class(id) ──1:N── t_batch(class_id)                    （班级归档后批次仍保留原 class_id）
t_course(id) ──1:N── t_batch(course_id)
t_course(teacher_no) ──1:N── t_user(username)            （任课教师）
t_batch(id) ──1:N── t_grade(batch_id)
t_student(student_no) ──1:N── t_grade(student_no)        （按批次成员关系，非当前班）
t_student(student_no) ──1:N── t_status_change(student_no)（学籍轨迹，按时间倒序）
t_course(code) ──1:N── t_change(course_code)             （审计，按课程归属隔离）
t_semester(id) ──1:N── t_batch(semester_id) / t_student_course(semester_id)
```

关键业务口径：

- 学生与课程的可见关系来自**批次成员（t_grade 行）**，不是当前班级。转班不迁移成绩。
- 班级归档（删除）时：`t_student.class_id` 置空、`t_batch` 保留原 `class_id` 与 `class_name`、成绩不动。
- 同一课程、班级、学期只有一个批次（唯一索引保证）。

## 4. 迁移与初始化脚本

| 场景 | 脚本 | 说明 |
|---|---|---|
| H2 新库（默认档启动） | `src/main/resources/schema-h2.sql` | 应用启动自动执行，幂等；含 `ALTER ... ADD COLUMN IF NOT EXISTS` 兼容旧数据文件 |
| H2 种子 | `src/main/resources/data-h2.sql` | 仅 `t_user` 为空时由 `SeedInitializer` 导入一次；删除 `data/` 即可复位 |
| MySQL 全新初始化 | `db/mysql/01-schema.sql` → `02-seed.sql` | **01 会 DROP 重建全部表**，只用于全新库 |
| MySQL 1.0/1.1 旧库升 1.2 | `db/mysql/03-grade-remark.sql` → `db/mysql/04-upgrade-1.2.sql` | 仅补缺失列、可重复执行；新增列默认 `owner_no=''`、`credits=2`，需复核归属与学分 |
| MySQL 1.2 旧库升 1.3 | `db/mysql/05-upgrade-login-attempt.sql` → `db/mysql/06-upgrade-grade-review.sql` | 补建未知账号限流表与成绩复核申请表；可重复执行，先备份 |
| 旧库批次缺少学期 | `tools/BatchTermMigration.java` | 按批次生成待确认清单并人工填写学期映射，见 [deployment.md](deployment.md) |
| 种子生成 | `tools/gen-seed.py` | 同一数据源生成 H2 与 MySQL 两份种子 |

注意事项：

- 已有 MySQL 库**禁止**重跑 `01-schema.sql`。
- `03` 只补 `t_grade.remark`；已存在但类型不符的列需单独评估。
- MySQL 的 DDL 会自动提交，整库恢复依赖升级前制作的备份；升级前先在副本演练。
- H2 启动时 `WRITE_DELAY=0`，每次提交立即落盘；`.gitignore` 已忽略根目录 `/data/`。
- H2 与 MySQL 的字段类型不完全等价（如 `VARCHAR` 长度以脚本为准），以两套脚本为准并保持同构。

## 5. 数据安全要求

- 生产库初始化数据必须来自学校批准的名单，**演示种子只用于隔离验收库**。
- 应用连接账号只授予目标库 `SELECT`、`INSERT`、`UPDATE`、`DELETE`，不授予 `DDL`；初始化与迁移由维护账号单独执行。
- 生产启动（`prod`）不执行初始化 SQL、演示种子或姓名批量校正。
- 备份：H2 备份 `data/` 目录；MySQL 用 `mysqldump` 或实例备份，恢复应以预先制作的备份为准。

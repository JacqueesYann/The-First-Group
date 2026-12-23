-- 学绩台 · H2 schema（MySQL 兼容模式）
-- 兼容已有表，先补列并建立新索引，再移除旧版唯一索引。
-- 与 db/mysql/01-schema.sql 保持同构，字段含义见 docs/api-contract.md。

CREATE TABLE IF NOT EXISTS t_user (
  id           BIGINT       NOT NULL PRIMARY KEY,
  username     VARCHAR(32)  NOT NULL,
  password     VARCHAR(64)  NOT NULL,
  role         VARCHAR(16)  NOT NULL,
  display_name VARCHAR(50)  NOT NULL,
  status       VARCHAR(16)  NOT NULL DEFAULT 'active'
);
CREATE UNIQUE INDEX IF NOT EXISTS uk_user_username ON t_user (username);
-- 口令改为 PBKDF2 哈希存储（约 80 字符），旧库列宽 64 需要放宽；重复执行无副作用
ALTER TABLE t_user ALTER COLUMN password VARCHAR(160) NOT NULL;
-- token 版本：退出登录 / 修改口令时 +1，签发时写进 token，校验时不一致即失效
ALTER TABLE t_user ADD COLUMN IF NOT EXISTS token_version INT NOT NULL DEFAULT 0;
ALTER TABLE t_user ADD COLUMN IF NOT EXISTS failed_attempts INT NOT NULL DEFAULT 0;
ALTER TABLE t_user ADD COLUMN IF NOT EXISTS locked_until VARCHAR(30);
-- 1 = 仍是系统分配的初始口令，登录响应里提示尽快修改
ALTER TABLE t_user ADD COLUMN IF NOT EXISTS must_change_password INT NOT NULL DEFAULT 0;

-- 不存在的登录名的失败计数；已存在账号仍用 t_user 上的列。多实例共享同一份状态。
CREATE TABLE IF NOT EXISTS t_login_attempt (
  username       VARCHAR(64)  NOT NULL PRIMARY KEY,
  failed_attempts INT         NOT NULL DEFAULT 0,
  locked_until   VARCHAR(30),
  updated_at     VARCHAR(30)  NOT NULL
);

CREATE TABLE IF NOT EXISTS t_class (
  id   BIGINT      NOT NULL PRIMARY KEY,
  name VARCHAR(50) NOT NULL,
  archived_key BIGINT NOT NULL DEFAULT 0,
  tone VARCHAR(16) NOT NULL,
  owner_no VARCHAR(32) NOT NULL DEFAULT ''
);
ALTER TABLE t_class ADD COLUMN IF NOT EXISTS owner_no VARCHAR(32) NOT NULL DEFAULT '';
ALTER TABLE t_class ADD COLUMN IF NOT EXISTS archived_key BIGINT NOT NULL DEFAULT 0;
CREATE UNIQUE INDEX IF NOT EXISTS uk_class_active_name ON t_class (name, archived_key);
DROP INDEX IF EXISTS uk_class_name;

CREATE TABLE IF NOT EXISTS t_student (
  id           BIGINT      NOT NULL PRIMARY KEY,
  student_no   VARCHAR(20) NOT NULL,
  name         VARCHAR(50) NOT NULL,
  class_id     BIGINT,
  former_class VARCHAR(50),
  owner_no     VARCHAR(32) NOT NULL DEFAULT ''
);
ALTER TABLE t_student ADD COLUMN IF NOT EXISTS owner_no VARCHAR(32) NOT NULL DEFAULT '';
CREATE UNIQUE INDEX IF NOT EXISTS uk_student_no ON t_student (student_no);
CREATE INDEX IF NOT EXISTS idx_student_class ON t_student (class_id);

-- 学籍字段：老库文件用 ALTER 幂等补列，新库由上面的 CREATE 兜底
ALTER TABLE t_student ADD COLUMN IF NOT EXISTS enroll_year VARCHAR(4);
ALTER TABLE t_student ADD COLUMN IF NOT EXISTS major VARCHAR(50);
ALTER TABLE t_student ADD COLUMN IF NOT EXISTS status VARCHAR(16) NOT NULL DEFAULT 'enrolled';
ALTER TABLE t_student ADD COLUMN IF NOT EXISTS status_updated_at VARCHAR(30);

CREATE TABLE IF NOT EXISTS t_course (
  id         BIGINT      NOT NULL PRIMARY KEY,
  code       VARCHAR(16) NOT NULL,
  name       VARCHAR(80) NOT NULL,
  tone       VARCHAR(16) NOT NULL,
  teacher_no VARCHAR(20) NOT NULL,
  credits    INT NOT NULL DEFAULT 2
);
ALTER TABLE t_course ADD COLUMN IF NOT EXISTS credits INT NOT NULL DEFAULT 2;
CREATE UNIQUE INDEX IF NOT EXISTS uk_course_code ON t_course (code);

-- 批次 = 课程 × 班级；class_id 可为空（班级被删除后仍保留批次与成绩）
CREATE TABLE IF NOT EXISTS t_batch (
  id           BIGINT      NOT NULL PRIMARY KEY,
  course_id    BIGINT      NOT NULL,
  class_id     BIGINT      NOT NULL,
  semester_id  VARCHAR(16) NOT NULL,
  class_name   VARCHAR(50) NOT NULL,
  status       VARCHAR(16) NOT NULL,
  version      INT         NOT NULL DEFAULT 0,
  saved_at     VARCHAR(20),
  confirmed_at VARCHAR(30)
);
CREATE INDEX IF NOT EXISTS idx_batch_course ON t_batch (course_id);

-- 成绩：score 为 NULL 表示「未录入」，0 是合法成绩
CREATE TABLE IF NOT EXISTS t_grade (
  id           BIGINT      NOT NULL PRIMARY KEY,
  batch_id     BIGINT      NOT NULL,
  student_no   VARCHAR(20) NOT NULL,
  student_name VARCHAR(50) NOT NULL,
  score        INT,
  remark       VARCHAR(200)
);
ALTER TABLE t_grade ADD COLUMN IF NOT EXISTS remark VARCHAR(200);
CREATE UNIQUE INDEX IF NOT EXISTS uk_grade_batch_student ON t_grade (batch_id, student_no);

-- 变更记录：只增不改
-- 学生成绩复核申请：pending → approved / rejected；approved 在批次重新确认后 → completed
CREATE TABLE IF NOT EXISTS t_grade_review (
  id            BIGINT       NOT NULL PRIMARY KEY,
  student_no    VARCHAR(20)  NOT NULL,
  student_name  VARCHAR(50)  NOT NULL,
  course_code   VARCHAR(16)  NOT NULL,
  course_name   VARCHAR(80)  NOT NULL,
  batch_id      BIGINT       NOT NULL,
  klass_name    VARCHAR(50)  NOT NULL,
  semester_id   VARCHAR(16)  NOT NULL,
  score_before  INT,
  reason        VARCHAR(300) NOT NULL,
  status        VARCHAR(16)  NOT NULL,
  new_score     INT,
  reply         VARCHAR(300),
  handler       VARCHAR(50),
  created_at    VARCHAR(30)  NOT NULL,
  handled_at    VARCHAR(30)
);
CREATE INDEX IF NOT EXISTS idx_review_student ON t_grade_review(student_no, created_at);
CREATE INDEX IF NOT EXISTS idx_review_course ON t_grade_review(course_code, status);
CREATE INDEX IF NOT EXISTS idx_review_batch ON t_grade_review(batch_id, status);

CREATE TABLE IF NOT EXISTS t_change (
  id          BIGINT       NOT NULL PRIMARY KEY,
  course_code VARCHAR(16),
  course_owner VARCHAR(32),
  target      VARCHAR(120) NOT NULL,
  change_text VARCHAR(160) NOT NULL,
  from_value  VARCHAR(120),
  to_value    VARCHAR(120),
  reason      VARCHAR(240),
  tone        VARCHAR(16),
  kind        VARCHAR(16),
  operator    VARCHAR(50),
  created_at  VARCHAR(30)  NOT NULL
);
ALTER TABLE t_change ADD COLUMN IF NOT EXISTS course_owner VARCHAR(32);
CREATE INDEX IF NOT EXISTS idx_change_course ON t_change (course_code);

-- 学籍异动记录：只增不改，与 t_change 并行；t_change 负责全局动态，本表负责按学生追溯
CREATE TABLE IF NOT EXISTS t_status_change (
  id           BIGINT      NOT NULL PRIMARY KEY,
  student_no   VARCHAR(20) NOT NULL,
  student_name VARCHAR(50) NOT NULL,
  change_type  VARCHAR(16) NOT NULL,
  from_value   VARCHAR(50),
  to_value     VARCHAR(50),
  reason       VARCHAR(240),
  operator     VARCHAR(50),
  created_at   VARCHAR(30) NOT NULL
);
CREATE INDEX IF NOT EXISTS idx_status_change_student ON t_status_change (student_no, created_at);
CREATE INDEX IF NOT EXISTS idx_status_change_time ON t_status_change (created_at);

CREATE TABLE IF NOT EXISTS t_semester (
  id            VARCHAR(16) NOT NULL PRIMARY KEY,
  label         VARCHAR(60) NOT NULL,
  academic_year VARCHAR(16) NOT NULL,
  term          VARCHAR(16) NOT NULL,
  is_current INT         NOT NULL DEFAULT 0
);

-- 旧版批次只对应当前学期。没有唯一当前学期时停止升级，避免猜测历史归属。
ALTER TABLE t_batch ADD COLUMN IF NOT EXISTS semester_id VARCHAR(16);
UPDATE t_batch SET semester_id = (SELECT id FROM t_semester WHERE is_current = 1)
WHERE semester_id IS NULL;
ALTER TABLE t_batch ALTER COLUMN semester_id SET NOT NULL;
CREATE UNIQUE INDEX IF NOT EXISTS uk_batch_course_class_term ON t_batch (course_id, class_id, semester_id);
DROP INDEX IF EXISTS uk_batch_course_class;

-- 学生选课成绩（含历史学期与共同课）；当前学期若命中本系统课程，以批次状态为准
CREATE TABLE IF NOT EXISTS t_student_course (
  id           BIGINT      NOT NULL PRIMARY KEY,
  student_no   VARCHAR(20) NOT NULL,
  semester_id  VARCHAR(16) NOT NULL,
  course_code  VARCHAR(16) NOT NULL,
  course_name  VARCHAR(80) NOT NULL,
  teacher_name VARCHAR(50),
  status       VARCHAR(16) NOT NULL,
  score        INT
);
CREATE INDEX IF NOT EXISTS idx_sc_student_semester ON t_student_course (student_no, semester_id);
CREATE TABLE IF NOT EXISTS t_seen (
  account VARCHAR(32) NOT NULL,
  event_key VARCHAR(80) NOT NULL,
  PRIMARY KEY(account,event_key)
);

CREATE TABLE IF NOT EXISTS t_grade_snapshot (
  batch_id BIGINT NOT NULL,
  revision INT NOT NULL,
  grade_id BIGINT NOT NULL,
  student_no VARCHAR(20) NOT NULL,
  student_name VARCHAR(50) NOT NULL,
  old_score INT,
  old_remark VARCHAR(200),
  saved_by VARCHAR(64) NOT NULL,
  saved_on TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (batch_id, revision, grade_id)
);

CREATE TABLE IF NOT EXISTS t_request (
 id VARCHAR(36) PRIMARY KEY, kind VARCHAR(20) NOT NULL, applicant VARCHAR(32) NOT NULL,
 handler VARCHAR(32), batch_id BIGINT, revision INT, subject VARCHAR(80) NOT NULL,
 reason VARCHAR(300) NOT NULL, state VARCHAR(20) NOT NULL, answer VARCHAR(300),
 created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP, handled_at TIMESTAMP NULL,
 pending_key VARCHAR(120) UNIQUE
);

CREATE TABLE IF NOT EXISTS t_offering (
 batch_id BIGINT PRIMARY KEY, capacity INT NOT NULL
);
CREATE TABLE IF NOT EXISTS t_exam (
 batch_id BIGINT NOT NULL, student_no VARCHAR(32) NOT NULL, kind VARCHAR(20) NOT NULL,
 original_score INT NOT NULL, result_score INT, created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
 PRIMARY KEY(batch_id,student_no,kind)
);
CREATE TABLE IF NOT EXISTS t_elective (
 batch_id BIGINT NOT NULL, student_no VARCHAR(32) NOT NULL, grade_id BIGINT NOT NULL,
 PRIMARY KEY(batch_id,student_no)
);

CREATE TABLE IF NOT EXISTS t_support (
 grade_id BIGINT PRIMARY KEY, plan_text VARCHAR(300) NOT NULL,
 feedback VARCHAR(300), outcome VARCHAR(300), updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

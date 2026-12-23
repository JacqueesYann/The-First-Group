-- 学绩台 · MySQL 5.7 建库建表脚本
-- 用法：在 DBeaver / Navicat 里整段执行；执行后跑 02-seed.sql 写种子数据。
-- 注意：本脚本会先 DROP，便于反复初始化；已上线的库请改用追加式迁移脚本。

CREATE DATABASE IF NOT EXISTS xuejitai DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci;
USE xuejitai;

DROP TABLE IF EXISTS t_student_course;
DROP TABLE IF EXISTS t_status_change;
DROP TABLE IF EXISTS t_grade_snapshot;
DROP TABLE IF EXISTS t_grade_review;
DROP TABLE IF EXISTS t_change;
DROP TABLE IF EXISTS t_grade;
DROP TABLE IF EXISTS t_batch;
DROP TABLE IF EXISTS t_course;
DROP TABLE IF EXISTS t_student;
DROP TABLE IF EXISTS t_class;
DROP TABLE IF EXISTS t_semester;
DROP TABLE IF EXISTS t_login_attempt;
DROP TABLE IF EXISTS t_user;

CREATE TABLE t_login_attempt (
  username       VARCHAR(64)  NOT NULL COMMENT '小写登录名（不存在的账号）',
  failed_attempts INT         NOT NULL DEFAULT 0 COMMENT '连续失败次数',
  locked_until   VARCHAR(30)  NULL COMMENT '锁定截止时间（ISO-8601）',
  updated_at     VARCHAR(30)  NOT NULL COMMENT '最近更新时间',
  PRIMARY KEY (username)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='未知账号登录失败计数（多实例共享）';

CREATE TABLE t_user (
  id           BIGINT      NOT NULL COMMENT '主键（MyBatis-Plus 雪花算法生成）',
  username     VARCHAR(32) NOT NULL COMMENT '登录名：教师工号 / 学生学号',
  password     VARCHAR(160) NOT NULL COMMENT '口令：PBKDF2-HMAC-SHA256 哈希（pbkdf2$迭代$盐$哈希）；旧库为明文，登录时自动升级',
  role         VARCHAR(16) NOT NULL COMMENT 'teacher / student',
  display_name VARCHAR(50) NOT NULL COMMENT '显示名',
  status       VARCHAR(16) NOT NULL DEFAULT 'active' COMMENT 'active / disabled',
  token_version INT        NOT NULL DEFAULT 0 COMMENT 'token 版本：退出登录/修改口令时 +1，旧 token 全部失效',
  must_change_password INT NOT NULL DEFAULT 0 COMMENT '1 = 仍是初始口令，提示尽快修改',
  failed_attempts INT NOT NULL DEFAULT 0 COMMENT '连续登录失败次数',
  locked_until VARCHAR(30) NULL COMMENT '账号锁定截止时间（ISO-8601）',
  PRIMARY KEY (id),
  UNIQUE KEY uk_user_username (username)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='账号';

CREATE TABLE t_class (
  id   BIGINT      NOT NULL,
  name VARCHAR(50) NOT NULL COMMENT '班级名，全局唯一',
  archived_key BIGINT NOT NULL DEFAULT 0,
  tone VARCHAR(16) NOT NULL COMMENT '前端色板标识',
  owner_no VARCHAR(32) NOT NULL DEFAULT '' COMMENT '归属教师工号',
  PRIMARY KEY (id),
  UNIQUE KEY uk_class_active_name (name, archived_key)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='班级';

CREATE TABLE t_student (
  id           BIGINT      NOT NULL,
  student_no   VARCHAR(20) NOT NULL COMMENT '学号（同时是登录名）',
  name         VARCHAR(50) NOT NULL,
  class_id     BIGINT      NULL COMMENT '当前归属班级；NULL = 无班级归属',
  former_class VARCHAR(50) NULL COMMENT '原班级快照（删除班级后展示用）',
  enroll_year  VARCHAR(4)  NULL COMMENT '入学年份',
  major        VARCHAR(50) NULL COMMENT '专业',
  status       VARCHAR(16) NOT NULL DEFAULT 'enrolled' COMMENT '学籍状态：enrolled/suspended/withdrawn/graduated',
  status_updated_at VARCHAR(30) NULL COMMENT '最近一次学籍状态变更时间',
  owner_no     VARCHAR(32) NOT NULL DEFAULT '' COMMENT '归属教师工号',
  PRIMARY KEY (id),
  UNIQUE KEY uk_student_no (student_no),
  KEY idx_student_class (class_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='学生';

CREATE TABLE t_course (
  id         BIGINT      NOT NULL,
  code       VARCHAR(16) NOT NULL COMMENT '课程代码，唯一',
  name       VARCHAR(80) NOT NULL,
  tone       VARCHAR(16) NOT NULL,
  teacher_no VARCHAR(20) NOT NULL COMMENT '任课教师工号',
  credits    INT NOT NULL DEFAULT 2 COMMENT '学分',
  PRIMARY KEY (id),
  UNIQUE KEY uk_course_code (code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='课程';

CREATE TABLE t_batch (
  id           BIGINT      NOT NULL,
  course_id    BIGINT      NOT NULL,
  class_id     BIGINT      NOT NULL,
  semester_id  VARCHAR(16) NOT NULL,
  class_name   VARCHAR(50) NOT NULL COMMENT '班级名快照，批次定位用',
  status       VARCHAR(16) NOT NULL COMMENT 'draft / confirmed / empty',
  version      INT         NOT NULL DEFAULT 0 COMMENT '乐观锁版本，保存时 +1',
  saved_at     VARCHAR(20) NULL COMMENT '上次阶段性保存时间',
  confirmed_at VARCHAR(30) NULL COMMENT '最终确认时间',
  PRIMARY KEY (id),
  UNIQUE KEY uk_batch_course_class_term (course_id, class_id, semester_id),
  KEY idx_batch_course (course_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='课程×班级批次';

CREATE TABLE t_grade (
  id           BIGINT      NOT NULL,
  batch_id     BIGINT      NOT NULL,
  student_no   VARCHAR(20) NOT NULL,
  student_name VARCHAR(50) NOT NULL COMMENT '加入批次时的姓名快照',
  score        INT         NULL COMMENT 'NULL = 未录入；0 是合法分数',
  remark       VARCHAR(200) NULL COMMENT '教师录入备注',
  PRIMARY KEY (id),
  UNIQUE KEY uk_grade_batch_student (batch_id, student_no)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='成绩明细';

-- 学生成绩复核申请：pending → approved / rejected；approved 在批次重新确认后 → completed
CREATE TABLE t_grade_review (
  id            BIGINT       NOT NULL COMMENT '雪花主键',
  student_no    VARCHAR(20)  NOT NULL COMMENT '学号',
  student_name  VARCHAR(50)  NOT NULL COMMENT '姓名快照',
  course_code   VARCHAR(16)  NOT NULL COMMENT '课程代码',
  course_name   VARCHAR(80)  NOT NULL COMMENT '课程名称快照',
  batch_id      BIGINT       NOT NULL COMMENT '关联批次',
  klass_name    VARCHAR(50)  NOT NULL COMMENT '班级名称快照',
  semester_id   VARCHAR(16)  NOT NULL COMMENT '学期',
  score_before  INT          NULL COMMENT '申请时成绩',
  reason        VARCHAR(300) NOT NULL COMMENT '申请理由',
  status        VARCHAR(16)  NOT NULL COMMENT 'pending/approved/rejected/completed',
  new_score     INT          NULL COMMENT '核准后的新成绩',
  reply         VARCHAR(300) NULL COMMENT '教师回复',
  handler       VARCHAR(50)  NULL COMMENT '处理人',
  created_at    VARCHAR(30)  NOT NULL COMMENT '申请时间',
  handled_at    VARCHAR(30)  NULL COMMENT '处理时间',
  PRIMARY KEY (id),
  KEY idx_review_student (student_no, created_at),
  KEY idx_review_course (course_code, status),
  KEY idx_review_batch (batch_id, status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='学生成绩复核申请';

CREATE TABLE t_change (
  id          BIGINT       NOT NULL,
  course_code VARCHAR(16)  NULL,
  course_owner VARCHAR(32),
  target      VARCHAR(120) NOT NULL,
  change_text VARCHAR(160) NOT NULL,
  from_value  VARCHAR(120)  NULL,
  to_value    VARCHAR(120)  NULL,
  reason      VARCHAR(240) NULL,
  tone        VARCHAR(16)  NULL,
  kind        VARCHAR(16)  NULL,
  operator    VARCHAR(50)  NULL,
  created_at  VARCHAR(30)  NOT NULL,
  PRIMARY KEY (id),
  KEY idx_change_course (course_code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='变更记录（只增不改）';

-- 学籍异动记录：只增不改；t_change 负责全局动态，本表负责按学生完整追溯学籍轨迹
CREATE TABLE t_status_change (
  id           BIGINT      NOT NULL COMMENT '雪花主键',
  student_no   VARCHAR(20) NOT NULL COMMENT '学号',
  student_name VARCHAR(50) NOT NULL COMMENT '姓名快照',
  change_type  VARCHAR(16) NOT NULL COMMENT '事项：enroll/profile/major/status/transfer/class',
  from_value   VARCHAR(50) NULL COMMENT '变更前',
  to_value     VARCHAR(50) NULL COMMENT '变更后',
  reason       VARCHAR(240) NULL COMMENT '原因',
  operator     VARCHAR(50) NULL COMMENT '操作人',
  created_at   VARCHAR(30) NOT NULL COMMENT '发生时间',
  PRIMARY KEY (id),
  KEY idx_status_change_student (student_no, created_at),
  KEY idx_status_change_time (created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='学籍异动记录（只增不改）';

CREATE TABLE t_semester (
  id         VARCHAR(16) NOT NULL COMMENT '如 2026-1',
  label         VARCHAR(60) NOT NULL,
  academic_year VARCHAR(16) NOT NULL COMMENT '学年，如 2026-2027（year 是保留字）',
  term          VARCHAR(16) NOT NULL,
  is_current INT         NOT NULL DEFAULT 0,
  PRIMARY KEY (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='学期';

CREATE TABLE t_student_course (
  id           BIGINT      NOT NULL,
  student_no   VARCHAR(20) NOT NULL,
  semester_id  VARCHAR(16) NOT NULL,
  course_code  VARCHAR(16) NOT NULL,
  course_name  VARCHAR(80) NOT NULL,
  teacher_name VARCHAR(50) NULL,
  status       VARCHAR(16) NOT NULL COMMENT 'published / pending',
  score        INT         NULL,
  PRIMARY KEY (id),
  KEY idx_sc_student_semester (student_no, semester_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='学生选课成绩（历史学期与共同课）';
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

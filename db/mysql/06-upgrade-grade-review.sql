-- 为旧 MySQL 库补建学生成绩复核申请表（1.2 之后新增）。可重复执行；先选择目标库并备份。
CREATE TABLE IF NOT EXISTS t_grade_review (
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

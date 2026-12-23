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

CREATE TABLE IF NOT EXISTS t_seen (
  account VARCHAR(32) NOT NULL,
  event_key VARCHAR(80) NOT NULL,
  PRIMARY KEY(account,event_key)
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

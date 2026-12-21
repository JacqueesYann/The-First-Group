-- 为 1.2 之前的 MySQL 库补建未知账号限流表。可重复执行；先选择目标库并备份。
CREATE TABLE IF NOT EXISTS t_login_attempt (
  username       VARCHAR(64)  NOT NULL COMMENT '小写登录名（不存在的账号）',
  failed_attempts INT         NOT NULL DEFAULT 0 COMMENT '连续失败次数',
  locked_until   VARCHAR(30)  NULL COMMENT '锁定截止时间（ISO-8601）',
  updated_at     VARCHAR(30)  NOT NULL COMMENT '最近更新时间',
  PRIMARY KEY (username)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='未知账号登录失败计数（多实例共享）';

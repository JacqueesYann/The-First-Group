-- ============================================================
-- 01-建库建表.sql：第六周 SpringBoot 登录 RP 教学专用库
-- 共 6 张表：t_user（增量1唯一使用）＋ t_teacher / t_student /
--           t_course / t_student_course / t_grade（增量2预留）
-- 设计说明：
--   ① 表名加 t_ 前缀：让 MyBatis-Plus 默认约定"猜不中"，为
--     @TableName 教学提供实证基础（实体 User → 框架猜 user，查不到）
--   ② 主键列一律叫 xxx_id 而不是 id：为 @TableId 教学提供依据
--   ③ 成绩挂在选课关系表上：成绩是"学生×课程"关系的属性，
--     不是任何单方的属性（数据库课程中的关系表设计）
-- ============================================================

DROP DATABASE IF EXISTS login_lab;
CREATE DATABASE login_lab DEFAULT CHARACTER SET utf8mb4;
USE login_lab;

-- 1. 用户表：登录入口与身份标识，增量1（登录接口）唯一使用
CREATE TABLE t_user (
    user_id    BIGINT       NOT NULL AUTO_INCREMENT COMMENT '用户ID，主键',  -- 故意不叫 id，引出 @TableId
    username   VARCHAR(50)  NOT NULL COMMENT '登录名',
    password   VARCHAR(100) NOT NULL COMMENT '口令（教学库明文存储，仅演示用）',
    nickname   VARCHAR(50)  NOT NULL COMMENT '用户昵称',
    role       VARCHAR(20)  NOT NULL COMMENT '用户身份：teacher / student',
    PRIMARY KEY (user_id),
    UNIQUE KEY uk_user_username (username)
) ENGINE = InnoDB COMMENT = '用户表';

-- 2. 教师表：教师档案，经 user_id 与用户表一对一关联
CREATE TABLE t_teacher (
    teacher_id BIGINT      NOT NULL AUTO_INCREMENT COMMENT '教师ID，主键',
    user_id    BIGINT      NOT NULL COMMENT '关联用户ID',
    title      VARCHAR(50) NULL COMMENT '职称（预留字段）',
    PRIMARY KEY (teacher_id),
    UNIQUE KEY uk_teacher_user (user_id),                       -- 一个用户只能是一名教师
    CONSTRAINT fk_teacher_user FOREIGN KEY (user_id) REFERENCES t_user (user_id)
) ENGINE = InnoDB COMMENT = '教师表';

-- 3. 学生表：学生档案，经 user_id 与用户表一对一关联
CREATE TABLE t_student (
    student_id BIGINT      NOT NULL AUTO_INCREMENT COMMENT '学生ID，主键',
    user_id    BIGINT      NOT NULL COMMENT '关联用户ID',
    class_name VARCHAR(50) NOT NULL COMMENT '班级名称',
    PRIMARY KEY (student_id),
    UNIQUE KEY uk_student_user (user_id),                       -- 一个用户只能是一名学生
    CONSTRAINT fk_student_user FOREIGN KEY (user_id) REFERENCES t_user (user_id)
) ENGINE = InnoDB COMMENT = '学生表';

-- 4. 课程表：课程信息，teacher_id 标明负责教师（增量2：教师看自己负责的课程）
CREATE TABLE t_course (
    course_id   BIGINT       NOT NULL AUTO_INCREMENT COMMENT '课程ID，主键',
    course_name VARCHAR(100) NOT NULL COMMENT '课程名称',
    teacher_id  BIGINT       NOT NULL COMMENT '负责教师ID',
    PRIMARY KEY (course_id),
    CONSTRAINT fk_course_teacher FOREIGN KEY (teacher_id) REFERENCES t_teacher (teacher_id)
) ENGINE = InnoDB COMMENT = '课程表';

-- 5. 选课表：学生与课程的多对多关系附表（表述实体间关系的核心附表）
CREATE TABLE t_student_course (
    sc_id      BIGINT NOT NULL AUTO_INCREMENT COMMENT '选课关系ID，主键',
    student_id BIGINT NOT NULL COMMENT '学生ID',
    course_id  BIGINT NOT NULL COMMENT '课程ID',
    PRIMARY KEY (sc_id),
    UNIQUE KEY uk_student_course (student_id, course_id),       -- 同一学生同一课程只能选一次
    CONSTRAINT fk_sc_student FOREIGN KEY (student_id) REFERENCES t_student (student_id),
    CONSTRAINT fk_sc_course  FOREIGN KEY (course_id)  REFERENCES t_course  (course_id)
) ENGINE = InnoDB COMMENT = '选课表（学生×课程关系）';

-- 6. 成绩表：成绩挂在选课关系上（sc_id 外键），不直接存 student_id / course_id
CREATE TABLE t_grade (
    grade_id BIGINT      NOT NULL AUTO_INCREMENT COMMENT '成绩ID，主键',
    sc_id    BIGINT      NOT NULL COMMENT '选课关系ID',
    score    DECIMAL(5,1) NULL COMMENT '成绩分数（NULL = 教师尚未录入）',
    PRIMARY KEY (grade_id),
    UNIQUE KEY uk_grade_sc (sc_id),                             -- 一条选课关系最多一条成绩
    CONSTRAINT fk_grade_sc FOREIGN KEY (sc_id) REFERENCES t_student_course (sc_id)
) ENGINE = InnoDB COMMENT = '成绩表（挂在选课关系上）';

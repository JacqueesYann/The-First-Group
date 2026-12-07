-- ============================================================
-- 02-种子数据.sql：预置演示数据（教师自留，课上随 01 一起发）
-- 种子覆盖的场景：
--   ① teacher01 负责 2 门课（增量2：教师登录看到自己负责的课程）
--   ② teacher02 负责 1 门课（不同教师课程列表不同）
--   ③ student01 选了 2 门课且均有成绩（学生登录看到每门课成绩）
--   ④ student02 选了 1 门课但成绩未录入（预留"未录入 vs 0 分"钩子）
--   ⑤ 登录演示账号与 login RP 一致：teacher01 / student01，口令 123456
-- ============================================================

USE login_lab;

-- 用户表：2 名教师 + 2 名学生
INSERT INTO t_user (user_id, username, password, nickname, role) VALUES
(1, 'teacher01', '123456', '李明',   'teacher'),
(2, 'teacher02', '123456', '赵强',   'teacher'),
(3, 'student01', '123456', '王小雨', 'student'),
(4, 'student02', '123456', '陈晓',   'student');

-- 教师表：与用户表一对一
INSERT INTO t_teacher (teacher_id, user_id, title) VALUES
(1, 1, '讲师'),
(2, 2, '副教授');

-- 学生表：与用户表一对一
INSERT INTO t_student (student_id, user_id, class_name) VALUES
(1, 3, '软工2401'),
(2, 4, '软工2401');

-- 课程表：teacher01 负责 2 门，teacher02 负责 1 门
INSERT INTO t_course (course_id, course_name, teacher_id) VALUES
(1, 'Java Web 基础', 1),
(2, '数据库原理',     1),
(3, '数据结构',       2);

-- 选课表：student01 选 2 门，student02 选 1 门
INSERT INTO t_student_course (sc_id, student_id, course_id) VALUES
(1, 1, 1),
(2, 1, 2),
(3, 2, 3);

-- 成绩表：student01 两门课均有成绩；student02 的数据结构课无成绩行（未录入）
INSERT INTO t_grade (grade_id, sc_id, score) VALUES
(1, 1, 88.5),
(2, 2, 92.0);

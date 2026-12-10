#!/usr/bin/env python
# -*- coding: utf-8 -*-
"""
生成后端种子数据（H2 与 MySQL 两份，同一份数据源，避免漂移）。

用法：python tools/gen-seed.py
产物：
  src/main/resources/data-h2.sql      H2：MERGE ... KEY(...)，可重复执行不重复插入
  db/mysql/02-seed.sql                MySQL：普通 INSERT，配合 01-schema.sql 的 DROP 使用

数据与前端原型 src/data/mock.js 对齐：
  4 个班级（9/30/32/0 人）、4 门课程、8 个批次、成绩明细、共同课成绩、6 个学期。
"""
import os

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))

SURNAME = list('王李张刘陈杨黄赵周吴徐孙马朱胡林郭何高罗梁宋唐许韩冯邓曹彭曾')
GIVEN = ['伟', '芳', '娜', '敏', '静', '磊', '洋', '涛', '悦', '强', '军', '杰', '娟', '丽',
         '萍', '刚', '超', '霞', '平', '桂英', '晨', '欣', '宇', '嘉', '轩', '雨', '桐', '皓', '茜', '洲']

ROSTER_2101 = [
    ('20230101', '李明'), ('20230102', '王芳'), ('20230103', '张伟'), ('20230104', '刘洋'),
    ('20230105', '陈静'), ('20230106', '赵磊'), ('20230107', '孙悦'), ('20230108', '周涛'),
    ('20230109', '吴桐'),
]


def roster(start_no, count):
    out = []
    for i in range(count):
        name = SURNAME[i % len(SURNAME)] + GIVEN[(i * 7 + (i // 30) * 5) % len(GIVEN)]
        out.append((str(start_no + i), name))
    return out


ROSTER_2102 = roster(20230201, 30)
ROSTER_SE2201 = roster(20220101, 32)

CLASSES = [
    (1001, '计算机2101', 'primary', ROSTER_2101),
    (1002, '计算机2102', 'lavender', ROSTER_2102),
    (1003, '软件工程2201', 'peach', ROSTER_SE2201),
    (1004, '数据科学2202', 'mint', []),
]

MAJOR_OF_CLASS = {
    '计算机2101': '计算机科学与技术',
    '计算机2102': '计算机科学与技术',
    '软件工程2201': '软件工程',
    '数据科学2202': '数据科学与技术',
}

COURSES = [
    (2001, 'CS101', '数据结构', 'primary'),
    (2002, 'CS102', '计算机网络', 'lavender'),
    (2003, 'CS103', '数据库原理', 'peach'),
    (2004, 'CS104', '操作系统（含课程设计）', 'mint'),
]

# (batch_id, course_code, class_name, status, version, saved_at, confirmed_at, total, missing, fail, explicit)
BATCHES = [
    (3001, 'CS101', '计算机2101', 'draft', 7, '09-28 15:42', None, 8, 2, 2, [88, 76, 92, 55, None, 0, None, 61]),
    (3002, 'CS101', '计算机2102', 'draft', 3, '09-26 10:05', None, 30, 30, 0, None),
    (3003, 'CS101', '软件工程2201', 'draft', 4, '09-27 19:20', None, 32, 12, 4, None),
    (3004, 'CS102', '计算机2101', 'draft', 2, '09-25 16:30', None, 8, 3, 0, None),
    (3005, 'CS102', '计算机2102', 'confirmed', 6, '09-24 11:12', '2026-09-24 11:12', 30, 0, 2, None),
    (3006, 'CS103', '计算机2102', 'draft', 3, '09-26 09:48', None, 30, 5, 2, None),
    (3007, 'CS103', '数据科学2202', 'empty', 0, None, None, 0, 0, 0, None),
    (3008, 'CS104', '软件工程2201', 'confirmed', 5, '09-23 17:04', '2026-09-23 17:04', 32, 0, 3, None),
]

CHANGES = [
    (5001, 'CS101', 'CS101 × 计算机2101', '批次状态 已确认 → 草稿', '已确认', '草稿',
     '加入成员郑楠，已确认批次自动退回草稿', 'amber', 'batch', '王建国', '2026-09-28 15:52'),
    (5002, 'CS101', '20230104 刘洋', '成绩 58 → 55', '58', '55', '录入时更正', 'rose', 'score',
     '王建国', '2026-09-28 15:42'),
    (5003, 'CS101', '20230105 陈静', '成绩 未录入 → 73', '未录入', '73',
     '补录（原为留空，留空不等于 0 分）', 'mint', 'score', '王建国', '2026-09-28 15:40'),
    (5004, 'CS101', '20230107 孙悦', '成绩 60 → 64', '60', '64', '阶段性保存时更正', 'sky', 'score',
     '王建国', '2026-09-27 20:11'),
]

# 学籍异动样例：入学、休学、复学。郑楠的账号停用状态与「休学」对应。
STATUS_CHANGES = [
    (8001, '20230101', '李明', 'enroll', None, '在读', '新生入学注册', '王建国', '2023-09-01 09:00'),
    (8002, '20230110', '郑楠', 'status', '在读', '休学', '个人申请休学，登录账号同步停用', '王建国', '2026-09-20 10:00'),
    (8003, '20230205', '陈茜', 'status', '休学', '在读', '休学期满复学', '王建国', '2026-09-25 14:30'),
]

SEMESTERS = [
    ('2026-1', '2026-2027', '第一学期', 1),
    ('2025-2', '2025-2026', '第二学期', 0),
    ('2025-1', '2025-2026', '第一学期', 0),
    ('2024-2', '2024-2025', '第二学期', 0),
    ('2024-1', '2024-2025', '第一学期', 0),
    ('2023-2', '2023-2024', '第二学期', 0),
    ('2023-1', '2023-2024', '第一学期', 0),
]

# 学生 20230101 的历史/共同课成绩：当前学期只放非本系统课程，CS101/CS102 由批次状态推导
STUDENT_COURSES = {
    '2026-1': [
        ('CS101', '数据结构', '王建国', 'pending', None),
        ('CS102', '计算机网络', '王建国', 'pending', None),
        ('CS201', '数据库原理', '刘敏', 'published', 55),
        ('CS202', '操作系统', '陈刚', 'published', 0),
        ('CS203', '软件工程', '赵鹏', 'published', 78),
        ('GE101', '大学英语（三）', '许晴', 'published', 86),
    ],
    '2025-2': [
        ('SE301', '机器学习', '周婷', 'published', 86), ('SE302', '分布式系统', '陈刚', 'published', 78),
        ('SE303', '移动应用开发', '赵鹏', 'published', 90), ('SE304', '信息安全基础', '刘敏', 'published', 73),
        ('SE305', '软件项目管理', '孙浩', 'published', 82), ('SE306', '专业实习', '王建国', 'published', 88),
    ],
    '2025-1': [
        ('SE201', '编译原理', '林峰', 'published', 71), ('SE202', 'Java Web 开发', '王建国', 'published', 95),
        ('SE203', '人工智能导论', '周婷', 'published', 87), ('SE204', '软件测试', '孙浩', 'published', 80),
        ('GE201', '毛泽东思想概论', '何静', 'published', 84),
    ],
    '2024-2': [
        ('CS211', '计算机组成原理', '陈刚', 'published', 69), ('CS212', '算法设计与分析', '林峰', 'published', 91),
        ('CS213', 'Web 前端开发', '赵鹏', 'published', 93), ('EN104', '大学英语（四）', '许晴', 'published', 75),
        ('GE104', '马克思主义基本原理', '何静', 'published', 82), ('MA201', '数学建模', '郑宇', 'published', 58),
    ],
    '2024-1': [
        ('MA103', '概率论与数理统计', '郑宇', 'published', 77), ('CS106', '数字逻辑', '陈刚', 'published', 83),
        ('EN103', '大学英语（三）', '许晴', 'published', 72), ('GE103', '中国近现代史纲要', '何静', 'published', 88),
        ('CS107', 'Python 数据分析', '周婷', 'published', 94), ('PE103', '体育（三）', '马超', 'published', 85),
    ],
    '2023-2': [
        ('MA102', '高等数学 A（下）', '郑宇', 'published', 74), ('MA104', '离散数学', '林峰', 'published', 81),
        ('CS112', '面向对象程序设计', '王建国', 'published', 89), ('EN102', '大学英语（二）', '许晴', 'published', 80),
        ('PH101', '大学物理', '吴昊', 'published', 66),
    ],
    '2023-1': [
        ('MA101', '高等数学 A（上）', '郑宇', 'published', 92), ('MA105', '线性代数', '郑宇', 'published', 85),
        ('CS100', '程序设计基础', '王建国', 'published', 90), ('EN101', '大学英语（一）', '许晴', 'published', 78),
        ('GE101', '思想道德与法治', '何静', 'published', 86),
    ],
}


def make_scores(total, missing, fail):
    """与前端 mock.js 的 makeGrades 完全一致的确定性分数"""
    entered = total - missing
    out = []
    for i in range(total):
        if i >= entered:
            out.append(None)
        elif i < fail:
            out.append([55, 48, 52, 58, 41][i % 5])
        else:
            out.append([88, 76, 92, 61, 83, 71, 96, 65][(i * 3) % 8])
    return out


def q(value):
    if value is None:
        return 'NULL'
    if isinstance(value, int):
        return str(value)
    return "'" + str(value).replace("'", "''") + "'"


def build_rows():
    """返回 {表名: [(列名元组, 值元组), ...]}，H2 与 MySQL 共用"""
    tables = {
        't_user': [],
        't_class': [],
        't_student': [],
        't_course': [],
        't_batch': [],
        't_grade': [],
        't_change': [],
        't_status_change': [],
        't_semester': [],
        't_student_course': [],
    }

    # --- 账号 ---
    tables['t_user'].append(('id, username, password, role, display_name, status',
                             (1001, 'T0012', '123456', 'teacher', '王建国', 'active')))
    uid = 1100
    for idx, (no, name) in enumerate(ROSTER_2101):
        uid += 1
        tables['t_user'].append(('id, username, password, role, display_name, status',
                                 (uid, no, '123456', 'student', name, 'active')))
    for roster_list in (ROSTER_2102, ROSTER_SE2201):
        for no, name in roster_list:
            uid += 1
            tables['t_user'].append(('id, username, password, role, display_name, status',
                                     (uid, no, '123456', 'student', name, 'active')))
    # 停用账号（原型里的「帐号停用」与「无班级归属成员」同一人）
    tables['t_user'].append(('id, username, password, role, display_name, status',
                             (1199, '20230110', '123456', 'student', '郑楠', 'disabled')))

    # --- 班级 ---
    for cid, name, tone, _ in CLASSES:
        tables['t_class'].append(('id, name, tone', (cid, name, tone)))

    # --- 学生 ---
    sid = 4000
    for cid, cname, _, roster_list in CLASSES:
        for no, name in roster_list:
            sid += 1
            tables['t_student'].append(
                ('id, student_no, name, class_id, former_class, enroll_year, major, status, status_updated_at',
                 (sid, no, name, cid, None, no[:4], MAJOR_OF_CLASS.get(cname, '未划分专业'), 'enrolled', None)))
    # 郑楠：休学、账号停用、无班级归属
    tables['t_student'].append(
        ('id, student_no, name, class_id, former_class, enroll_year, major, status, status_updated_at',
         (4999, '20230110', '郑楠', None, '计算机2101', '2023', '计算机科学与技术', 'suspended',
          '2026-09-20 10:00')))

    # --- 课程 ---
    for cid, code, name, tone in COURSES:
        tables['t_course'].append(('id, code, name, tone, teacher_no',
                                   (cid, code, name, tone, 'T0012')))

    # --- 批次 + 成绩 ---
    class_map = {name: cid for cid, name, _, _ in CLASSES}
    roster_map = {name: r for _, name, _, r in CLASSES}
    gid = 6000
    for (bid, code, klass, status, version, saved, confirmed, total, missing, fail, explicit) in BATCHES:
        tables['t_batch'].append(
            ('id, course_id, class_id, semester_id, class_name, status, version, saved_at, confirmed_at',
             (bid, {'CS101': 2001, 'CS102': 2002, 'CS103': 2003, 'CS104': 2004}[code],
              class_map[klass], '2026-1', klass, status, version, saved, confirmed)))
        scores = explicit if explicit is not None else make_scores(total, missing, fail)
        roster = roster_map.get(klass, [])
        for i, score in enumerate(scores):
            no, name = roster[i]
            gid += 1
            tables['t_grade'].append(('id, batch_id, student_no, student_name, score',
                                      (gid, bid, no, name, score)))

    # --- 变更记录 ---
    for row in CHANGES:
        tables['t_change'].append(
            ('id, course_code, course_owner, target, change_text, from_value, to_value, reason, tone, kind, operator, created_at',
             row[:2] + ('T0012' if row[1] else None,) + row[2:]))

    # --- 学籍异动记录 ---
    for row in STATUS_CHANGES:
        tables['t_status_change'].append(
            ('id, student_no, student_name, change_type, from_value, to_value, reason, operator, created_at',
             row))

    # --- 学期 ---
    for sid_, year, term, cur in SEMESTERS:
        tables['t_semester'].append(('id, label, academic_year, term, is_current',
                                     (sid_, '%s 学年 %s' % (year, term), year, term, cur)))

    # --- 学生成绩（李明） ---
    sc_id = 7000
    for semester, rows in STUDENT_COURSES.items():
        for code, name, teacher, status, score in rows:
            sc_id += 1
            tables['t_student_course'].append(
                ('id, student_no, semester_id, course_code, course_name, teacher_name, status, score',
                 (sc_id, '20230101', semester, code, name, teacher, status, score)))
    return tables


def emit_h2(tables):
    lines = ['-- 由 tools/gen-seed.py 生成，请勿手改',
             '-- H2：MERGE ... KEY(...) 保证可重复执行不重复插入', '']
    for table, rows in tables.items():
        for cols, values in rows:
            vals = ', '.join(q(v) for v in values)
            key = 'id' if table != 't_user' else 'username'
            lines.append('MERGE INTO %s (%s) KEY(%s) VALUES (%s);' % (table, cols, key, vals))
    return '\n'.join(lines) + '\n'


def emit_mysql(tables):
    lines = ['-- 由 tools/gen-seed.py 生成，请勿手改',
             '-- MySQL：配合 01-schema.sql（会先 DROP 再建表）执行一次', '',
             'SET NAMES utf8mb4;', '']
    for table, rows in tables.items():
        if not rows:
            continue
        cols = rows[0][0]
        lines.append('INSERT INTO %s (%s) VALUES' % (table, cols))
        value_lines = []
        for _, values in rows:
            value_lines.append('  (' + ', '.join(q(v) for v in values) + ')')
        lines.append(',\n'.join(value_lines) + ';')
        lines.append('')
    return '\n'.join(lines) + '\n'


def main():
    tables = build_rows()
    h2_path = os.path.join(ROOT, 'src', 'main', 'resources', 'data-h2.sql')
    my_path = os.path.join(ROOT, 'db', 'mysql', '02-seed.sql')
    with open(h2_path, 'w', encoding='utf-8', newline='\n') as f:
        f.write(emit_h2(tables))
    with open(my_path, 'w', encoding='utf-8', newline='\n') as f:
        f.write(emit_mysql(tables))
    total = sum(len(v) for v in tables.values())
    print('数据行合计 %d 行' % total)
    for name, rows in tables.items():
        print('  %-18s %d' % (name, len(rows)))
    print('已写出：', h2_path)
    print('已写出：', my_path)


if __name__ == '__main__':
    main()

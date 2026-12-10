export const PASS_LINE = 60

export const student = {
  no: '20230101',
  name: '李明',
  klass: '计算机2101',
}

const TONES = ['primary', 'lavender', 'peach', 'mint', 'sky', 'rose']

export const MAJOR_OF_CLASS = {
  '计算机2101': '计算机科学与技术',
  '计算机2102': '计算机科学与技术',
  '软件工程2201': '软件工程',
  '数据科学2202': '数据科学与技术',
}

export const STATUS_OPTIONS = [
  { value: 'enrolled', label: '在读' },
  { value: 'suspended', label: '休学' },
  { value: 'withdrawn', label: '退学' },
  { value: 'graduated', label: '毕业' },
]

const NAMES = [
  '李明', '王芳', '张伟', '刘洋', '陈静', '赵磊', '孙悦', '周杰',
  '吴昊', '郑爽', '冯敏', '蒋龙', '韩雪', '曹阳', '许静', '邓超',
  '彭飞', '曾丽', '肖军', '田甜', '董浩', '袁媛', '潘伟', '于洋',
  '余静', '叶枫', '程明', '苏晴', '魏强', '吕梁',
]

function makeStudents(klass, startNo, count, disabled = false) {
  return Array.from({ length: count }, (_, index) => ({
    no: String(startNo + index),
    name: NAMES[index % NAMES.length],
    klass,
    accountStatus: disabled && index === count - 1 ? 'disabled' : 'active',
    enrollYear: String(startNo).slice(0, 4),
    major: MAJOR_OF_CLASS[klass] || '计算机科学与技术',
    status: 'enrolled',
    statusLabel: '在读',
    statusUpdatedAt: null,
  }))
}

function makeGrades(students, scores) {
  return students.map((s, index) => ({
    no: s.no,
    name: s.name,
    score: scores.length > index ? scores[index] : null,
  }))
}

function makeCourse(code, name, tone, teacher, batches) {
  return { code, name, tone, teacher, batches }
}

function makeBatch(klass, status, version, grades, savedAt = '09-28 15:42', confirmedAt = null) {
  return { klass, status, version, savedAt, confirmedAt, grades }
}

export function createSeed() {
  const classes = [
    { id: 'K1', name: '计算机2101', tone: TONES[0], students: makeStudents('计算机2101', 20230101, 9) },
    { id: 'K2', name: '计算机2102', tone: TONES[1], students: makeStudents('计算机2102', 20230201, 30) },
    { id: 'K3', name: '数据科学2202', tone: TONES[2], students: makeStudents('数据科学2202', 20230301, 16) },
    { id: 'K4', name: '软件工程2201', tone: TONES[3], students: makeStudents('软件工程2201', 20230401, 16) },
  ]

  const c1 = classes[0].students
  const c2 = classes[1].students
  const c3 = classes[2].students
  const c4 = classes[3].students

  const courses = [
    makeCourse('CS101', '数据结构', TONES[0], '王建国', [
      makeBatch('计算机2101', 'draft', 7, makeGrades(c1.slice(0, 8), [88, 72, 60, 0, 91, 45, null, null])),
      makeBatch('计算机2102', 'confirmed', 12, makeGrades(c2, c2.map((_, i) => (i % 7 === 0 ? 48 : 60 + (i % 40)))), '09-27 10:12', '09-27 11:03'),
    ]),
    makeCourse('CS102', '计算机网络', TONES[1], '王建国', [
      makeBatch('计算机2101', 'draft', 3, makeGrades(c1.slice(0, 8), [78, null, 66, 82, 55, 90, 73, null])),
      makeBatch('计算机2102', 'draft', 2, makeGrades(c2.slice(0, 20), [60, 75, 88, null, 49, 72, 81, 66, 93, 57, 70, 84, 63, 79, 52, 90, 68, 74, 58, null])),
    ]),
    makeCourse('CS103', '数据库原理', TONES[2], '王建国', [
      makeBatch('数据科学2202', 'empty', 1, [], '09-28 15:42'),
      makeBatch('软件工程2201', 'draft', 5, makeGrades(c4.slice(0, 10), [86, 92, 77, 65, 58, 81, 95, 70, 62, 88])),
    ]),
    makeCourse('GE101', '大学英语（三）', TONES[3], '王建国', [
      makeBatch('计算机2101', 'confirmed', 9, makeGrades(c1.slice(0, 8), [85, 79, 92, 68, 74, 88, 81, 90]), '09-20 09:30', '09-20 10:15'),
      makeBatch('数据科学2202', 'draft', 4, makeGrades(c3.slice(0, 12), [76, 83, 69, 91, 64, 87, 72, 80, 66, 94, 78, null])),
    ]),
  ]

  const accounts = [
    { username: 'T0012', password: '123456', role: 'teacher', displayName: '王建国', status: 'active' },
    ...classes.flatMap((klass) => klass.students.map((s) => ({
      username: s.no,
      password: '123456',
      role: 'student',
      displayName: s.name,
      status: s.accountStatus,
    }))),
    { username: '20230110', password: '123456', role: 'student', displayName: '郑楠', status: 'disabled' },
  ]

  const gradesOf = (codes) => codes.map((code, index) => {
    const course = courses.find((c) => c.code === code)
    return {
      code,
      name: course ? course.name : code,
      teacher: '王建国',
      status: index === 1 || index === 5 ? 'pending' : 'published',
      score: index === 1 || index === 5 ? null : [88, null, 55, 78, 86, null][index],
      tone: TONES[index % TONES.length],
    }
  })

  const semesters = [
    { id: '2026-1', year: 2026, term: 1, label: '2026 学年第一学期', current: true, grades: gradesOf(['CS101', 'CS102', 'CS201', 'CS203', 'GE101', 'GE102']) },
    { id: '2025-2', year: 2025, term: 2, label: '2025 学年第二学期', current: false, grades: gradesOf(['CS101', 'CS102', 'CS201', 'CS203', 'GE101', 'GE102']) },
    { id: '2025-1', year: 2025, term: 1, label: '2025 学年第一学期', current: false, grades: gradesOf(['CS101', 'CS102', 'CS201', 'CS203', 'GE101', 'GE102']) },
    { id: '2024-2', year: 2024, term: 2, label: '2024 学年第二学期', current: false, grades: gradesOf(['CS101', 'CS102', 'CS201', 'CS203', 'GE101', 'GE102']) },
    { id: '2024-1', year: 2024, term: 1, label: '2024 学年第一学期', current: false, grades: gradesOf(['CS101', 'CS102', 'CS201', 'CS203', 'GE101', 'GE102']) },
    { id: '2023-2', year: 2023, term: 2, label: '2023 学年第二学期', current: false, grades: gradesOf(['CS101', 'CS102', 'CS201', 'CS203', 'GE101', 'GE102']) },
    { id: '2023-1', year: 2023, term: 1, label: '2023 学年第一学期', current: false, grades: gradesOf(['CS101', 'CS102', 'CS201', 'CS203', 'GE101', 'GE102']) },
  ].map((s) => ({
    ...s,
    grades: s.grades.map((g) => ({ ...g, status: s.current ? g.status : 'published', score: s.current ? g.score : 80 })),
  }))

  const changes = [
    { id: 'C1', time: '09-28 15:42', who: '王建国', target: 'CS101 / 计算机2101', change: '阶段性保存', from: 'v6', to: 'v7', reason: '录入平时成绩', tone: 'sky', kind: 'score' },
    { id: 'C2', time: '09-27 11:03', who: '王建国', target: 'CS101 / 计算机2102', change: '最终确认', from: '草稿', to: '已确认', reason: '全班合法，确认公布', tone: 'mint', kind: 'status' },
    { id: 'C3', time: '09-26 14:20', who: '王建国', target: '计算机2102', change: '加入成员', from: '—', to: '郑楠', reason: '按班加入课程成员', tone: 'lavender', kind: 'member' },
  ]

  const unassigned = [{
    no: '20230110',
    name: '郑楠',
    klass: null,
    formerKlass: '计算机2101',
    enrollYear: '2023',
    major: '计算机科学与技术',
    status: 'suspended',
    statusLabel: '休学',
    statusUpdatedAt: '2026-09-20 10:00',
    isNew: false,
    index: 0,
  }]

  const statusChanges = [
    { id: 8001, no: '20230101', name: '李明', type: 'enroll', typeLabel: '入学注册', from: null, to: '在读', reason: '新生入学注册', who: '王建国', time: '2023-09-01 09:00' },
    { id: 8002, no: '20230110', name: '郑楠', type: 'status', typeLabel: '学籍状态', from: '在读', to: '休学', reason: '个人申请休学，登录账号同步停用', who: '王建国', time: '2026-09-20 10:00' },
    { id: 8003, no: '20230205', name: '陈茜', type: 'status', typeLabel: '学籍状态', from: '休学', to: '在读', reason: '休学期满复学', who: '王建国', time: '2026-09-25 14:30' },
  ]

  return { classes, accounts, courses, changes, statusChanges, unassigned, semesters }
}

export function batchStats(batch) {
  if (!batch) return { total: 0, entered: 0, missing: 0, fail: 0, invalid: 0, pct: 0 }
  const grades = batch.grades || []
  const total = grades.length
  const entered = grades.filter((g) => g.score !== null && g.score !== '' && g.score !== undefined).length
  const missing = total - entered
  const fail = grades.filter((g) => {
    const score = Number(g.score)
    return g.score !== null && g.score !== '' && g.score !== undefined && Number.isFinite(score) && score >= 0 && score < PASS_LINE
  }).length
  const invalid = grades.filter((g) => {
    if (g.score === null || g.score === '' || g.score === undefined) return false
    const score = Number(g.score)
    return !Number.isFinite(score) || score < 0 || score > 100
  }).length
  const pct = total ? Math.round((entered / total) * 100) : 0
  return { total, entered, missing, fail, invalid, pct }
}

export function courseStats(course) {
  const batches = (course && course.batches) || []
  const confirmed = batches.filter((b) => b.status === 'confirmed').length
  return {
    batches: batches.length,
    confirmed,
    pct: batches.length ? Math.round((confirmed / batches.length) * 100) : 0,
  }
}

export function totals(courseList) {
  const batches = (courseList || []).flatMap((c) => c.batches || [])
  const stats = batches.map(batchStats)
  return {
    courses: (courseList || []).length,
    batches: batches.length,
    confirmed: batches.filter((b) => b.status === 'confirmed').length,
    missing: stats.reduce((sum, s) => sum + s.missing, 0),
    fail: stats.reduce((sum, s) => sum + s.fail, 0),
  }
}

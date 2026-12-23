
import { store, notify } from './store.js'
import { del, get, getToken, patch, post, put, request, seg } from './http.js'

const TONES = ['primary', 'lavender', 'peach', 'mint', 'sky']

/** 探测同源后端是否在线（用于决定 MOCK / API） */
export async function detect() {
  try {
    const response = await fetch('/api/health', { cache: 'no-store' })
    if (!response.ok) return false
    const payload = await response.json()
    return payload?.data?.status === 'UP'
  } catch (error) {
    return false
  }
}

/* --------------------------- 读取：映射成 MOCK 形状 --------------------------- */

function toAccounts(classes) {
  const accounts = []
  classes.forEach((klass) => {
    (klass.students || []).forEach((s) => {
      if (!accounts.some((a) => a.username === s.no)) {
        accounts.push({
          username: s.no,
          password: '',
          role: 'student',
          displayName: s.name,
          status: s.accountStatus === 'disabled' ? 'disabled' : 'active',
        })
      }
    })
  })
  return accounts
}

function toClasses(rows) {
  return (rows || []).map((row, index) => ({
    id: row.id,
    name: row.name,
    tone: row.tone || TONES[index % TONES.length],
    count: row.count,
    students: (row.students || []).map((s) => ({
      no: s.no,
      name: s.name,
      klass: s.klass,
      accountStatus: s.accountStatus,
      enrollYear: s.enrollYear,
      major: s.major,
      status: s.status,
      statusLabel: s.statusLabel,
      statusUpdatedAt: s.statusUpdatedAt,
    })),
  }))
}

function classesMatch(batch) {
  return store.data.classes.some((klass) => klass.id === batch.classId)
}

function toCourses(rows) {
  return (rows || []).map((row, index) => ({
    code: row.code,
    name: row.name,
    tone: row.tone || TONES[index % TONES.length],
    teacher: row.teacher,
    batches: (row.batches || []).map((b) => ({
      id: b.id,
      classId: b.classId,
      semesterId: b.semesterId,
      klass: classesMatch(b) ? b.klass : b.klass + "（已归档 #" + b.id + "）",
      status: b.status,
      version: b.version,
      savedAt: b.savedAt,
      confirmedAt: b.confirmedAt,
      grades: (b.grades || []).map((g) => ({ no: g.no, name: g.name, score: g.score, remark: g.remark ?? "" })),
    })),
  }))
}

function toStatusChanges(rows) {
  return (rows || []).map((row) => ({
    id: row.id,
    no: row.no,
    name: row.name,
    type: row.type,
    typeLabel: row.typeLabel,
    from: row.from,
    to: row.to,
    reason: row.reason,
    who: row.who,
    time: row.time,
  }))
}

function toChanges(rows) {
  return (rows || []).map((row) => ({
    id: row.id,
    time: row.time,
    who: row.who,
    target: row.target,
    change: row.change,
    from: row.from,
    to: row.to,
    reason: row.reason,
    tone: row.tone || 'sky',
    kind: row.kind || 'score',
  }))
}

/** 教师端一次取全量：班级+名单、课程+批次+成绩、变更、无归属成员 */
export async function loadTeacher() {
  const [res, terms] = await Promise.all([get('/api/teacher/bootstrap'), get('/api/semesters')])
  if (terms.status !== 200) return terms
  if (res.status !== 200) return res
  const data = res.data || {}
  const classes = toClasses(data.classes)
  store.data.classes = classes
  store.data.accounts = toAccounts(classes)
  store.teacherCourses = toCourses(data.courses)
  store.teacherSemesters = terms.data || []
  selectTeacherSemester(store.teacherSemester || store.teacherSemesters.find((s) => s.current)?.id || store.teacherSemesters[0]?.id)
  store.data.changes = toChanges(data.changes)
  store.data.statusChanges = toStatusChanges(data.statusChanges)
  store.data.unassigned = (data.unassigned || []).map((s, index) => ({
    no: s.no,
    name: s.name,
    klass: null,
    formerKlass: s.formerClass || s.formerKlass || null,
    enrollYear: s.enrollYear,
    major: s.major,
    status: s.status,
    statusLabel: s.statusLabel,
    statusUpdatedAt: s.statusUpdatedAt,
    isNew: false,
    index,
  }))
  return res
}

export function selectTeacherSemester(id) {
  store.teacherSemester = id
  store.data.courses = store.teacherCourses.map((course) => ({ ...course,
    batches: course.batches.filter((batch) => batch.semesterId === id),
  }))
}

/** 学生端：学期列表 + 每个学期的成绩（未公布的科目后端不会给分值） */
export async function loadStudent() {
  const res = await get('/api/semesters')
  if (res.status !== 200) return res
  const semesters = []
  for (let i = 0; i < (res.data || []).length; i++) {
    const s = res.data[i]
    const grades = await get(`/api/student/grades?semester=${seg(s.id)}`)
    if (grades.status !== 200) return grades
    store.data.student = grades.data.student
    const rows = (grades.data?.grades || []).map((g, index) => ({
      batchId: g.batchId,
      klass: g.klass,
      code: g.code,
      name: g.name,
      teacher: g.teacher,
      status: g.status,
      // 后端对未公布的科目返回 null，前端据此渲染「未公布」，不显示任何分值
      score: g.status === 'published' ? g.score : null,
      credits: g.credits,
      point: g.point,
      classAvg: g.classAvg,
      rank: g.rank,
      classSize: g.classSize,
      tone: TONES[index % TONES.length],
    }))
    semesters.push({
      id: s.id,
      year: s.year,
      term: s.term,
      label: s.label,
      current: !!s.current,
      summary: grades.data.summary ?? null,
      grades: rows,
    })
  }
  store.data.semesters = semesters
  return { status: 200, code: 'OK', message: 'ok', data: semesters }
}

/** 按当前角色重新取数 */
export async function hydrate() {
  if (store.session?.role === 'student') return loadStudent()
  return loadTeacher()
}

/**
 * 写操作统一入口：只在 API 模式下真正发请求。
 * 页面已经先做了本地变更（即时反馈），这里负责落库；失败则提示并重新拉取，
 * 避免「界面显示成功、库里没变」这种最坏情况。
 */
export function push(task, { onOk } = {}) {
  if (store.mode !== 'api') return Promise.resolve(true)
  return Promise.resolve()
    .then(task)
    .then(async (res) => {
      if (!res) return true
      if (res.status < 200 || res.status >= 300) {
        notify(res.message || '操作未被服务器接受', 'error')
        await hydrate()
        return false
      }
      if (onOk) onOk(res)
      return true
    })
    .catch(async (error) => {
      notify(`操作失败：${error?.message || error}`, 'error')
      await hydrate()
      return false
    })
}

/* --------------------------- 写操作：按契约逐个封装 --------------------------- */

export const createClass = (name) => post('/api/classes', { name })
export const renameClass = (from, name) => patch(`/api/classes/${seg(from)}`, { name })
export const deleteClass = (name) => del(`/api/classes/${seg(name)}`)
export const addStudent = (klass, no, name) => post(`/api/classes/${seg(klass)}/students`, { no, name })
export const renameStudent = (no, name) => patch(`/api/students/${seg(no)}`, { name })
export const transferStudent = (no, toClass) => post(`/api/students/${seg(no)}/transfer`, { toClass })
export const updateEnrollment = (no, payload) =>
  patch(`/api/students/${seg(no)}/enrollment`, payload)

export const createCourse = (code, name) => post('/api/courses', { code, name })
export const renameCourse = (code, name) => patch(`/api/courses/${seg(code)}`, { name })
export const createBatch = (code, klass) => post(`/api/courses/${seg(code)}/batches`, {
  classId: store.data.classes.find((row) => row.name === klass)?.id,
  klass, semesterId: store.teacherSemester,
})

function batchSegment(code, klass) {
  const batch = store.data.courses.find((row) => row.code === code)?.batches.find((row) => row.klass === klass)
  if (!batch?.id) throw new Error("批次信息已变更，请刷新后重试")
  return seg("id-" + batch.id)
}

export const saveGrades = (code, klass, version, grades) =>
  put(`/api/courses/${seg(code)}/batches/${batchSegment(code, klass)}/grades`, {
    version,
    grades: grades.map((g) => ({
      no: g.no,
      // 空字符串必须变 null：后端靠 null 表示「未录入」，不能当 0 分
      score: g.score === '' || g.score === null || g.score === undefined ? null : Number(g.score),
      remark: g.remark == null ? '' : String(g.remark).slice(0, 200),
    })),
  })

export const confirmBatch = (code, klass, version) =>
  post(`/api/courses/${seg(code)}/batches/${batchSegment(code, klass)}/confirm`, { version })

export const reopenBatch = (code, klass, version) =>
  post(`/api/courses/${seg(code)}/batches/${batchSegment(code, klass)}/reopen`, { version })

export const addMembers = (code, klass, nos) =>
  post(`/api/courses/${seg(code)}/batches/${batchSegment(code, klass)}/members`, { nos })

export const removeMember = (code, klass, no) =>
  del(`/api/courses/${seg(code)}/batches/${batchSegment(code, klass)}/members/${seg(no)}`)

/** 学生本人全学期成绩单：带 BOM 的 UTF-8 CSV，Excel 可直接打开。 */
export async function downloadTranscript() {
  const token = getToken()
  const response = await fetch('/api/student/transcript.csv', {
    headers: token ? { Authorization: `Bearer ${token}` } : {},
  })
  if (!response.ok) {
    const payload = await response.clone().json().catch(() => ({}))
    throw new Error(payload?.message || `成绩单导出失败（HTTP ${response.status}）`)
  }
  const blob = await response.blob()
  const url = URL.createObjectURL(blob)
  const link = document.createElement('a')
  link.href = url
  link.download = `学绩台_成绩单_${store.session?.username || 'student'}.csv`
  document.body.appendChild(link)
  link.click()
  link.remove()
  URL.revokeObjectURL(url)
}

export const downloadGradesCsv = (code, klass) =>
  request('GET', `/api/courses/${seg(code)}/batches/${batchSegment(code, klass)}/grades.csv`,
    undefined, { responseType: 'csv' })

/* 学生成绩复核申请 */
export const submitReview = (batchId, reason) => post('/api/student/reviews', { batchId, reason })
export const myReviews = () => get('/api/student/reviews')
export const teacherReviews = (status = 'pending') => get('/api/teacher/reviews?status=' + encodeURIComponent(status))
export const decideReview = (id, action, payload) => post(`/api/teacher/reviews/${id}/${action}`, payload)

const historyPath = (code, klass) => `/api/courses/${seg(code)}/batches/${batchSegment(code, klass)}/history`
export const gradeHistory = (code, klass, revision) =>
  get(historyPath(code, klass) + (revision == null ? '' : '?revision=' + seg(revision)))
export const restoreGrades = (code, klass, revision, version) =>
  post(historyPath(code, klass) + '/' + seg(revision) + '/restore', { version })

export const readBatch = (code, klass) =>
  get(`/api/courses/${seg(code)}/batches/${batchSegment(code, klass)}`)

export const previewGradesCsv = (code, klass, version, file) =>
  request('POST', `/api/courses/${seg(code)}/batches/${batchSegment(code, klass)}/grades/preview?version=${seg(version)}`,
    file, { contentType: 'text/csv' })

export const uploadGradesCsv = (code, klass, version, file) =>
  request('POST', `/api/courses/${seg(code)}/batches/${batchSegment(code, klass)}/grades/import?version=${seg(version)}`,
    file, { contentType: 'text/csv' })

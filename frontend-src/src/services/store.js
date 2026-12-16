import { reactive } from 'vue'
import { createSeed } from '../data/mock.js'
import { clearToken, post } from './http.js'

const SESSION_KEY = 'xjt.session.v1'

function readSession() {
  try {
    const raw = sessionStorage.getItem(SESSION_KEY)
    return raw ? JSON.parse(raw) : null
  } catch (error) {
    return null
  }
}

export const store = reactive({
  /** 当前登录态：{ username, role, displayName } */
  session: readSession(),
  /**
   * 数据来源：
   * - 'mock'：本地种子（Vite 开发预览、单文件 HTML）
   * - 'api' ：真实后端（页面由 Spring Boot 托管时自动启用）
   * 页面代码不区分这两种模式，只读 store.data。
   */
  mode: 'api',
  backendReady: true,
  booting: false,
  teacherSemester: '',
  teacherCourses: [],
  teacherSemesters: [],
  /** 学生成绩汇总（来自 /api/student/grades 的 summary） */
  studentSummary: null,
  /** 可变的 MOCK 数据（唯一事实源；页面不各自持有一份） */
  data: { courses: [], classes: [], semesters: [], changes: [], unassigned: [], accounts: [] },
  /** 顶栏消息 / 操作反馈 */
  toasts: [],
  /** 原型开关：下一次登录模拟请求失败（在状态面板里切换） */
  simulateFailure: false,
  /** 当前选择：工作台批次、学期 */
  selected: { klass: '计算机2101', course: 'CS101' },
  semesterId: '2026-1',
})

let toastSeq = 0

export function notify(message, tone = 'info', { sticky = false } = {}) {
  const id = ++toastSeq
  store.toasts.push({ id, message, tone })
  if (!sticky) {
    window.setTimeout(() => dismissToast(id), 4200)
  }
  return id
}

export function dismissToast(id) {
  const index = store.toasts.findIndex((t) => t.id === id)
  if (index >= 0) store.toasts.splice(index, 1)
}

export function resetData() {
  store.data = createSeed()
  store.selected = { klass: '计算机2101', course: 'CS101' }
  store.semesterId = '2026-1'
}

export function setSession(session) {
  store.session = session
  try {
    sessionStorage.setItem(SESSION_KEY, JSON.stringify(session))
  } catch (error) {
    /* 隐私模式下 sessionStorage 不可用时忽略：本轮仍是内存态 */
  }
}

export function clearSession() {
  store.session = null
  clearToken()
  try {
    sessionStorage.removeItem(SESSION_KEY)
  } catch (error) {
    /* 同上 */
  }
}

let logoutPending = false
export async function logoutSession() {
  if (logoutPending) return
  logoutPending = true
  try {
    if (store.mode === "api" && store.session) {
      const response = await post("/api/auth/logout")
      if (response.status !== 200 && response.status !== 401) notify("服务器未确认全设备退出", "error")
    }
  } finally {
    clearSession()
    logoutPending = false
  }
}

/* -------------------------- 查询辅助 -------------------------- */

export const courses = () => store.data.courses
export const classes = () => store.data.classes
export const changes = () => store.data.changes
export const statusChanges = () => store.data.statusChanges || []
export const semesters = () => store.data.semesters

export function findCourse(code) {
  return store.data.courses.find((c) => c.code === code) || store.data.courses[0]
}

export function findClass(name) {
  return store.data.classes.find((c) => c.name === name) || null
}

export function findBatch(code, klass) {
  const course = findCourse(code)
  if (!course) return null
  return course.batches.find((b) => b.klass === klass) || (store.mode === "mock" ? course.batches[0] : null) || null
}

export function rosterOf(klass) {
  return findClass(klass)?.students || []
}

export function allStudents() {
  return store.data.classes.flatMap((c) => c.students.map((s) => ({ ...s, klass: c.name })))
}

/** 变更记录只增不改：任何角色都不能编辑或删除已有的记录 */
export function pushChange({ target, change, from, to, reason, tone = 'sky', kind = 'score' }) {
  const now = new Date()
  const pad = (n) => String(n).padStart(2, '0')
  store.data.changes.unshift({
    time: `${now.getFullYear()}-${pad(now.getMonth() + 1)}-${pad(now.getDate())} ${pad(now.getHours())}:${pad(now.getMinutes())}`,
    who: store.session?.displayName || '王建国',
    target,
    change,
    from,
    to,
    reason,
    tone,
    kind,
  })
}

/** 学籍异动记录只增不改：MOCK 模式下与后端保持同一语义 */
export function pushStatusChange({ no, name, type, typeLabel, from, to, reason }) {
  const now = new Date()
  const pad = (n) => String(n).padStart(2, '0')
  if (!store.data.statusChanges) store.data.statusChanges = []
  store.data.statusChanges.unshift({
    id: `S${Date.now()}${store.data.statusChanges.length}`,
    no,
    name,
    type,
    typeLabel,
    from,
    to,
    reason,
    who: store.session?.displayName || '王建国',
    time: `${now.getFullYear()}-${pad(now.getMonth() + 1)}-${pad(now.getDate())} ${pad(now.getHours())}:${pad(now.getMinutes())}`,
  })
}

/**
 * 顶栏通知统一入口。
 * - API 模式：权威来自后端 /api/desk（由 t_seen 记录已读），跨设备同步；
 * - MOCK 模式：从本地种子推导，已读状态仅内存保存（不写 localStorage，避免跨设备口径分裂）。
 * 与 toast（操作反馈）分开；页面只读这里导出的函数，不再自行维护一套已读存储。
 */

import { ref } from 'vue'
import { desk, refreshDesk, seen } from './desk.js'
import { batchStats } from '../data/mock.js'
import { courses, semesters, store } from './store.js'

const mockRead = ref(new Set())

function teacherItems() {
  const list = []
  for (const c of courses()) {
    for (const b of c.batches || []) {
      const s = batchStats(b)
      if (b.status === 'empty') {
        list.push({
          id: `t:${c.code}:${b.klass}:empty`,
          title: `${c.code} × ${b.klass}`,
          text: '该班暂无学生，先去加课程成员',
          page: 'workspace',
          params: { course: c.code, klass: b.klass, focus: 'members' },
          rank: 500,
        })
      } else if (b.status === 'draft' && s.missing) {
        const all = s.missing === s.total
        list.push({
          id: `t:${c.code}:${b.klass}:missing`,
          title: `${c.code} × ${b.klass}`,
          text: all ? `全班 ${s.total} 人均未录入` : `还有 ${s.missing} 人未录入`,
          page: 'workspace',
          params: { course: c.code, klass: b.klass, focus: 'grades' },
          rank: (all ? 1000 : 0) + s.missing,
        })
      }
    }
  }
  return list.sort((a, b) => b.rank - a.rank)
}

function studentItems() {
  const current = semesters().find((s) => s.current) || semesters().find((s) => s.id === store.semesterId) || semesters()[0]
  if (!current) return []
  return (current.grades || [])
    .filter((g) => g.status === 'published')
    .map((g) => ({
      id: `s:${current.id}:${g.batchId || g.code}:published`,
      title: `${g.code} · ${g.name}${g.klass ? " · " + g.klass : ""}`,
      text: g.score === null || g.score === undefined ? '成绩已公布' : `成绩已公布：${g.score} 分`,
      page: 'my-grades',
      params: { semester: current.id, course: g.code },
      rank: typeof g.score === 'number' ? g.score : 0,
    }))
    .sort((a, b) => b.rank - a.rank)
}

/** 带已读标记的通知列表：API 模式取后端，MOCK 模式取本地推导 */
export function listNotifications() {
  if (store.mode === 'api') return desk.value?.items ?? []
  const raw = store.session?.role === 'student' ? studentItems() : teacherItems()
  return raw.map((item) => ({ ...item, read: mockRead.value.has(item.id) }))
}

export function unreadCount() {
  return listNotifications().filter((n) => !n.read).length
}

/** 标记单条已读：API 模式写 t_seen，MOCK 模式仅内存 */
export async function markRead(id) {
  if (store.mode === 'api') {
    await seen([{ id }])
    return
  }
  const next = new Set(mockRead.value)
  next.add(id)
  mockRead.value = next
}

/** 全部已读：API 模式写 t_seen，MOCK 模式仅内存 */
export async function markAllRead() {
  const items = listNotifications()
  if (store.mode === 'api') {
    await seen(items)
    return
  }
  const next = new Set(mockRead.value)
  for (const item of items) next.add(item.id)
  mockRead.value = next
}

export { refreshDesk, desk }

/**
 * 顶栏通知：从当前业务数据推导待办，已读状态按账号存在 localStorage。
 * 不接后端消息表；与 toast（操作反馈）分开。
 */

import { batchStats } from '../data/mock.js'
import { courses, semesters, store } from './store.js'

const READ_PREFIX = 'xjt.notif.read.v1.'

function username() {
  return store.session?.username || 'anonymous'
}

function readKey() {
  return READ_PREFIX + username()
}

function loadReadIds() {
  try {
    const raw = localStorage.getItem(readKey())
    const list = raw ? JSON.parse(raw) : []
    return new Set(Array.isArray(list) ? list : [])
  } catch (error) {
    return new Set()
  }
}

function saveReadIds(ids) {
  try {
    localStorage.setItem(readKey(), JSON.stringify([...ids]))
  } catch (error) {
    /* 隐私模式等场景忽略 */
  }
}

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
  // 学生通知：提醒「成绩已公布」；未公布不进列表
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

/** 带已读标记的通知列表 */
export function listNotifications() {
  const raw = store.session?.role === 'student' ? studentItems() : teacherItems()
  const read = loadReadIds()
  return raw.map((item) => ({ ...item, read: read.has(item.id) }))
}

export function unreadCount() {
  return listNotifications().filter((n) => !n.read).length
}

export function markRead(id) {
  const read = loadReadIds()
  read.add(id)
  saveReadIds(read)
}

export function markAllRead() {
  const read = loadReadIds()
  for (const item of listNotifications()) {
    read.add(item.id)
  }
  saveReadIds(read)
}

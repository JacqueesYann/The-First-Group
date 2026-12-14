import { reactive } from 'vue'

/**
 * 轻量 hash 路由（不引入 vue-router）
 * 地址形态：#/workspace?state=S13-草稿-有未录入&course=CS101
 * 状态 ID 放在 query 里，刷新与浏览器前进/后退都能精确回到同一状态。
 */

export const PAGES = ['login', 'teacher-home', 'classes', 'courses', 'workspace', 'my-grades', 'denied', 'directory']

export const route = reactive({ page: 'login', query: {}, key: 0 })
let historyGuard
export function guardHistory(check) {
  historyGuard = check
  return () => { if (historyGuard === check) historyGuard = undefined }
}
function historyChanged() {
  const prior = href(route.page, route.query)
  const next = parse()
  if (prior === href(next.page, next.query)) return
  if (historyGuard && !historyGuard()) {
    history.pushState({}, '', prior)
    return
  }
  sync()
}

function parse() {
  const raw = location.hash.replace(/^#\/?/, '')
  const [path, qs] = raw.split('?')
  const page = PAGES.includes(path) ? path : 'login'
  const query = {}
  new URLSearchParams(qs || '').forEach((value, key) => { query[key] = value })
  return { page, query }
}

export function sync() {
  const next = parse()
  route.page = next.page
  route.query = next.query
  route.key += 1
}

export function href(page, query = {}) {
  const params = new URLSearchParams()
  Object.entries(query).forEach(([key, value]) => {
    if (value !== undefined && value !== null && value !== '') params.set(key, value)
  })
  const qs = params.toString()
  return `#/${page}${qs ? `?${qs}` : ''}`
}

export function go(page, query = {}, { replace = false, keepScroll = false } = {}) {
  const target = href(page, query)
  const url = `${location.pathname}${location.search}${target}`
  try {
    if (replace) history.replaceState({}, '', url)
    else history.pushState({}, '', url)
  } catch (error) {
    // file:// 等受限环境：history API 不可用时退回直接改 hash
    location.hash = target
  }
  sync()
  if (!keepScroll) window.scrollTo({ top: 0 })
}

export function currentStateId() {
  return route.query.state || ''
}

export function startRouter() {
  if (!location.hash) go('login', {}, { replace: true })
  else sync()
  window.addEventListener('popstate', historyChanged)
  window.addEventListener('hashchange', historyChanged)
}

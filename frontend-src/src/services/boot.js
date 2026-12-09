/**
 * 应用启动的数据源决策。
 *
 * 顺序：探测同源 /api/health（含 Vite 代理到后端）→
 *   可达      → API 模式（真实后端 + 真实数据库）
 *   不可达    → MOCK 模式（原型行为完全不变）
 *
 * 若已存在登录态，启动时就按角色取一次真实数据；token 失效则清掉会话，
 * 由访问控制把用户导向「登录状态已过期」状态。
 */

import { clearToken } from './http.js'
import { detect, hydrate } from './remote.js'
import { clearSession, store } from './store.js'

export async function boot() {
  const online = await detect()
  if (!online) {
    store.mode = 'mock'
    return 'mock'
  }

  store.mode = 'api'
  if (!store.session) return 'api'

  const res = await hydrate()
  if (res && res.status >= 400) {
    clearSession()
    clearToken()
  }
  return 'api'
}

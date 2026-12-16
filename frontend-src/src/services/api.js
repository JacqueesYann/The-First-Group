/**
 * MOCK 服务层
 *
 * 职责边界（接 MySQL 后不改变）：
 * - 这里负责「数据 + 延迟 + 结果」，页面只消费结果并呈现状态。
 * - 判定一律在这里做，页面不得另写账号/成绩判定逻辑。
 *
 * 登录响应形状刻意与 PPT 的接口契约 v1.2 对齐：
 *   { status: 200 | 400 | 401 | 500, code, message, data }
 * 后续把本文件整体换成真实 fetch 即可，页面组件不用改。
 */

import { store } from './store.js'
import { post, setToken } from './http.js'

export const wait = (ms) => new Promise((resolve) => { window.setTimeout(resolve, ms) })

/** POST /api/login —— API 模式下打真实接口，MOCK 模式下在本地判定 */
export async function login({ username, password }, { simulateFailure = false, latency = 900 } = {}) {
  if (!username || !password) {
    return { status: 400, code: 'BAD_REQUEST', message: '请先填写登录名与口令。', data: null }
  }

  if (store.mode === 'api') {
    const res = await post('/api/auth/login', { username, password })
    if (res.status !== 200) return res
    setToken(res.data?.token)
    return {
      status: 200,
      code: 'OK',
      message: res.message || '登录成功',
      data: {
        username: res.data.username,
        role: res.data.role,
        displayName: res.data.displayName,
        mustChangePassword: !!res.data?.mustChangePassword,
      },
    }
  }

  await wait(latency)

  if (simulateFailure) {
    return { status: 500, code: 'SIMULATED_FAILURE', message: '请求失败：服务暂时不可用，请稍后重试。', data: null }
  }

  // 账号来自 MOCK 仓库，不在页面里比对
  const account = store.data.accounts.find((a) => a.username === username)
  if (!account || account.password !== password) {
    return { status: 401, code: 'INVALID_CREDENTIALS', message: '登录名或口令不正确，请重新输入。', data: null }
  }
  if (account.status === 'disabled') {
    return { status: 401, code: 'ACCOUNT_DISABLED', message: '该账号已停用，请联系教学管理员恢复。', data: null }
  }

  return {
    status: 200,
    code: 'OK',
    message: '登录成功',
    data: { username: account.username, role: account.role, displayName: account.displayName },
  }
}

/**
 * 页面级 MOCK 装载：模拟一次取数。
 * mode = 'loading' 时不 resolve（骨架一直可见，用于展示加载状态）；
 * mode = 'error'   时 reject（页面呈现失败态与重试）；
 * 其余 resolve。
 */
export function load(resource, mode = 'ok') {
  if (mode === 'loading') return new Promise(() => {})
  if (mode === 'error') {
    return wait(620).then(() => Promise.reject(new Error(`${resource} 加载失败：网络或服务异常。`)))
  }
  return wait(360).then(() => ({ ok: true }))
}

export const api = { login, load }

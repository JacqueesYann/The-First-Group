/**
 * 极薄的 fetch 封装。
 *
 * 只有一个目的：把真实后端的 HTTP 响应，归一化成和 MOCK 完全一致的
 * `{ status, code, message, data }`，这样页面里的判定和提示代码一行都不用改。
 *
 * 后端契约（docs/api-contract.md）：HTTP 状态码表达结果，body 恒为
 * `{ code, message, data }`，所以 status 直接取 HTTP 状态码即可。
 */

const TOKEN_KEY = 'xjt.token.v1'

export function getToken() {
  try {
    return sessionStorage.getItem(TOKEN_KEY) || ''
  } catch (error) {
    return ''
  }
}

export function setToken(token) {
  try {
    if (token) sessionStorage.setItem(TOKEN_KEY, token)
    else sessionStorage.removeItem(TOKEN_KEY)
  } catch (error) {
    /* 隐私模式：忽略，本轮仍是内存态 */
  }
}

export function clearToken() {
  setToken('')
}

/** 空响应（204、或非 JSON）也要给出可读错误，不能让页面拿到 undefined */
const BAD_RESPONSE = (status) => ({
  status,
  code: 'BAD_RESPONSE',
  message: `服务返回了无法解析的内容（HTTP ${status}）。`,
  data: null,
})

export async function request(method, path, body, { contentType = "application/json", responseType = "json" } = {}) {
  const headers = { Accept: responseType === 'csv' ? 'text/csv, application/json' : 'application/json' }
  const token = getToken()
  if (token) headers.Authorization = `Bearer ${token}`
  if (body !== undefined) headers['Content-Type'] = contentType

  let response
  try {
    response = await fetch(path, {
      method,
      headers,
      body: contentType === "application/json" && body !== undefined ? JSON.stringify(body) : body,
      cache: 'no-store',
    })
  } catch (error) {
    return {
      status: 0,
      code: 'NETWORK_ERROR',
      message: `无法连接后端服务，请确认后端已启动（${location.host}）。`,
      data: null,
    }
  }

  if (response.ok && responseType === "csv" && response.headers.get("Content-Type")?.includes("text/csv")) {
    try {
      return { status: response.status, code: "OK", data: await response.blob() }
    } catch {
      return BAD_RESPONSE(response.status)
    }
  }

  let payload = null
  try {
    payload = await response.json()
  } catch (error) {
    payload = null
  }
  if (!payload || typeof payload !== 'object') {
    return BAD_RESPONSE(response.status)
  }
  return {
    status: response.status,
    code: payload.code || (response.ok ? 'OK' : 'ERROR'),
    message: payload.message || '',
    data: payload.data === undefined ? null : payload.data,
  }
}

export const get = (path) => request('GET', path)
export const post = (path, body) => request('POST', path, body ?? {})
export const put = (path, body) => request('PUT', path, body ?? {})
export const patch = (path, body) => request('PATCH', path, body ?? {})
export const del = (path) => request('DELETE', path)

/** 路径里的中文（班级名、课名）必须编码，否则 fetch 会抛 TypeError */
export const seg = (value) => encodeURIComponent(String(value))

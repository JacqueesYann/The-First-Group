import { get } from './http.js'
import { detect, hydrate } from './remote.js'
import { clearSession, resetData, setSession, store } from './store.js'

export async function boot() {
  const mock = import.meta.env.DEV && new URLSearchParams(location.search).get('mock') === '1'
  store.mode = mock ? 'mock' : 'api'
  if (mock) {
    resetData()
    return
  }
  store.booting = true
  try {
    store.backendReady = await detect()
    if (!store.backendReady || !store.session) return
    const me = await get('/api/auth/me')
    if (me.status === 401) clearSession()
    else if (me.status !== 200) store.backendReady = false
    else {
      setSession(me.data)
      if (!me.data.mustChangePassword) {
        const loaded = await hydrate()
        store.backendReady = loaded?.status === 200
      }
    }
  } finally {
    store.booting = false
  }
}

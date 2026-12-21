import {ref, watch} from 'vue'
import {store} from './store.js'
import {get, post, seg} from './http.js'

export const desk = ref(null)
let sequence = 0
export async function refreshDesk() {
  const id = ++sequence
  if (!store.session || store.mode !== 'api') return
  const result = await get('/api/desk?term=' + seg(store.teacherSemester || ''))
  if (id === sequence) desk.value = result.status === 200 ? result.data : null
}

export async function seen(items) {
  const keys = items.filter(x => !x.read).map(x => x.id)
  while (keys.length) {
    const res = await post('/api/desk/read', keys.splice(0, 500))
    if (res.status !== 200) break
  }
  await refreshDesk()
}
watch(() => [store.session,store.teacherSemester,store.mode], () => {
  desk.value = null
  refreshDesk()
})

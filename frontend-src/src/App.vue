<script setup>
import { computed, onMounted, ref, watch } from 'vue'
import LoginPage from './pages/LoginPage.vue'
import TeacherHomePage from './pages/TeacherHomePage.vue'
import ClassesPage from './pages/ClassesPage.vue'
import CoursesPage from './pages/CoursesPage.vue'
import WorkspacePage from './pages/WorkspacePage.vue'
import MyGradesPage from './pages/MyGradesPage.vue'
import DeniedPage from './pages/DeniedPage.vue'
import DirectoryPage from './pages/DirectoryPage.vue'
import StateSwitcher from './components/StateSwitcher.vue'
import ToastHost from './components/ToastHost.vue'
import { byId, titleFor } from './state/registry.js'
import { go, route, startRouter } from './services/router.js'
import { logoutSession, resetData, setSession, store } from './services/store.js'
import { post, setToken } from './services/http.js'
import { hydrate } from './services/remote.js'
import { boot } from './services/boot.js'

const MAP = {
  login: LoginPage,
  'teacher-home': TeacherHomePage,
  classes: ClassesPage,
  courses: CoursesPage,
  workspace: WorkspacePage,
  'my-grades': MyGradesPage,
  denied: DeniedPage,
  directory: DirectoryPage,
}

/** 当前页对应的注册状态（只有 ?state= 命中且属于本页时才算） */
const state = computed(() => {
  const id = route.query.state
  if (!id) return null
  const found = byId(id)
  return found && found.page === route.page ? found : null
})

/**
 * API 模式（页面由后端托管）下不启用原型状态预设：
 * 那些预设会直接改内存数据来"造"出状态，在真实数据源里等于伪造数据。
 * MOCK 模式（原型）行为完全不变。
 */
const prototype = computed(() => store.mode !== 'api')

/** 访问控制：未登录 → 被拦截登录态；角色不符 → 统一拒绝（不暴露资源是否存在） */
const view = computed(() => {
  const page = route.page
  if (page === 'login' || page === 'directory' || page === 'denied') return { page }
  const need = page === 'my-grades' ? 'student' : 'teacher'
  if (!store.session) return { page: 'login', redirect: 'expired', from: page }
  if (store.session.role !== need) return { page: 'denied', redirect: 'denied', from: page }
  return { page }
})

const mustChange = computed(() => store.mode === 'api' && store.session?.mustChangePassword)
const oldPassword = ref('')
const newPassword = ref('')
const passwordError = ref('')
const changing = ref(false)

async function changeInitialPassword() {
  if (changing.value) return
  changing.value = true
  passwordError.value = ''
  try {
    const response = await post('/api/auth/password', {
      oldPassword: oldPassword.value, newPassword: newPassword.value,
    })
    if (response.status !== 200) {
      passwordError.value = response.message
      return
    }
    setToken(response.data.token)
    setSession({ ...store.session, mustChangePassword: false })
    oldPassword.value = ''
    newPassword.value = ''
    const loaded = await hydrate()
    store.backendReady = loaded?.status === 200
    go(store.session.role === 'student' ? 'my-grades' : 'teacher-home')
  } finally {
    changing.value = false
  }
}

const pageComponent = computed(() => MAP[view.value.page])
const pageState = computed(() => (prototype.value && view.value.page === route.page ? state.value : null))
const backendAddress = window.location.host

function applyTitle() {
  if (route.page === 'directory') {
    document.title = '原型状态目录 · 学绩台'
    return
  }
  document.title = titleFor(route.page, state.value)
}

onMounted(() => {
  startRouter()
  applyTitle()
})

// 换页只更新标题，不重置数据（跨页面操作要保持一致）
watch(() => [route.page, route.query.state], applyTitle)

// 通过状态切换器进入某个状态时，把 MOCK 数据恢复成种子，避免状态互相污染
watch(() => route.query.state, () => {
  if (prototype.value) resetData()
})

// 被拦截的访问：把地址改成可刷新、可回退的登录/拒绝地址
watch(view, (v) => {
  if (v.redirect === 'expired') {
    // 原型用状态预设表达"登录已过期"；API 模式用查询参数，页面文案一致
    if (prototype.value) go('login', { state: 'S02-登录已过期-被拦截进入', from: v.from }, { replace: true })
    else go('login', { expired: '1', from: v.from }, { replace: true })
  } else if (v.redirect === 'denied') {
    go('denied', { state: 'S03-越权与资源不存在-统一拒绝', from: v.from }, { replace: true })
  }
}, { immediate: true })
</script>

<template>
<main v-if="!store.backendReady" class="notice" role="alert">
    <h1>后端暂时不可用</h1>
    <button class="btn btn-primary" :disabled="store.booting" @click="boot">重试连接</button>
  </main>
  <form v-else-if="mustChange" class="notice" @submit.prevent="changeInitialPassword">
    <h1>修改初始口令</h1>
    <p>修改后可继续使用学绩台。</p>
    <label>原口令 <input v-model="oldPassword" type="password" autocomplete="current-password" required></label>
    <label>新口令 <input v-model="newPassword" type="password" autocomplete="new-password" required minlength="6" maxlength="32"></label>
    <p v-if="passwordError" role="alert">{{ passwordError }}</p>
    <button class="btn btn-primary" :disabled="changing">保存新口令</button>
    <button type="button" class="btn btn-ghost" :disabled="changing" @click="logoutSession">退出登录</button>
  </form>
  <component
    v-else
    :is="pageComponent"
    :key="`${view.page}|${route.query.state || ''}`"
    :state="pageState"
    :query="route.query"
  />
  <ToastHost />
  <!-- 原型状态切换器只在 MOCK 模式出现：API 模式下页面不接受"造状态"的操作 -->
  <StateSwitcher
    v-if="prototype && route.page !== 'directory' && route.page !== 'denied'"
    :page="route.page"
    :state="state"
  />
  <span v-else-if="!prototype" class="datasource-badge" title="页面数据来自 Spring Boot 后端与 H2/MySQL 数据库">
    <i></i>真实后端 · {{ backendAddress }}
  </span>
</template>

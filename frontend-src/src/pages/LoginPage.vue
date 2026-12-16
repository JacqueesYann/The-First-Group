<script setup>
import { computed, reactive, ref, watch } from 'vue'
import Icon from '../components/Icon.vue'
import BrandMark from '../components/BrandMark.vue'
import { api } from '../services/api.js'
import { go } from '../services/router.js'
import { clearSession, notify, setSession, store } from '../services/store.js'
import { hydrate } from '../services/remote.js'
import { plainText } from '../services/text.js'

const props = defineProps({
  state: { type: Object, default: null },
  query: { type: Object, default: () => ({}) },
})

const creds = reactive({ username: '', password: '' })
const errors = reactive({ username: '', password: '' })
const phase = ref('initial')
const status = reactive({ tone: '', text: '' })
const identity = ref(null)
const fromPage = ref('')
const autoEnter = ref(false)
const showPassword = ref(false)

const PAGE_LABEL = {
  workspace: '课程工作台', classes: '班级与学生', courses: '我的课程',
  'teacher-home': '教师首页', 'my-grades': '我的成绩',
}

const busy = computed(() => phase.value === 'pending')
const showSuccess = computed(() => phase.value === 'success')

function setStatus(tone, text) {
  status.tone = tone
  status.text = text
}

function preset(p) {
  phase.value = 'initial'
  identity.value = null
  errors.username = ''
  errors.password = ''
  setStatus('', '')
  creds.username = ''
  creds.password = ''
  showPassword.value = false
  autoEnter.value = false
  fromPage.value = props.query.from || ''

  switch (p) {
    case 'pending':
      creds.username = 'T0012'
      creds.password = '123456'
      phase.value = 'pending'
      setStatus('info', '正在验证登录信息，请稍候…')
      break
    case 'invalid':
      creds.username = 'T0012'
      creds.password = '654321'
      phase.value = 'initial'
      errors.username = '请核对登录名'
      errors.password = '请核对口令'
      setStatus('error', '登录名或口令不正确，请重试。')
      break
    case 'disabled':
      creds.username = '20230110'
      creds.password = '123456'
      setStatus('error', '该账号已停用，请联系教学管理员。')
      break
    case 'fail':
      creds.username = 'T0012'
      creds.password = '123456'
      setStatus('error', '服务暂时不可用，请稍后重试。')
      break
    case 'success':
      identity.value = { username: 'T0012', role: 'teacher', displayName: '王建国' }
      phase.value = 'success'
      break
    case 'expired':
      phase.value = 'initial'
      setStatus('info', `登录已过期，请重新登录。`)
      break
    default:
      break
  }
}

watch(() => props.state, (s) => preset(s?.preset?.phase || 'initial'), { immediate: true })

/**
 * API 模式下访问控制用 ?expired=1 表达「登录已过期」（原型用状态预设 S02）。
 * 文案与原型保持一致，不因为换了数据源而少一句提示。
 */
watch(() => props.query?.expired, (expired) => {
  if (!expired) return
  fromPage.value = props.query.from || ''
  phase.value = 'initial'
  setStatus('info', `登录已过期，请重新登录。`)
}, { immediate: true })

const statusIcon = computed(() => (status.tone === 'error' ? 'alert' : status.tone === 'warn' ? 'info' : 'lock'))

async function submit() {
  if (busy.value) return
  errors.username = creds.username.trim() ? '' : '请输入登录名'
  errors.password = creds.password.trim() ? '' : '请输入口令'
  if (errors.username || errors.password) {
    setStatus('warn', '请填写学号或工号及口令。')
    return
  }

  phase.value = 'pending'
  setStatus('info', '正在验证登录信息，请稍候…')
  const result = await api.login(
    { username: creds.username.trim(), password: creds.password.trim() },
    { simulateFailure: store.simulateFailure },
  )

  if (result.status !== 200) {
    phase.value = 'initial'
    if (result.code === 'INVALID_CREDENTIALS') {
      errors.username = '请核对登录名'
      errors.password = '请核对口令'
      setStatus('error', result.message)
    } else if (result.code === 'ACCOUNT_DISABLED') {
      setStatus('error', result.message)
    } else {
      setStatus('error', result.message || '暂时无法登录，请稍后重试。')
    }
    return
  }

  identity.value = result.data
  setSession(result.data)

  // API 模式：登录成功后先把真实数据拉进 store，页面进来就有数据，不会先闪一屏空表
  if (store.mode === 'api' && result.data.mustChangePassword) return
  if (store.mode === 'api') {
    phase.value = 'pending'
    setStatus('info', '登录成功，正在加载你的数据…')
    const loaded = await hydrate()
    if (loaded && loaded.status !== 200) {
      phase.value = 'initial'
      clearSession()
      identity.value = null
      setStatus('error', loaded.message || '数据加载失败，请重试。')
      return
    }
  }

  phase.value = 'success'
  autoEnter.value = true
  setStatus('', '')
  notify(`欢迎回来，${result.data.displayName}`, 'ok')
  const home = result.data.role === 'student' ? 'my-grades' : 'teacher-home'
  if (store.mode === 'api') enter(home)
  else window.setTimeout(() => enter(home), 1200)
}

function enter(page) {
  if (identity.value && identity.value.role === 'student' && page === 'teacher-home') return
  if (identity.value && identity.value.role === 'teacher' && page === 'my-grades') return
  const teacherPage = ['teacher-home', 'classes', 'courses', 'workspace'].includes(fromPage.value)
  go(page === 'teacher-home' && teacherPage ? fromPage.value : page, {}, { replace: true })
}

function resetFeedback() {
  errors.username = ''
  errors.password = ''
  setStatus('', '')
}

function fillAs(kind) {
  creds.username = kind === 'teacher' ? 'T0012' : '20230101'
  creds.password = '123456'
  errors.username = ''
  errors.password = ''
  showPassword.value = false
  setStatus('info', '已填入演示账号，请点击登录。')
}
</script>

<template>
  <main class="login-page">
    <section class="login-card" aria-labelledby="login-product">
      <header class="login-heading">
        <BrandMark />
        <h1 id="login-product">学绩台</h1>
        <p v-if="!showSuccess">使用学校分配的学号或工号登录</p>
      </header>

      <div v-if="showSuccess" class="signed-in">
        <Icon name="checkCircle" :size="28" />
        <h2>欢迎回来，{{ identity.displayName }}</h2>
        <p role="status">{{ identity.role === 'student' ? '学生' : '教师' }} · {{ identity.username }}{{ autoEnter ? ' · 正在进入…' : '' }}</p>
        <button v-if="identity.role === 'teacher'" class="btn btn-primary login-submit" @click="enter('teacher-home')">
          进入{{ PAGE_LABEL[fromPage] && fromPage !== 'my-grades' ? PAGE_LABEL[fromPage] : '教师首页' }}
        </button>
        <button v-if="identity.role === 'student'" class="btn btn-primary login-submit" @click="enter('my-grades')">查看我的成绩</button>
      </div>

      <template v-else>
        <form class="login-form" novalidate :aria-busy="busy" @submit.prevent="submit">
          <div class="field">
            <label for="login-name">学号或工号</label>
            <div class="input" :class="{ error: errors.username }">
              <Icon name="user" :size="18" />
              <input id="login-name" v-model="creds.username" autocomplete="username"
                autocapitalize="none" spellcheck="false" placeholder="请输入登录名" required
                :disabled="busy" :aria-invalid="!!errors.username"
                :aria-describedby="errors.username ? 'login-feedback' : undefined"
                @input="resetFeedback">
            </div>
          </div>
          <div class="field">
            <label for="login-pass">口令</label>
            <div class="input" :class="{ error: errors.password }">
              <Icon name="lock" :size="18" />
              <input id="login-pass" v-model="creds.password" :type="showPassword ? 'text' : 'password'"
                autocomplete="current-password" placeholder="请输入口令" required
                :disabled="busy" :aria-invalid="!!errors.password"
                :aria-describedby="errors.password ? 'login-feedback' : undefined"
                @input="resetFeedback">
              <button class="login-reveal" type="button" :disabled="busy"
                :aria-label="showPassword ? '隐藏口令' : '显示口令'" :aria-pressed="showPassword"
                @click="showPassword = !showPassword">
                <Icon name="eye" :size="19" />
              </button>
            </div>
          </div>
          <button class="btn btn-primary login-submit" type="submit" :disabled="busy">
            <template v-if="busy"><span class="spinner" aria-hidden="true" />{{ identity ? '正在加载数据…' : '正在验证…' }}</template>
            <template v-else>登录</template>
          </button>
        </form>
        <div id="login-feedback" role="status" aria-live="polite" aria-atomic="true">
          <p v-if="busy" class="login-sr">{{ status.text }}</p>
          <p v-else-if="status.text" class="login-feedback" :class="status.tone">
            <Icon :name="statusIcon" :size="16" />{{ plainText(status.text) }}
          </p>
        </div>
        <details class="login-help">
          <summary>无法登录？<Icon name="chevronDown" :size="14" /></summary>
          <p>本系统仅供校内师生使用。学生账号请联系任课教师，教师账号或停用问题请联系教学管理员。</p>
        </details>
        <div v-if="store.mode === 'mock'" class="demo-options">
          <span>演示账号</span>
          <button type="button" :disabled="busy" @click="fillAs('teacher')">教师</button>
          <button type="button" :disabled="busy" @click="fillAs('student')">学生</button>
        </div>
      </template>
    </section>
  </main>
</template>

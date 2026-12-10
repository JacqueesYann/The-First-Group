<script setup>
import { computed, reactive, ref, watch } from 'vue'
import Icon from '../components/Icon.vue'
import { api } from '../services/api.js'
import { go } from '../services/router.js'
import { clearSession, notify, setSession, store } from '../services/store.js'
import { hydrate } from '../services/remote.js'
import { plainText } from '../services/text.js'

const props = defineProps({
  state: { type: Object, default: null },
  query: { type: Object, default: () => ({}) },
})

const FEATURES = [
  { icon: 'layers', tone: 'tone-primary', title: '统一存放', text: '成绩不再散落在本地文件' },
  { icon: 'save', tone: 'tone-peach', title: '过程可中断', text: '随时阶段性保存，下次续录' },
  { icon: 'checkCircle', tone: 'tone-mint', title: '结果可确认', text: '按课程 × 班级定稿公布' },
  { icon: 'shield', tone: 'tone-lavender', title: '权限可追溯', text: '服务端鉴权，改动全程留痕' },
]

const creds = reactive({ username: '', password: '' })
const errors = reactive({ username: '', password: '' })
const phase = ref('initial')
const status = reactive({ tone: '', text: '' })
const identity = ref(null)
const fromPage = ref('')
const autoEnter = ref(false)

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
  autoEnter.value = false
  fromPage.value = props.query.from || ''

  switch (p) {
    case 'pending':
      creds.username = 'T0012'
      creds.password = '123456'
      phase.value = 'pending'
      setStatus('info', '正在验证登录信息，请稍候…（等待期间按钮禁用，已输入内容不会丢失）')
      break
    case 'invalid':
      creds.username = 'T0012'
      creds.password = '654321'
      phase.value = 'initial'
      errors.username = '请核对登录名'
      errors.password = '请核对口令'
      setStatus('error', '登录名或口令不正确，请重新输入。系统不会凭账号格式推断身份，也不会进入任何业务页面。')
      break
    case 'disabled':
      creds.username = '20230110'
      creds.password = '123456'
      setStatus('error', '该账号（20230110）已停用，请联系教学管理员恢复后再登录。停用账号不会进入工作台。')
      break
    case 'fail':
      creds.username = 'T0012'
      creds.password = '123456'
      setStatus('error', '请求失败：服务暂时不可用，请稍后重试。这与「凭据错误」是两种不同结果——本次请求根本没有走到账号比对；输入已保留，可直接重试。')
      break
    case 'success':
      identity.value = { username: 'T0012', role: 'teacher', displayName: '王建国' }
      phase.value = 'success'
      break
    case 'expired':
      phase.value = 'initial'
      setStatus('info', `登录状态已过期，需要重新登录。目标页面「${PAGE_LABEL[fromPage.value] || '课程工作台'}」不会显示任何数据，登录成功后将回到该页面。`)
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
  setStatus('info', `登录状态已过期，需要重新登录。目标页面「${PAGE_LABEL[fromPage.value] || '课程工作台'}」不会显示任何数据，登录成功后将回到该页面。`)
}, { immediate: true })

const statusIcon = computed(() => (status.tone === 'error' ? 'alert' : status.tone === 'warn' ? 'info' : 'lock'))

async function submit() {
  if (busy.value) return
  errors.username = creds.username.trim() ? '' : '请输入登录名'
  errors.password = creds.password.trim() ? '' : '请输入口令'
  if (errors.username || errors.password) {
    setStatus('warn', '请先填写所有必填项：登录名与口令都不能为空。')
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
      setStatus('error', `${result.message}（${result.code}）`)
    }
    notify(result.message, 'error')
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
  window.setTimeout(() => enter(result.data.role === 'student' ? 'my-grades' : 'teacher-home'), 1200)
}

function enter(page) {
  if (identity.value && identity.value.role === 'student' && page === 'teacher-home') return
  if (identity.value && identity.value.role === 'teacher' && page === 'my-grades') return
  const target = fromPage.value && page !== 'my-grades' ? fromPage.value : page
  go(target)
}

function fillAs(kind) {
  creds.username = kind === 'teacher' ? 'T0012' : '20230101'
  creds.password = '123456'
  errors.username = ''
  errors.password = ''
  setStatus('warn', `演示入口只填入 ${creds.username} / 123456 并走同一个认证入口，不跳过凭据校验。`)
}
</script>

<template>
  <main class="login-page">
    <div class="login-card card">
      <!-- 左栏：品牌、预览、功能点 -->
      <section class="login-hero">
        <div class="brand"><span class="brand-mark"><Icon name="cap" :size="20" /></span>学绩台</div>
        <div class="hero-copy">
          <h1>高校学生成绩管理系统</h1>
          <p>统一存放 · 过程可中断 · 结果可确认 · 权限可追溯</p>
        </div>

        <div class="hero-visual" aria-hidden="true">
          <div class="hv-card hv-main">
            <div class="hv-head"><span class="panel-title">成绩录入 · 计算机2101</span><span class="pill pill-draft">草稿</span></div>
            <div class="hv-row"><span>李明</span><b>88</b></div>
            <div class="hv-row"><span>刘洋</span><b class="fail">55</b></div>
            <div class="hv-row"><span>陈静</span><span class="missing-chip">未录入</span></div>
            <div class="hv-row"><span>赵磊</span><b>0</b></div>
          </div>
          <div class="hv-card hv-kpi">
            <span class="kpi-icon tone-mint"><Icon name="checkCircle" :size="22" /></span>
            <div>
              <div class="kpi-label">已确认批次</div>
              <div class="kpi-value">2<small>/ 8</small></div>
            </div>
          </div>
          <div class="hv-card hv-note">
            <span class="kpi-icon tone-peach"><Icon name="history" :size="20" /></span>
            <div>
              <b>成绩 58 → 55</b>
              <div class="kpi-note">王建国 · 15:42 · 录入时更正</div>
            </div>
          </div>
        </div>

        <ul class="hero-features">
          <li v-for="f in FEATURES" :key="f.title">
            <span class="kpi-icon" :class="f.tone"><Icon :name="f.icon" :size="18" /></span>
            <div><b>{{ f.title }}</b><span>{{ f.text }}</span></div>
          </li>
        </ul>
      </section>

      <!-- 右栏：登录表单 / 成功分流 -->
      <section class="login-form">
        <div class="login-form-inner">
          <template v-if="showSuccess">
            <div class="login-success">
              <span class="mark"><Icon name="checkCircle" :size="30" /></span>
              <h2>欢迎回来，{{ identity.displayName }}</h2>
              <p>登录验证成功 · 原型状态「成功 · 按角色分流」<span v-if="autoEnter">，正在进入工作台…</span></p>
            </div>
            <div class="route-cards">
              <button
                class="route-card"
                type="button"
                :disabled="identity.role !== 'teacher'"
                @click="enter('teacher-home')"
              >
                <span class="kpi-icon tone-primary"><Icon name="book" :size="18" /></span>
                <div><b>教师 → 教师首页</b><span>顶栏 + 左侧导航 + 课程 × 班级录入进度</span></div>
                <Icon name="chevronRight" :size="18" class="go" />
              </button>
              <button
                class="route-card"
                type="button"
                :disabled="identity.role !== 'student'"
                @click="enter('my-grades')"
              >
                <span class="kpi-icon tone-rose"><Icon name="award" :size="18" /></span>
                <div><b>学生 → 我的成绩</b><span>只看自己的已公布成绩，草稿不显示</span></div>
                <Icon name="chevronRight" :size="18" class="go" />
              </button>
            </div>
            <div class="notice login-tip" style="margin-top: 20px">
              <Icon name="info" :size="16" />
              <span>{{ identity.role === 'teacher' ? '教师账号 T0012 进入教师首页' : '学生账号 20230101 进入我的成绩' }}；身份来自认证结果，不按登录名格式推断；口令不出现在成功页、日志或提示文案中。</span>
            </div>
          </template>

          <template v-else>
            <h2>欢迎登录</h2>
            <p class="page-sub">使用学号或工号登录，系统将按身份进入对应工作台</p>

            <form novalidate @submit.prevent="submit">
              <div class="field">
                <label for="login-name">登录名（学号 / 工号）</label>
                <div class="input" :class="{ error: errors.username }">
                  <Icon name="user" :size="18" />
                  <input
                    id="login-name"
                    v-model="creds.username"
                    autocomplete="username"
                    placeholder="请输入登录名"
                    :disabled="busy"
                    :aria-invalid="!!errors.username"
                    @input="errors.username = ''"
                  >
                </div>
                <div v-if="errors.username" class="field-error" role="alert">{{ errors.username }}</div>
              </div>

              <div class="field">
                <label for="login-pass">口令</label>
                <div class="input" :class="{ error: errors.password }">
                  <Icon name="key" :size="18" />
                  <input
                    id="login-pass"
                    v-model="creds.password"
                    type="password"
                    autocomplete="current-password"
                    placeholder="请输入口令"
                    :disabled="busy"
                    :aria-invalid="!!errors.password"
                    @input="errors.password = ''"
                  >
                </div>
                <div v-if="errors.password" class="field-error" role="alert">{{ errors.password }}</div>
              </div>

              <button class="btn btn-primary btn-block login-submit" type="submit" :disabled="busy">
                <template v-if="busy"><span class="spinner" style="border-color: rgba(255,255,255,.45); border-top-color: #fff" /> 正在验证…</template>
                <template v-else>登录 <Icon name="arrowRight" :size="18" /></template>
              </button>
            </form>

            <div v-if="status.text" class="login-status" :class="status.tone" role="status" aria-live="polite">
              <Icon :name="statusIcon" :size="16" />
              <span>{{ plainText(status.text) }}</span>
            </div>

            <div class="notice login-tip">
              <Icon name="info" :size="16" />
              <span>本系统仅限校内师生使用；教师账号由管理员创建，学生账号由教师创建，不提供自助注册。</span>
            </div>

            <div class="demo-split"><span>原型演示</span></div>
            <div class="demo-entries">
              <button class="demo-entry" type="button" @click="fillAs('teacher')">
                <span class="kpi-icon tone-primary"><Icon name="book" :size="18" /></span>
                <div><b>以教师身份进入</b><span>王建国 · T0012</span></div>
                <Icon name="chevronRight" :size="18" />
              </button>
              <button class="demo-entry" type="button" @click="fillAs('student')">
                <span class="kpi-icon tone-rose"><Icon name="award" :size="18" /></span>
                <div><b>以学生身份进入</b><span>李明 · 20230101</span></div>
                <Icon name="chevronRight" :size="18" />
              </button>
            </div>
            <p class="panel-hint" style="margin-top: 10px">演示入口只填充账号并触发同一认证请求，不是免校验通道。</p>
          </template>
        </div>
      </section>
    </div>
  </main>
</template>

<script setup>
import { computed, defineAsyncComponent, ref, watch, nextTick } from 'vue'
import { vModal } from '../components/modal.js'
import Icon from '../components/Icon.vue'
import AppShell from '../components/AppShell.vue'
import { api } from '../services/api.js'
import { go, route } from '../services/router.js'
import { logoutSession, notify, semesters, store } from '../services/store.js'
import { PASS_LINE, student } from '../data/mock.js'
import { plainText } from '../services/text.js'
import { downloadTranscript, myReviews, submitReview as submitReviewApi } from '../services/remote.js'

const GradeCharts = defineAsyncComponent(() => import('../components/GradeCharts.vue'))
const props = defineProps({ state: { type: Object, default: null } })

const variant = computed(() => props.state?.preset?.variant || 'default')

const CREDITS = { CS101: 3, CS102: 3, CS201: 2, CS202: 2, CS203: 3, GE101: 2 }
const CLASS_AVERAGE = 72.3

const semesterId = ref(semesters().find((s) => s.current)?.id || semesters()[0]?.id || '')
const filters = { all:'全部', published:'已公布', pending:'待公布', pass:'及格', fail:'不及格' }
const previous = computed(() => semesters().find(s => s.id !== semesterId.value && s.grades?.length))
const filter = ref('all')
const query = ref('')
const sortKey = ref('score')
const sortDir = ref('desc')
const loading = ref(false)
const error = ref('')
const banner = ref(null)

const semester = computed(() => semesters().find((s) => s.id === semesterId.value) || semesters()[0])

const list = computed(() => {
  const grades = semester.value?.grades || []
  if (semester.value?.id !== (semesters().find(s => s.current) || semesters()[0])?.id) return grades
  if (variant.value === 'empty') return []
  if (variant.value === 'allpending') return grades.map((g) => ({ ...g, status: 'pending', score: null }))
  return grades
})

const isPub = (g) => g.status === 'published'
const published = computed(() => list.value.filter(isPub))
const pending = computed(() => list.value.filter((g) => !isPub(g)))
const passed = computed(() => published.value.filter(g => g.score >= PASS_LINE).length)
const passRate = computed(() => published.value.length
  ? Math.round(passed.value * 1000 / published.value.length) / 10 + '%' : '—')
const chartCourses = computed(() => published.value.map(g => ({ ...g, grade: gradeOf(g) }))
  .sort((a, b) => b.score - a.score))
const rows = ref([])

async function showCourse(course) {
  clearFilters()
  await nextTick()
  const row = rows.value.find(el => el.dataset.course === String(course.batchId || course.code))
  if (!row) return
  row.open = true
  row.querySelector('summary').focus({ preventScroll: true })
  row.scrollIntoView({ block: 'center' })
}

const avgNumber = computed(() => {
  if (!published.value.length) return null
  const total = published.value.reduce((sum, g) => sum + g.score, 0)
  return Math.round((total / published.value.length) * 10) / 10
})
const avg = computed(() => avgNumber.value === null ? '—' : String(avgNumber.value))
const classAverage = computed(() => {
  if (store.mode === 'api') return semester.value?.summary?.classAvg ?? null
  return CLASS_AVERAGE
})
const classDelta = computed(() => avgNumber.value === null || classAverage.value === null ? null : Math.round((classAverage.value - avgNumber.value) * 10) / 10)

const creditOf = (g) => store.mode === 'api' ? (g.credits ?? null) : (CREDITS[g.code] || 2)

function pointOf(g) {
  if (!isPub(g)) return null
  if (store.mode === 'api') return g.point ?? null
  if (g.score >= 90) return 4
  if (g.score >= 80) return 3
  if (g.score >= 70) return 2
  if (g.score >= PASS_LINE) return 1
  return 0
}

function gradeOf(g) {
  if (!isPub(g)) return '—'
  if (g.score >= 90) return '优'
  if (g.score >= 80) return '良'
  if (g.score >= 70) return '中'
  if (g.score >= PASS_LINE) return '及格'
  return '不及格'
}

const gpa = computed(() => {
  if (store.mode === 'api') {
    return semester.value?.summary?.gpa != null ? Number(semester.value.summary.gpa).toFixed(2) : '—'
  }
  if (!published.value.length) return '—'
  const credits = published.value.reduce((sum, g) => sum + creditOf(g), 0)
  const points = published.value.reduce((sum, g) => sum + creditOf(g) * pointOf(g), 0)
  return (points / credits).toFixed(2)
})

const filtered = computed(() => {
  const q = query.value.trim().toLowerCase()
  const rows = list.value.filter((g) => {
    const statusOk = filter.value === 'all'
      || (filter.value === 'published' && isPub(g))
      || (filter.value === 'pending' && !isPub(g))
      || (filter.value === 'pass' && isPub(g) && g.score >= PASS_LINE)
      || (filter.value === 'fail' && isPub(g) && g.score < PASS_LINE)
    const textOk = !q || `${g.code} ${g.name} ${g.teacher} ${g.klass || ''}`.toLowerCase().includes(q)
    return statusOk && textOk
  })
  const dir = sortDir.value === 'asc' ? 1 : -1
  return rows.slice().sort((a, b) => {
    if (sortKey.value === 'score') {
      if (isPub(a) !== isPub(b)) return isPub(a) ? -1 : 1
      return (a.score - b.score) * dir || a.code.localeCompare(b.code)
    }
    if (sortKey.value === 'credit') {
      return (creditOf(a) - creditOf(b)) * dir || a.code.localeCompare(b.code)
    }
    return a.code.localeCompare(b.code) * dir
  })
})

function setFilter(value) {
  query.value = ''
  filter.value = value
  nextTick(() => document.getElementById('grade-results')?.scrollIntoView({block:'start'}))
}

function toggleSort(key) {
  if (sortKey.value === key) sortDir.value = sortDir.value === 'asc' ? 'desc' : 'asc'
  else { sortKey.value = key; sortDir.value = 'asc' }
}

const profile = computed(() => store.mode === "mock" ? student : store.data.student)
const subtitle = computed(() => `${profile.value?.klass || "无班级归属"} · 学号 ${profile.value?.no || store.session?.username || ""}`)

const reviews = ref([])
const reviewsBusy = ref(false)
const reviewError = ref('')
const submitting = ref(false)
const submissionError = ref('')
const reviewDialog = ref(null)
const reviewReason = ref('')

watch(() => props.state, () => apply(), { immediate: true })
watch(() => route.key, () => {
  if (route.page !== 'my-grades' || !route.query.course) return
  if (semesters().some(s => s.id === route.query.semester)) semesterId.value = route.query.semester
  setFilter('published')
  query.value = route.query.course
}, { immediate: true })

function apply() {
  const v = variant.value
  error.value = ''
  loading.value = false
  banner.value = null
  semesterId.value = semesters().find((s) => s.current)?.id || semesters()[0]?.id || ''
  filter.value = 'all'
  query.value = ''
  sortKey.value = 'score'
  sortDir.value = 'desc'

  if (v === 'loading') { loading.value = true; return }
  if (v === 'error') {
    loading.value = true
    api.load('成绩总览', 'error').catch((e) => { error.value = e.message }).finally(() => { loading.value = false })
    return
  }
  if (v === 'fail') banner.value = { tone: 'danger', text: '数据库原理 55/100：已公布且不及格，已计入不及格统计。' }
  else if (v === 'pass') banner.value = { tone: 'ok', text: '大学英语（三）86/100：已公布且及格，已计入平均分。' }
  else if (v === 'zero') banner.value = { tone: 'warn', text: '操作系统 0/100：0 分是教师最终确认后的合法成绩，判为不及格。' }
  else if (v === 'nomatch') { filter.value = 'published'; query.value = 'zzz' }
  void loadReviews()
}

function retry() {
  error.value = ''
  loading.value = true
  api.load('成绩总览', 'ok')
    .then(() => notify('已重新拉取成绩', 'ok'))
    .catch(e => { error.value = e.message })
    .finally(() => { loading.value = false })
}

function clearFilters() {
  filter.value = 'all'
  query.value = ''
}

async function exportTranscript() {
  if (store.mode !== 'api') {
    notify('成绩单导出需要连接真实服务', 'error')
    return
  }
  try {
    await downloadTranscript()
    notify('成绩单已导出', 'ok')
  } catch (error) {
    notify(error?.message || '成绩单导出失败', 'error')
  }
}


const REVIEW_STATUS = { pending: '待教师处理', proposed: '更正待审核 · 原成绩有效', approved: '已核准 · 待重新公布', rejected: '已驳回', completed: '已完成' }

async function loadReviews() {
  if (store.mode !== 'api') { reviews.value = []; return }
  if (reviewsBusy.value) return
  reviewsBusy.value = true
  reviewError.value = ''
  try {
    const res = await myReviews()
    if (res.status !== 200) throw new Error(res.message || '复核记录加载失败，请刷新')
    reviews.value = res.data || []
  } catch (e) {
    reviewError.value = e.message
  } finally {
    reviewsBusy.value = false
  }
}

function activeReview(batchId) {
  return reviews.value.find(r => String(r.batchId) === String(batchId) && ['pending', 'approved', 'proposed'].includes(r.status))
}

function openReviewDialog(g) {
  if (store.mode !== 'api') { notify('成绩复核需要连接真实服务', 'error'); return }
  submissionError.value = ''
  reviewDialog.value = { batchId: g.batchId, course: g.name, score: g.score }
  reviewReason.value = ''
}

async function submitReviewNow() {
  if (!reviewDialog.value || submitting.value) return
  submitting.value = true
  submissionError.value = ''
  try {
    const res = await submitReviewApi(reviewDialog.value.batchId, reviewReason.value)
    if (res.status < 200 || res.status >= 300) {
      submissionError.value = res.message || '提交失败'
      return
    }
    notify('复核申请已提交', 'ok')
    reviewDialog.value = null
    await loadReviews()
  } catch (error) {
    submissionError.value = error?.message || '提交复核申请失败'
  } finally {
    submitting.value = false
  }
}

function changeTerm() {
  clearFilters()
  banner.value = null
  void loadReviews()
}

async function logout() {
  await logoutSession()
  go('login')
}
</script>

<template>
  <AppShell role="student">
    <div class="transcript">
      <header class="term-head">
        <div>
          <h1 class="page-title">我的成绩</h1>
          <p class="page-sub">{{ profile?.name || store.session?.displayName }} · {{ subtitle }}</p>
        </div>
        <div class="head-actions">
        <button class="btn btn-ghost btn-sm" type="button" :disabled="store.mode !== 'api'" title="导出本人全学期成绩单 CSV" @click="exportTranscript">
          <Icon name="download" :size="14" />导出成绩单
        </button>
        <label class="input term-picker">
          <Icon name="calendar" :size="16" />
          <select v-model="semesterId" aria-label="成绩学期" :disabled="!semesters().length" @change="changeTerm">
            <option v-for="s in semesters()" :key="s.id" :value="s.id">{{ s.label }}{{ s.current ? '（当前）' : '' }}</option>
          </select>
          <Icon name="chevronDown" :size="14" />
        </label>
        </div>
      </header>
      <section v-if="loading" class="card panel sk-stack" role="status">
        <p>正在加载学期成绩…</p>
        <span class="sk sk-block" style="height:120px" />
        <span v-for="i in 5" :key="i" class="sk sk-cell" />
      </section>
      <section v-else-if="error" class="card empty-block" role="alert">
        <Icon name="alert" :size="24" />
        <h2 class="panel-title">成绩加载失败</h2>
        <p>{{ error }} 请检查网络连接后重试。</p>
        <div class="fail-actions">
          <button class="btn btn-primary" @click="retry">重新加载</button>
          <button class="btn btn-ghost" @click="logout">退出登录</button>
        </div>
      </section>
      <section v-else-if="!list.length" class="card empty-block">
        <Icon name="book" :size="26"/>
        <h2 class="panel-title">本学期暂无课程</h2>
        <p>加入课程后，成绩会显示在这里。你也可以切换学期查看往期课程。</p>
        <button v-if="previous" class="btn btn-ghost" @click="semesterId = previous.id; changeTerm()">查看 {{ previous.label }}</button>
      </section>
      <template v-else>
        <section class="card summary-band" aria-label="学期概览">
          <div class="average">
            <span>学期平均分</span>
            <strong>{{ avg }}</strong>
            <small>{{ published.length ? '仅计已公布的 ' + published.length + ' 门' : '暂无已公布成绩' }}</small>
          </div>
          <div class="gpa-line">
            <span>本学期 GPA</span>
            <b>{{ gpa }}</b>
            <small>满分 4.0</small>
          </div>
          <div>
            <span>已公布课程</span>
            <strong>{{ published.length }}<span> / {{ list.length }}</span></strong>
            <small>待公布 {{ pending.length }} 门</small>
          </div>
          <div>
            <span>及格率</span>
            <strong>{{ passRate }}</strong>
            <small>及格 {{ passed }} 门</small>
          </div>
        </section>
        <div v-if="classDelta !== null || store.mode === 'mock'" class="simulation">
          <span v-if="classDelta !== null" class="compare-line">班级平均 {{ classAverage }} 分 · {{ classDelta === 0 ? '与班均持平' : (classDelta > 0 ? '低于' : '高于') + '班均 ' + Math.abs(classDelta) + ' 分' }}</span>
          <span v-if="store.mode === 'mock'">（演示数据）</span>
        </div>
        <GradeCharts v-if="published.length" :key="semesterId" :courses="chartCourses"
          :passed="passed" :pending="pending.length" @select="showCourse" @filter="setFilter" />
        <p v-if="!published.length" class="notice block">课程成绩尚未公布。公布后可在这里查看分数和学期平均分。</p>
        <p v-else-if="banner" class="notice block" :class="banner.tone">{{ plainText(banner.text) }}</p>
        <section id="grade-results" aria-label="课程成绩">
          <div class="result-head">
            <h2 class="panel-title">课程成绩 <small aria-live="polite">{{ filtered.length }} 门</small></h2>
            <label class="input">
              <Icon name="search" :size="16" />
              <input type="search" v-model="query" aria-label="搜索课程" placeholder="课程名称、代码或教师">
            </label>
          </div>
          <div class="result-tools">
            <div role="group" aria-label="成绩筛选">
              <button v-for="(label,key) in filters" :key="key" :aria-pressed="filter === key" @click="filter = key">{{ label }}</button>
            </div>
            <label class="ordering">
              <select v-model="sortKey" aria-label="排序方式">
                <option value="code">课程代码</option>
                <option value="score">成绩</option>
                <option value="credit">学分</option>
              </select>
              <button @click="toggleSort(sortKey)" :aria-label="sortDir === 'asc' ? '切换为降序' : '切换为升序'">{{ sortDir === 'asc' ? '↑' : '↓' }}</button>
            </label>
          </div>
          <div v-if="filtered.length" :key="semesterId" class="card course-list">
            <details v-for="g in filtered" ref="rows" :key="g.batchId || g.code" :data-course="g.batchId || g.code" :class="{ low: isPub(g) && g.score < PASS_LINE }">
              <summary>
                <span class="subject"><b>{{ g.name }}</b><small>{{ g.code }} · {{ g.teacher }}<template v-if="g.klass"> · {{ g.klass }}</template></small></span>
                <span class="state" :class="{ waiting: !isPub(g) }">{{ !isPub(g) ? '待公布' : g.score < PASS_LINE ? '已公布 · 不及格' : '已公布' }}</span>
                <strong v-if="isPub(g)">{{ g.score }}<small> 分</small></strong>
                <span v-else class="locked"><Icon name="lock" :size="17"/></span>
                <Icon name="chevronDown" :size="16" class="expand-icon"/>
              </summary>
              <dl>
                <div><dt>学期</dt><dd>{{ semester?.label }}</dd></div>
                <div v-if="g.klass"><dt>课程班级</dt><dd>{{ g.klass }}</dd></div>
                <div><dt>任课教师</dt><dd>{{ g.teacher }}</dd></div>
                <div><dt>成绩等级</dt><dd>{{ isPub(g) ? gradeOf(g) : '待公布' }}</dd></div>
                <div><dt>学分</dt><dd>{{ creditOf(g) ?? '—' }}</dd></div>
                  <div><dt>绩点</dt><dd>{{ pointOf(g)?.toFixed(1) ?? '—' }}</dd></div>
                <div v-if="isPub(g) && store.mode === 'api' && g.batchId" class="review-row">
                  <dt>成绩复核</dt>
                  <dd>
                    <button v-if="activeReview(g.batchId)" class="link-btn" type="button" disabled>
                      {{ REVIEW_STATUS[activeReview(g.batchId).status] }}
                    </button>
                    <button v-else class="link-btn" type="button" :disabled="reviewsBusy" @click="openReviewDialog(g)">申请复核</button>
                  </dd>
                </div>
              </dl>
            </details>
          </div>
          <div v-else class="card empty-block">
            <b>没有匹配的课程</b><p>尝试其他关键词或查看本学期全部课程。</p>
            <button class="btn btn-ghost" @click="clearFilters">清除筛选条件</button>
          </div>
          <p class="result-note" v-if="filtered.some(isPub)">满分 100 分 · {{ PASS_LINE }} 分及格 · 待公布课程不计入平均分和及格率</p>
        </section>
        <section v-if="store.mode === 'api'" class="card panel" aria-label="成绩复核申请">
          <div class="panel-head">
            <h2 class="panel-title">成绩复核申请</h2>
            <span class="spacer" />
            <button class="link-btn" type="button" :disabled="reviewsBusy" @click="loadReviews">刷新</button>
          </div>
          <p v-if="reviewsBusy" role="status">正在读取申请…</p>
          <p v-else-if="reviewError" role="alert">{{reviewError}}</p>
          <p v-else-if="!reviews.length" class="panel-hint">暂无申请。对已公布成绩有疑问，可在课程详情中点击「申请复核」。</p>
          <div v-for="r in reviews" :key="r.id" class="list-card">
            <h4>{{ r.courseName }} · {{ REVIEW_STATUS[r.status] || r.status }}</h4>
            <div class="sub">{{ r.reason }}</div>
            <div class="meta-row">
              <span><Icon name="clock" :size="13" />{{ r.createdAt }}</span>
              <span>原成绩 {{ r.scoreBefore }}<template v-if="r.newScore != null"> → 核准 {{ r.newScore }}</template></span>
            </div>
            <div v-if="r.reply" class="reason">教师回复：{{ plainText(r.reply) }}</div>
          </div>
        </section>
      </template>
    </div>
    <dialog v-if="reviewDialog" v-modal class="dialog-backdrop" aria-label="申请成绩复核" @cancel.prevent="!submitting && (reviewDialog = null)">
      <section class="dialog-card">
        <h2 class="panel-title">申请成绩复核</h2>
        <p class="panel-hint">{{ reviewDialog.course }} · 当前成绩 {{ reviewDialog.score }} 分</p>
        <label class="input">
          <span>复核理由（5–300 字）</span>
          <textarea autofocus :disabled="submitting" v-model="reviewReason" rows="4" maxlength="300" placeholder="请说明你认为成绩需要核对的原因"></textarea>
        </label>
        <div class="dialog-actions">
          <span v-if="submissionError" role="alert">{{submissionError}}</span>
          <button class="btn btn-ghost" type="button" :disabled="submitting" @click="reviewDialog = null">取消</button>
          <button class="btn btn-primary" type="button" :disabled="submitting || reviewReason.trim().length < 5" @click="submitReviewNow">{{submitting?'正在提交…':'提交申请'}}</button>
        </div>
      </section>
    </dialog>
  </AppShell>
</template>

<style scoped src="../styles/transcript.css"></style>
<style scoped>
dialog[aria-label="申请成绩复核"] .input { display:grid; gap:8px; height:auto; padding:12px; margin:16px 0 }
dialog textarea { width:100%; min-height:100px; resize:vertical; font:inherit; color:inherit; background:transparent; border:0 }
[role=alert] { color:var(--error-ink) }
</style>

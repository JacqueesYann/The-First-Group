<script setup>
import { computed, ref, watch, nextTick } from 'vue'
import Icon from '../components/Icon.vue'
import AppShell from '../components/AppShell.vue'
import { api } from '../services/api.js'
import { go, route } from '../services/router.js'
import { logoutSession, notify, semesters, store } from '../services/store.js'
import { PASS_LINE, student } from '../data/mock.js'
import { plainText } from '../services/text.js'
import { downloadTranscript } from '../services/remote.js'

const props = defineProps({ state: { type: Object, default: null } })

const variant = computed(() => props.state?.preset?.variant || 'default')

const CREDITS = { CS101: 3, CS102: 3, CS201: 2, CS202: 2, CS203: 3, GE101: 2 }
const CLASS_AVERAGE = 72.3

const semesterId = ref(semesters().find((s) => s.current)?.id || semesters()[0]?.id || '')
const filter = ref('all')
const query = ref('')
const sortKey = ref('code')
const sortDir = ref('asc')
const loading = ref(false)
const error = ref('')
const banner = ref(null)

const semester = computed(() => semesters().find((s) => s.id === semesterId.value) || semesters()[0])

const list = computed(() => {
  if (variant.value === 'empty') return []
  const grades = semester.value?.grades || []
  if (variant.value === 'allpending') return grades.map((g) => ({ ...g, status: 'pending', score: null }))
  return grades
})

const isPub = (g) => g.status === 'published'
const published = computed(() => list.value.filter(isPub))
const pending = computed(() => list.value.filter((g) => !isPub(g)))
const failList = computed(() => published.value.filter((g) => g.score < PASS_LINE))
const failCount = computed(() => failList.value.length)
const goodCourses = computed(() => published.value.filter((g) => g.score >= PASS_LINE).sort((a, b) => b.score - a.score))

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
      || (filter.value === 'fail' && isPub(g) && g.score < PASS_LINE)
    const textOk = !q || `${g.code} ${g.name} ${g.teacher} ${g.klass || ''}`.toLowerCase().includes(q)
    return statusOk && textOk
  })
  const dir = sortDir.value === 'asc' ? 1 : -1
  return rows.slice().sort((a, b) => {
    if (sortKey.value === 'score') {
      const av = isPub(a) ? a.score : -1
      const bv = isPub(b) ? b.score : -1
      return (av - bv) * dir || a.code.localeCompare(b.code)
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

function barColor(g) {
  return g.score >= PASS_LINE ? '#4f7cf7' : '#e5534b'
}

function scoreClass(g) {
  if (!isPub(g)) return 'locked'
  return g.score >= PASS_LINE ? 'pass' : 'fail'
}

function scoreCell(g) {
  return { locked: !isPub(g), text: isPub(g) ? `${g.score}/100` : '待公布', cls: scoreClass(g) }
}

const profile = computed(() => store.mode === "mock" ? student : store.data.student)
const subtitle = computed(() => `${profile.value?.klass || "无班级归属"} · 学号 ${profile.value?.no || store.session?.username || ""}`)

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
  sortKey.value = 'code'
  sortDir.value = 'asc'

  if (v === 'loading') { loading.value = true; return }
  if (v === 'error') {
    loading.value = true
    api.load('成绩总览', 'error').catch((e) => { error.value = e.message }).finally(() => { loading.value = false })
    return
  }
  if (v === 'fail') banner.value = { tone: 'danger', text: '数据库原理 55/100：已公布且不及格，已计入不及格统计。' }
  else if (v === 'pass') banner.value = { tone: 'ok', text: '大学英语（三）86/100：已公布且及格，参与平均分与成绩排名。' }
  else if (v === 'zero') banner.value = { tone: 'warn', text: '操作系统 0/100：0 分是教师最终确认后的合法成绩，判为不及格。' }
  else if (v === 'allpending') banner.value = { tone: 'info', text: '本学期所有课程都未公布：图表与概览不出现任何分值，平均分显示为「—」。' }
  else if (v === 'empty') banner.value = { tone: 'info', text: '你还没有加入任何课程：不伪造平均分，也不出现除零。' }
  else if (v === 'nomatch') { filter.value = 'published'; query.value = 'zzz' }
}

function retry() {
  error.value = ''
  loading.value = true
  api.load('成绩总览', 'ok').finally(() => { loading.value = false })
  notify('已重新拉取成绩', 'ok')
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

function viewRetake() {
  setFilter('fail')
  notify('已筛选不及格课程', 'info')
}

async function logout() {
  await logoutSession()
  go('login')
}
</script>

<template>
  <AppShell role="student">
    <div class="page-head">
      <div>
        <h1 class="page-title">你好，{{ profile?.name || store.session?.displayName }}</h1>
        <p class="page-sub">{{ subtitle }}</p>
        <div class="quick-stats">
          <button type="button" class="quick-tag" :class="{ active: filter === 'published' }" @click="setFilter('published')">
            <Icon name="checkCircle" :size="14" />已公布 {{ published.length }}
          </button>
          <button type="button" class="quick-tag" :class="{ active: filter === 'pending' }" @click="setFilter('pending')">
            <Icon name="lock" :size="14" />未公布 {{ pending.length }}
          </button>
          <button type="button" class="quick-tag danger" :class="{ active: filter === 'fail' }" @click="setFilter('fail')">
            <Icon name="alert" :size="14" />不及格 {{ failCount }}
          </button>
        </div>
      </div>
      <div class="head-actions">
        <button class="btn btn-ghost btn-sm" type="button" :disabled="store.mode !== 'api'" title="导出本人全学期成绩单 CSV" @click="exportTranscript">
          <Icon name="download" :size="14" />导出成绩单
        </button>
        <label class="input sem-select" title="选择学期">
          <Icon name="calendar" :size="15" />
          <select v-model="semesterId" aria-label="成绩学期" @change="clearFilters">
            <option v-for="s in semesters()" :key="s.id" :value="s.id">{{ s.label }}{{ s.current ? '（当前）' : '' }}</option>
          </select>
          <Icon name="chevronDown" :size="14" />
        </label>
      </div>
    </div>

    <template v-if="loading && !error">
      <div class="split grades-top">
        <section class="card panel"><div class="sk-stack"><span v-for="i in 6" :key="i" class="sk sk-cell" /></div></section>
        <div class="side-stack"><section class="card panel"><span class="sk sk-block" style="height:220px" /></section></div>
      </div>
      <section class="card panel"><div class="sk-stack"><span class="sk sk-line" style="height:30px" /><span v-for="i in 6" :key="i" class="sk sk-cell" /></div></section>
    </template>

    <section v-else-if="error" class="card fail-panel fail-card">
      <span class="kpi-icon tone-rose"><Icon name="alert" :size="24" /></span>
      <h3>成绩加载失败</h3>
      <p>{{ error }} 页面不会退回上一次学期的数据来“填满”界面，也不会把失败显示成未公布。</p>
      <div class="fail-actions">
        <button class="btn btn-primary" type="button" @click="retry"><Icon name="refresh" :size="16" />重试</button>
        <button class="btn btn-ghost" type="button" @click="logout">退出登录</button>
      </div>
    </section>

    <template v-else>
      <div v-if="banner" class="notice block" :class="banner.tone" style="margin-bottom: 20px">
        <Icon :name="banner.tone === 'danger' ? 'alert' : banner.tone === 'ok' ? 'checkCircle' : 'info'" :size="16" />
        <span class="notice-body">{{ plainText(banner.text) }}</span>
      </div>

      <div class="split grades-top">
        <section class="card panel chart-panel">
          <div class="panel-head">
            <h2 class="panel-title bar-primary">已公布成绩对比</h2>
            <span class="spacer" />
            <span class="legend"><i class="legend-bar" :style="{ background: '#4f7cf7' }" />及格</span>
            <span class="legend"><i class="legend-bar" :style="{ background: '#e5534b' }" />不及格</span>
            <span class="legend"><i class="legend-line" />及格线 {{ PASS_LINE }}</span>
          </div>

          <div v-if="published.length" class="score-bars">
            <span class="global-pass" aria-hidden="true"><i>及格线 {{ PASS_LINE }}</i></span>
            <div v-for="g in published" :key="g.batchId || g.code" class="score-bar-row">
              <div class="score-bar-label" :title="g.name">{{ g.name }}</div>
              <div class="score-bar-track">
                <div v-if="g.score > 0" class="score-bar-fill" :style="{ width: `${g.score}%`, background: barColor(g) }" />
              </div>
              <div class="score-bar-value" :class="{ low: g.score < PASS_LINE }">{{ g.score }}</div>
            </div>
          </div>

          <div v-else class="empty-block">
            <span class="kpi-icon tone-sky"><Icon name="lock" :size="24" /></span>
            <b>本学期还没有已公布的成绩</b>
            <p>未公布课程不参与图表，成绩公布后会自动出现在这里。</p>
          </div>

          <p class="panel-hint chart-foot" title="未公布课程不参与图表与平均分；0 分是教师最终确认后的合法成绩。">
            <Icon name="info" :size="14" />另有 {{ pending.length }} 门课程未公布，不参与图表；0 分为最终确认后的合法成绩。
          </p>
        </section>

        <div class="side-stack">
          <section class="card panel top-panel">
            <div class="panel-head">
              <h2 class="panel-title bar-primary">成绩较好</h2>
              <span class="spacer" />
              <span class="panel-hint">≥ {{ PASS_LINE }} 分</span>
            </div>
            <div v-for="g in goodCourses" :key="g.batchId || g.code" class="top-item">
              <div class="top-line"><b>{{ g.name }}</b><span class="num">{{ g.score }}</span></div>
              <div class="progress"><span :style="{ width: `${g.score}%`, '--fill': barColor(g) }" /></div>
            </div>
            <p v-if="!goodCourses.length" class="panel-hint top-empty"><Icon name="info" :size="16" />本学期还没有及格成绩</p>
          </section>

          <section v-if="failList.length" class="card panel attention-panel">
            <div class="panel-head"><h2 class="panel-title bar-warn">需关注</h2></div>
            <div v-for="g in failList" :key="g.batchId || g.code" class="attention-item">
              <Icon name="alert" :size="16" />
              <span><b>{{ g.name }}</b> · {{ g.score }} 分</span>
              <button type="button" class="btn btn-ghost btn-sm" @click="viewRetake">筛选不及格课程</button>
            </div>
          </section>

          <section class="card panel ov-panel">
            <div class="panel-head"><h2 class="panel-title bar-primary">本学期概览</h2></div>
            <div class="ov-avg">
              <span>平均分 <small class="scope-tag">已公布 {{ published.length }} 门</small></span>
              <b class="num">{{ avg }}</b>
              <small>{{ published.length ? `统计口径：已公布 ${published.length} 门` : '暂无已公布课程' }}</small>
            </div>
            <p v-if="classDelta !== null" class="compare-line">班级平均 {{ classAverage }} · {{ classDelta === 0 ? '与班级持平' : (classDelta < 0 ? '你高于班级' : '你低于班级') + Math.abs(classDelta) + ' 分' }}</p>
            <p class="gpa-line">本学期 GPA <b>{{ gpa }}</b><small v-if="store.mode === 'mock'">演示口径：按学分加权</small></p>
            <div class="ov-stats">
              <button type="button" @click="setFilter('published')"><span>已公布</span><b>{{ published.length }}</b><small>/ {{ list.length }}</small></button>
              <button type="button" class="danger" @click="setFilter('fail')"><span>不及格</span><b>{{ failCount }}</b></button>
              <button type="button" @click="setFilter('pending')"><span>未公布</span><b>{{ pending.length }}</b></button>
            </div>
          </section>
        </div>
      </div>

      <section class="card panel" id="grade-results">
        <div class="panel-head">
          <h2 class="panel-title">全部课程成绩</h2>
          <span class="tag">共 {{ list.length }} 门</span>
          <span class="spacer" />
          <div class="chip-tabs">
            <button type="button" :class="{ active: filter === 'all' }" @click="filter = 'all'">全部 {{ list.length }}</button>
            <button type="button" :class="{ active: filter === 'published' }" @click="filter = 'published'">已公布 {{ published.length }}</button>
            <button type="button" :class="{ active: filter === 'pending' }" @click="filter = 'pending'">未公布 {{ pending.length }}</button>
            <button type="button" :class="{ active: filter === 'fail' }" @click="filter = 'fail'">不及格 {{ failCount }}</button>
          </div>
          <label class="input sm search-box">
            <Icon name="search" :size="14" />
            <input v-model="query" placeholder="按课程名、代码或教师筛选">
          </label>
        </div>

        <div v-if="filtered.length" class="mobile-sort">
          <button v-for="(label,key) in {code:'课程代码',credit:'学分',score:'成绩'}" :key="key" type="button" class="link-btn" @click="toggleSort(key)">
            {{ label }} {{ sortKey === key ? (sortDir === 'asc' ? '↑' : '↓') : '↕' }}
          </button>
        </div>
        <div v-if="filtered.length" class="workspace-table-scroll" role="region" aria-label="课程成绩表" tabindex="0">
        <table class="table grades-table">
          <thead>
            <tr>
              <th>课程名称</th>
              <th><button type="button" class="sort-head" @click="toggleSort('code')">课程代码 <span>{{ sortKey === 'code' ? (sortDir === 'asc' ? '↑' : '↓') : '↕' }}</span></button></th>
              <th><button type="button" class="sort-head" @click="toggleSort('credit')">学分 <span>{{ sortKey === 'credit' ? (sortDir === 'asc' ? '↑' : '↓') : '↕' }}</span></button></th>
              <th>绩点</th>
              <th>等级</th>
              <th>任课教师</th>
              <th>公布状态</th>
              <th class="right"><button type="button" class="sort-head" @click="toggleSort('score')">成绩 <span>{{ sortKey === 'score' ? (sortDir === 'asc' ? '↑' : '↓') : '↕' }}</span></button></th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="g in filtered" :key="g.batchId || g.code" :class="{ 'row-pending': !isPub(g) }">
              <td class="course-name">{{ g.name }}</td>
              <td class="num muted">{{ g.code }}<div v-if="g.klass">{{ g.klass }}</div></td>
              <td class="num muted">{{ creditOf(g) ?? '—' }}</td>
              <td class="num muted">{{ pointOf(g) === null ? '—' : pointOf(g).toFixed(1) }}</td>
              <td><span class="grade-level" :class="{ low: gradeOf(g) === '不及格' }">{{ gradeOf(g) }}</span></td>
              <td>{{ g.teacher }}</td>
              <td><span class="pill" :class="isPub(g) ? 'pill-ok' : 'pill-muted'">{{ isPub(g) ? '已公布' : '待公布' }}</span></td>
              <td class="right">
                <span v-if="scoreCell(g).locked" class="score-badge locked">待公布</span>
                <span v-else class="score-badge" :class="scoreCell(g).cls">{{ scoreCell(g).text }}</span>
              </td>
            </tr>
          </tbody>
        </table>
        </div>

        <div v-else class="grade-none empty-block">
          <span class="kpi-icon tone-sky"><Icon name="search" :size="22" /></span>
          <b>{{ list.length ? '没有匹配的课程' : '还没有课程成绩' }}</b>
          <p>{{ list.length ? '换个关键词或筛选条件试试；清除条件可以恢复完整列表。' : '本学期你还没有加入任何课程，因此没有成绩可以展示。' }}</p>
          <button v-if="list.length" class="btn btn-ghost btn-sm" type="button" @click="clearFilters">清除筛选条件</button>
        </div>
      </section>
    </template>
  </AppShell>
</template>

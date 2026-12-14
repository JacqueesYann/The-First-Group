<script setup>
import { computed, onMounted, ref, watch } from 'vue'
import Icon from '../components/Icon.vue'
import AppShell from '../components/AppShell.vue'
import { api } from '../services/api.js'
import { go } from '../services/router.js'
import { changes, courses, notify, store } from '../services/store.js'
import { batchStats, totals } from '../data/mock.js'
import { loadTeacher } from '../services/remote.js'
const allRecords = ref(false)
const allTodos = ref(false)

const props = defineProps({ state: { type: Object, default: null } })

const variant = computed(() => props.state?.preset?.variant || 'partial')
const loading = ref(false)
const error = ref('')
const refreshing = ref(false)

onMounted(() => boot(variant.value))
watch(variant, (v) => boot(v))

function boot(v) {
  error.value = ''
  loading.value = false
  if (store.mode === 'api') return
  if (v === 'loading') loading.value = true
  if (v === 'error') {
    loading.value = true
    api.load('教师首页概览', 'error')
      .catch((e) => { error.value = e.message })
      .finally(() => { loading.value = false })
  }
  if (v === 'partial' || v === 'allmissing' || v === 'emptystudents') {
    loading.value = true
    api.load('教师首页概览', 'ok').finally(() => { loading.value = false })
  }
}

function retry() {
  boot('partial')
  notify('已重新拉取概览', 'ok')
}

/** 展示用课程集：状态变体只影响展示，不改写共享数据 */
const viewCourses = computed(() => {
  if (variant.value === 'nocourses') return []
  const list = courses()
  if (variant.value !== 'alldraft') return list
  return list.map((c) => ({
    ...c,
    batches: c.batches.map((b) => (b.status === 'empty' ? b : { ...b, status: 'draft' })),
  }))
})

const stats = computed(() => totals(viewCourses.value))

function greeting() {
  const hour = new Date().getHours()
  return hour < 11 ? '早上好' : hour < 13 ? '中午好' : hour < 18 ? '下午好' : '晚上好'
}

const today = new Date().toLocaleDateString('zh-CN', { year: 'numeric', month: 'long', day: 'numeric', weekday: 'long' })

function statusPill(status) {
  if (status === 'confirmed') return { cls: 'pill-ok', label: '已确认' }
  if (status === 'empty') return { cls: 'pill-muted', label: '暂无学生' }
  return { cls: 'pill-draft', label: '草稿' }
}

const highlight = computed(() => {
  if (variant.value === 'allmissing') return { code: 'CS101', klass: '计算机2102' }
  if (variant.value === 'emptystudents') return { code: 'CS103', klass: '数据科学2202' }
  return null
})

const noticeText = computed(() => {
  const rows = viewCourses.value.flatMap((c) => c.batches.map((b) => ({ c, b })))
  const gaps = rows.map(({ c, b }) => ({ c, b, n: batchStats(b).missing })).filter(r => r.n).sort((a,b) => b.n - a.n)
  if (!gaps.length) return '当前没有缺分记录。草稿确认公布后，学生才能查分。'
  const { c, b, n } = gaps[0]
  return `${gaps.length} 个批次仍缺分，${c.name} · ${b.klass} 缺分最多（${n} 人）。点击班级名即可录入。`
})

/* --------- 成绩分布图：只统计已确认批次里已录入的成绩 --------- */

const BANDS = [
  { label: '0–59', test: (s) => s < 60 },
  { label: '60–69', test: (s) => s >= 60 && s < 70 },
  { label: '70–79', test: (s) => s >= 70 && s < 80 },
  { label: '80–89', test: (s) => s >= 80 && s < 90 },
  { label: '90–100', test: (s) => s >= 90 },
]

const distributions = computed(() => {
  const out = []
  viewCourses.value.forEach((c) => c.batches.forEach((b) => {
    if (b.status !== 'confirmed') return
    const entered = b.grades.filter((g) => g.score !== null && g.score !== undefined)
    if (!entered.length) return
    out.push({
      name: `${c.code} × ${b.klass}`,
      color: out.length === 0 ? '#4f7cf7' : '#f2995e',
      values: BANDS.map((band) => Math.round((entered.filter((g) => band.test(Number(g.score))).length / entered.length) * 1000) / 10),
    })
  }))
  return out
})
const compare = ref(['', ''])
watch(distributions, () => { compare.value = distributions.value.slice(0, 2).map(s => s.name) }, { immediate: true })
const series = computed(() => compare.value.map((name,i) => {
  const data = distributions.value.find(s => s.name === name)
  return { ...data, color: i ? '#cf6829' : '#315fca' }
}))

const CHART = { W: 760, H: 330, L: 44, R: 32, T: 24, B: 36 }

function smoothPath(pts) {
  let d = `M${pts[0][0]},${pts[0][1]}`
  for (let i = 0; i < pts.length - 1; i++) {
    const p0 = pts[i - 1] || pts[i]
    const p1 = pts[i]
    const p2 = pts[i + 1]
    const p3 = pts[i + 2] || p2
    const c1 = [p1[0] + (p2[0] - p0[0]) / 6, p1[1] + (p2[1] - p0[1]) / 6]
    const c2 = [p2[0] - (p3[0] - p1[0]) / 6, p2[1] - (p3[1] - p1[1]) / 6]
    d += ` C${c1[0].toFixed(1)},${c1[1].toFixed(1)} ${c2[0].toFixed(1)},${c2[1].toFixed(1)} ${p2[0]},${p2[1].toFixed(1)}`
  }
  return d
}

const chart = computed(() => {
  const { W, H, L, R, T, B } = CHART
  if (!series.value.length) return null
  const MAX = Math.max(40, Math.ceil(Math.max(...series.value.flatMap(s => s.values)) / 20) * 20)
  const xs = BANDS.map((_, i) => L + ((W - L - R) / (BANDS.length - 1)) * i)
  const y = (v) => T + (H - T - B) * (1 - v / MAX)
  const grid = [0, 1, 2, 3, 4].map(i => ({ v: i*MAX/4, y: y(i*MAX/4), dash: i ? '4 4' : '' }))
  const bands = xs.map((x, i) => (i % 2 ? { x: x - 38, w: 76 } : null)).filter(Boolean)
  const lines = series.value.map((s) => {
    const pts = s.values.map((v, i) => [xs[i], y(v)])
    return {
      id: `g${s.color.slice(1)}`,
      color: s.color,
      line: smoothPath(pts),
      area: `${smoothPath(pts)} L${xs[xs.length - 1]},${y(0)} L${xs[0]},${y(0)} Z`,
      pts,
    }
  })
  const tips = series.value.map((s) => {
    const maxIndex = s.values.indexOf(Math.max(...s.values))
    const x = xs[maxIndex]
    const yy = y(s.values[maxIndex])
    return {
      x: Math.min(W - 120, Math.max(L + 6, x - 58)),
      y: Math.max(2, yy - 58),
      color: s.color,
      title: `${s.name.split(' × ')[0]} ${BANDS[maxIndex].label} 分`,
      sub: `占比 ${s.values[maxIndex]}%`,
    }
  })
  if (tips.length === 2 && Math.abs(tips[0].x - tips[1].x) < 120 && Math.abs(tips[0].y - tips[1].y) < 50) {
    tips[1].x = tips[0].x > W/2 ? tips[0].x - 125 : tips[0].x + 125
  }
  return { xs, y, grid, bands, lines, tips, W, H, B }
})

const todos = computed(() => {
  const list = []
  viewCourses.value.forEach((c) => c.batches.forEach((b) => {
    const s = batchStats(b)
    if (b.status === 'empty') {
      list.push({ accent: 'accent-lavender', title: `${c.code} × ${b.klass}`, text: '该班暂无学生，先去加课程成员', action: '加成员', rank: 500, course: c.code, klass: b.klass, focus: 'members' })
    } else if (b.status === 'draft' && s.missing) {
      const all = s.missing === s.total
      list.push({
        accent: all ? 'accent-amber' : 'accent-primary',
        title: `${c.code} × ${b.klass}`,
        text: all ? `全班 ${s.total} 人均未录入` : `还有 ${s.missing} 人未录入`,
        action: '去录入',
        rank: (all ? 1000 : 0) + s.missing,
        course: c.code, klass: b.klass, focus: 'grades',
      })
    } else if (b.status === 'draft' && s.total) {
      list.push({ accent: 'accent-primary', title: c.code + ' × ' + b.klass, text: '录入完成，待核对公布', action: '去核对', rank: 0, course: c.code, klass: b.klass, focus: 'grades' })
    }
  }))
  return list.sort((a, b) => b.rank - a.rank)
})

function openTodo(t) {
  go('workspace', { course: t.course, klass: t.klass, focus: t.focus })
}

async function refresh() {
  if (refreshing.value) return
  refreshing.value = true
  try {
    if (store.mode === 'api') {
      const result = await loadTeacher()
      if (result.status !== 200) return notify(result.message || '刷新失败，请重试', 'error')
    } else await api.load('概览', 'ok')
    notify('概览已刷新', 'ok')
  } finally { refreshing.value = false }
}

function emptyCoursesAction() {
  go('courses', { create: '1' })
}
</script>

<template>
  <AppShell role="teacher" nav="home">
    <!-- 加载中 -->
    <template v-if="loading && !error">
      <div class="page-head">
        <div class="sk-stack" style="gap: 10px">
          <span class="sk sk-line lg" style="width: 220px" />
          <span class="sk sk-line w60" style="width: 320px" />
        </div>
        <div class="head-actions"><span class="sk sk-line" style="width: 150px; height: 34px" /><span class="sk sk-line" style="width: 120px; height: 38px" /></div>
      </div>
      <div class="kpi-row cols-4">
        <div v-for="i in 4" :key="i" class="card sk-kpi"><span class="sk sk-circle" /><div class="sk-stack" style="flex:1"><span class="sk sk-line w40" /><span class="sk sk-line lg" style="width: 60%" /></div></div>
      </div>
      <section class="card panel">
        <div class="panel-head"><span class="sk sk-line lg" style="width: 220px" /><span class="spacer" /><span class="loading-note"><span class="spinner" />正在加载概览…</span></div>
        <div class="sk-stack">
          <span class="sk sk-line" style="height: 34px" />
          <span v-for="i in 6" :key="i" class="sk sk-cell" />
        </div>
      </section>
      <div class="split stretch" style="margin-top: 20px">
        <section class="card panel"><span class="sk sk-block" style="height: 240px" /></section>
        <section class="card panel"><span class="sk sk-block" style="height: 240px" /></section>
      </div>
    </template>

    <!-- 加载失败 -->
    <section v-else-if="error" class="card fail-panel fail-card">
      <span class="kpi-icon tone-rose"><Icon name="alert" :size="24" /></span>
      <h3>概览加载失败</h3>
      <p>{{ error }} 页面不会把失败当成「没有数据」，也不会显示上一次的旧数字。</p>
      <div class="fail-actions">
        <button class="btn btn-primary" type="button" @click="retry"><Icon name="refresh" :size="16" />重试</button>
        <button class="btn btn-ghost" type="button" @click="go('login')">返回登录</button>
      </div>
    </section>

    <template v-else>
      <div class="page-head">
        <div>
          <h1 class="page-title">{{ greeting() }}，{{ store.session?.displayName || '王建国' }}</h1>
          <p class="page-sub">{{ stats.courses }} 门课程 · {{ stats.batches }} 个班级批次 · 已确认 {{ stats.confirmed }} 个</p>
        </div>
        <div class="head-actions">
          <span class="tag date-tag"><Icon name="calendar" :size="14" />{{ today }}</span>
          <button class="btn btn-ghost" type="button" :disabled="refreshing" @click="refresh">
            <Icon name="refresh" :size="16" />{{ refreshing ? '刷新中…' : '刷新' }}
          </button>
          <button class="btn btn-primary" type="button" @click="go('courses')"><Icon name="book" :size="16" />进入我的课程</button>
        </div>
      </div>

      <!-- 空：教师无课程 -->
      <section v-if="!viewCourses.length" class="card panel">
        <div class="empty-block">
          <span class="kpi-icon tone-primary"><Icon name="book" :size="24" /></span>
          <b>还没有任何课程</b>
          <p>新建课程并加入班级后，即可查看录入进度、成绩分布与待办提醒。</p>
          <div class="fail-actions">
            <button class="btn btn-primary" type="button" @click="emptyCoursesAction"><Icon name="plus" :size="16" />新建课程</button>
          </div>
        </div>
      </section>

      <template v-else>
        <div v-if="variant === 'alldraft'" class="hint-block tone-amber">
          <Icon name="info" :size="16" />
          <div><b>全部批次都是草稿：</b>已确认批次为 0，KPI 与进度条不虚构“已确认”，成绩分布图因为没有已确认批次而不显示数据。</div>
        </div>
        <div v-if="variant === 'allmissing'" class="hint-block tone-amber">
          <Icon name="info" :size="16" />
          <div><b>CS101 × 计算机2102 全班 30 人未录入：</b>进度为 0/30，未录入 = 30；不及格单独统计为 0，两者不混算。</div>
        </div>
        <div v-if="variant === 'emptystudents'" class="hint-block tone-amber">
          <Icon name="info" :size="16" />
          <div><b>数据科学2202 暂无学生：</b>该批次显示“暂无学生”，未录入与不及格显示破折号，进度不计算百分比、不出现除零。</div>
        </div>

        <div class="kpi-row cols-4">
          <div class="card kpi">
            <span class="kpi-icon tone-primary"><Icon name="book" :size="20" /></span>
            <div><div class="kpi-label">我的课程</div><div class="kpi-value">{{ stats.courses }}</div></div>
          </div>
          <div class="card kpi">
            <span class="kpi-icon tone-mint"><Icon name="checkCircle" :size="20" /></span>
            <div><div class="kpi-label">已确认批次</div><div class="kpi-value">{{ stats.confirmed }}<small>/ {{ stats.batches }} 个班</small></div></div>
          </div>
          <div class="card kpi">
            <span class="kpi-icon tone-amber"><Icon name="edit" :size="20" /></span>
            <div><div class="kpi-label">未录入人数</div><div class="kpi-value">{{ stats.missing }}</div><div class="kpi-note">不并入不及格</div></div>
          </div>
          <div class="card kpi">
            <span class="kpi-icon tone-rose"><Icon name="alert" :size="20" /></span>
            <div><div class="kpi-label">不及格人数</div><div class="kpi-value">{{ stats.fail }}</div><div class="kpi-note">不含未录入</div></div>
          </div>
        </div>

        <div class="stack">
          <section class="card panel">
            <div class="panel-head">
              <h2 class="panel-title bar-sky">录入进度 · 课程 × 班级</h2>
              <span class="spacer" />
              <span class="panel-hint">按「课程 × 班级」批次独立确认</span>
            </div>
            <div class="pg-header">
              <span>班级</span><span>人数</span><span>录入进度</span><span>未录入</span><span>不及格</span><span>状态</span>
            </div>
            <div v-for="course in viewCourses" :key="course.code" class="pg-group">
              <div class="pg-course">
                <span class="code-chip" :class="`tone-${course.tone}`">{{ course.code }}</span>
                <b>{{ course.name }}</b>
                <span class="panel-hint">{{ course.batches.filter((b) => b.status === 'confirmed').length }}/{{ course.batches.length }} 个班已确认</span>
                <button class="link-btn pg-go" type="button" @click="go('workspace', { course: course.code })">进入工作台 <Icon name="arrowRight" :size="14" /></button>
              </div>
              <div
                v-for="batch in course.batches"
                :key="batch.klass"
                class="pg-row"
                :class="{ hl: highlight && highlight.code === course.code && highlight.klass === batch.klass }"
              >
                <button type="button" class="link-btn pg-klass" @click="go('workspace', { course: course.code, klass: batch.klass, focus: batch.status === 'empty' ? 'members' : 'grades' })">{{ batch.klass }}</button>
                <div class="pg-count num">{{ batchStats(batch).total }} 人</div>
                <div class="pg-bar">
                  <template v-if="batchStats(batch).total">
                    <div class="progress"><span :style="{ width: `${batchStats(batch).pct}%`, '--fill': batch.status === 'confirmed' ? 'var(--mint)' : 'var(--primary)' }" /></div>
                    <span class="num">已录 {{ batchStats(batch).entered }}/{{ batchStats(batch).total }}</span>
                  </template>
                  <span v-else class="pg-empty">该班暂无学生，先去加成员</span>
                </div>
                <div class="pg-num num">
                  <template v-if="batch.status === 'empty'">—</template>
                  <b v-else-if="batchStats(batch).missing" class="t-amber">{{ batchStats(batch).missing }}</b>
                  <template v-else>0</template>
                </div>
                <div class="pg-num num">
                  <template v-if="batch.status === 'empty'">—</template>
                  <b v-else-if="batchStats(batch).fail" class="t-rose">{{ batchStats(batch).fail }}</b>
                  <template v-else>0</template>
                </div>
                <div class="pg-status"><span class="pill" :class="statusPill(batch.status).cls">{{ statusPill(batch.status).label }}</span></div>
              </div>
            </div>
            <div class="notice"><Icon name="info" :size="16" /><span>{{ noticeText }}</span></div>
          </section>
        </div>

        <div class="split stretch">
          <section class="card panel chart-panel">
            <div class="panel-head">
              <h2 class="panel-title bar-peach">成绩分布 · 已确认批次</h2>
              <span class="spacer" />
              <label v-for="(s,i) in series" :key="i" class="legend"><i :style="{ background: s.color }" />
                <select v-if="distributions.length > 2" v-model="compare[i]" :aria-label="'对比批次 ' + (i+1)">
                  <option v-for="d in distributions" :key="d.name" :disabled="compare[1-i] === d.name">{{ d.name }}</option>
                </select>
                <template v-else>{{ s.name }}</template>
              </label>
            </div>
            <svg v-if="chart" class="chart" :viewBox="`0 0 ${chart.W} ${chart.H}`" role="img" aria-label="分数段分布折线图">
              <defs>
                <filter id="tipShadow" x="-20%" y="-20%" width="140%" height="160%">
                  <feDropShadow dx="0" dy="4" stdDeviation="6" flood-color="#1f2a54" flood-opacity=".12" />
                </filter>
                <linearGradient v-for="l in chart.lines" :id="l.id" :key="l.id" x1="0" x2="0" y1="0" y2="1">
                  <stop offset="0" :stop-color="l.color" stop-opacity=".16" />
                  <stop offset="1" :stop-color="l.color" stop-opacity="0" />
                </linearGradient>
              </defs>
              <rect v-for="(b, i) in chart.bands" :key="`b${i}`" :x="b.x" :y="24" :width="b.w" :height="chart.H - 60" fill="#f8f9fc" />
              <g v-for="g in chart.grid" :key="`g${g.v}`">
                <line x1="44" x2="740" :y1="g.y" :y2="g.y" stroke="#eceef3" :stroke-dasharray="g.dash" />
                <text x="34" :y="g.y + 4" text-anchor="end" class="ax">{{ g.v }}%</text>
              </g>
              <text v-for="(b, i) in BANDS" :key="`x${i}`" :x="chart.xs[i]" :y="chart.H - 10" text-anchor="middle" class="ax">{{ b.label }}</text>
              <g v-for="l in chart.lines" :key="`l${l.id}`">
                <path :d="l.area" :fill="`url(#${l.id})`" />
                <path :d="l.line" fill="none" :stroke="l.color" stroke-width="3" stroke-linecap="round" />
                <circle v-for="(p, i) in l.pts" :key="`c${i}`" :cx="p[0]" :cy="p[1]" r="5" fill="#fff" :stroke="l.color" stroke-width="2.5" />
              </g>
              <g v-for="(t, i) in chart.tips" :key="`t${i}`" :transform="`translate(${t.x},${t.y})`">
                <rect width="116" height="44" rx="10" fill="#fff" filter="url(#tipShadow)" />
                <circle cx="14" cy="16" r="4" :fill="t.color" />
                <text x="24" y="20" class="tip-t">{{ t.title }}</text>
                <text x="14" y="35" class="tip-s">{{ t.sub }}</text>
              </g>
            </svg>
            <div v-else class="empty-block tight">
              <span class="kpi-icon tone-muted" style="background: var(--surface-2); color: var(--faint)"><Icon name="chart" :size="22" /></span>
              <b>暂无已确认批次</b>
              <p>成绩分布只统计已确认批次里已录入的成绩；草稿与未录入都不进入分布。</p>
            </div>
            <p class="panel-hint chart-foot">按分数段人数占比统计，仅含已录入成绩；未录入不计入任何分数段。</p>
          </section>

          <section class="card panel">
            <div class="panel-head">
              <h2 class="panel-title bar-lavender">待办提醒</h2>
              <span class="spacer" />
              <span class="panel-hint">{{ todos.length }} 项</span>
              <button v-if="todos.length > 3" class="link-btn" @click="allTodos = !allTodos">{{ allTodos ? '收起' : '展开全部' }}</button>
            </div>
            <div v-for="t in allTodos ? todos : todos.slice(0, 3)" :key="t.title" class="list-card todo-card" :class="t.accent">
              <div><h4>{{ t.title }}</h4><div class="sub">{{ t.text }}</div></div>
              <button class="btn btn-soft btn-sm" type="button" @click="openTodo(t)">{{ t.action }}</button>
            </div>
            <div v-if="!todos.length" class="empty-block tight">
              <b>暂无待办</b>
              <p>所有批次要么已确认，要么没有学生需要处理。</p>
            </div>
          </section>
        </div>

        <section class="card panel">
          <div class="panel-head">
            <h2 class="panel-title bar-peach">最近变更记录</h2>
            <span class="spacer" />
            <button v-if="changes().length > 4" class="link-btn" type="button" @click="allRecords = !allRecords">{{ allRecords ? '收起' : '查看全部 ' + changes().length + ' 条' }}</button>
          </div>
          <div class="record-grid">
            <p v-if="!changes().length" class="panel-hint">暂无变更记录</p>
            <div v-for="item in allRecords ? changes() : changes().slice(0, 4)" :key="item.id || item.time + item.change" class="record">
              <div class="record-body">
                <h4>{{ item.change }}</h4>
                <div class="sub">{{ item.target }}</div>
                <div class="record-meta"><Icon name="clock" :size="14" />{{ item.time.slice(5) }} · {{ item.who }}</div>
              </div>
              <span class="record-icon" :class="`tone-${item.tone}`"><Icon :name="item.kind === 'batch' ? 'refresh' : 'edit'" :size="16" /></span>
            </div>
          </div>
          <p v-if="!changes().length" class="panel-hint">还没有变更记录。</p>
        </section>
      </template>
    </template>
  </AppShell>
</template>

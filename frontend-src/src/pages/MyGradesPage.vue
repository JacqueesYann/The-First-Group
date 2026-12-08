<script setup>
import { computed, ref, watch } from 'vue'
import Icon from '../components/Icon.vue'
import AppShell from '../components/AppShell.vue'
import { api } from '../services/api.js'
import { go } from '../services/router.js'
import { clearSession, notify, semesters, store } from '../services/store.js'
import { PASS_LINE, student } from '../data/mock.js'
import { plainText } from '../services/text.js'

const props = defineProps({ state: { type: Object, default: null } })

const COLOR = { primary: '#4f7cf7', rose: '#e5534b', mint: '#34b083' }
const variant = computed(() => props.state?.preset?.variant || 'default')

const semesterId = ref('2026-1')
const filter = ref('all')
const query = ref('')
const loading = ref(false)
const error = ref('')
const banner = ref(null)

const semester = computed(() => semesters().find((s) => s.id === semesterId.value) || semesters()[0])

/** 展示用课程集：状态变体只影响展示口径 */
const list = computed(() => {
  if (variant.value === 'empty') return []
  const grades = semester.value.grades
  if (variant.value === 'allpending') return grades.map((g) => ({ ...g, status: 'pending', score: null }))
  return grades
})

const isPub = (g) => g.status === 'published'
const published = computed(() => list.value.filter(isPub))
const pending = computed(() => list.value.filter((g) => !isPub(g)))
const failCount = computed(() => published.value.filter((g) => g.score < PASS_LINE).length)
const avg = computed(() => {
  if (!published.value.length) return null
  const total = published.value.reduce((sum, g) => sum + g.score, 0)
  const value = total / published.value.length
  return Number.isInteger(value) ? String(value) : value.toFixed(1)
})
const top3 = computed(() => [...published.value].sort((a, b) => b.score - a.score).slice(0, 3))

const filtered = computed(() => {
  const q = query.value.trim().toLowerCase()
  return list.value.filter((g) => {
    const statusOk = filter.value === 'all' || (filter.value === 'published' ? isPub(g) : !isPub(g))
    const textOk = !q || `${g.code} ${g.name}`.toLowerCase().includes(q)
    return statusOk && textOk
  })
})

const subtitle = computed(() => {
  const total = list.value.length
  const pub = published.value.length
  const klass = store.session?.role === 'student' ? (student.klass) : student.klass
  return `${klass} · 学号 ${store.session?.username || student.no} · ${semester.value.label}共 ${total} 门课程，${pub} 门已公布${total - pub ? `、${total - pub} 门未公布` : ''}`
})

/* ---------------- 折线图（沿用 work 原型的几何与样式） ---------------- */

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

function splitLabel(name, room) {
  const width = [...name].reduce((w, ch) => w + (ch.charCodeAt(0) > 255 ? 12 : 6.5), 0)
  if (width <= room) return [name]
  const paren = name.indexOf('（')
  const space = name.indexOf(' ')
  const cut = paren > 0 ? paren : space > 0 ? space : Math.ceil(name.length / 2)
  return [name.slice(0, cut).trim(), name.slice(cut).trim()].filter(Boolean)
}

const chart = computed(() => {
  const items = list.value
  if (!items.length) return null
  const W = 760; const H = 320; const L = 32; const R = 8; const T = 30; const B = 46
  const band = (W - L - R) / items.length
  const xs = items.map((_, i) => L + band * (i + 0.5))
  const y = (v) => T + (H - T - B) * (1 - v / 100)
  const grid = [0, 20, 40, 60, 80, 100].map((v) => ({ v, y: y(v), dash: v ? '4 4' : '' }))
  const bands = xs.map((x, i) => (i % 2 ? null : { x: x - band / 2, w: band })).filter(Boolean)
  const labels = items.map((g, i) => ({ x: xs[i], lines: splitLabel(g.name, band - 10) }))
  const pts = []
  items.forEach((g, i) => { if (isPub(g)) pts.push({ x: xs[i], y: y(g.score), g }) })
  const line = pts.length > 1
    ? { d: smoothPath(pts.map((p) => [p.x, p.y])), area: `${smoothPath(pts.map((p) => [p.x, p.y]))} L${pts[pts.length - 1].x},${y(0)} L${pts[0].x},${y(0)} Z` }
    : null
  const dots = pts.map((p) => ({ ...p, color: p.g.score < PASS_LINE ? COLOR.rose : COLOR.primary, ty: Math.max(T - 6, p.y - 30) }))
  const locks = items.map((g, i) => (isPub(g) ? null : { x: xs[i], y: y(30) })).filter(Boolean)
  return { W, H, L, R, B, grid, bands, labels, line, dots, locks, passY: y(PASS_LINE), none: !pts.length }
})

/* ---------------- 状态预设 ---------------- */

watch(() => props.state, () => apply(), { immediate: true })

function apply() {
  const v = variant.value
  error.value = ''
  loading.value = false
  banner.value = null
  semesterId.value = '2026-1'
  filter.value = 'all'
  query.value = ''

  if (v === 'loading') { loading.value = true; return }
  if (v === 'error') {
    loading.value = true
    api.load('成绩总览', 'error').catch((e) => { error.value = e.message }).finally(() => { loading.value = false })
    return
  }
  if (v === 'fail') {
    banner.value = { tone: 'danger', text: `<b>CS201 数据库原理 55/100</b>：已公布且不及格，用玫红标记并计入不及格统计；平均分与最高三门仍按已公布成绩计算。` }
    return
  }
  if (v === 'pass') {
    filter.value = 'published'
    banner.value = { tone: 'ok', text: `<b>GE101 大学英语（三）86/100</b>：已公布且及格，参与平均分、最高三门与图表折线。` }
    return
  }
  if (v === 'zero') {
    banner.value = { tone: 'warn', text: `<b>CS202 操作系统 0/100</b>：0 分是教师最终确认后的合法成绩，判为不及格，<b>不能显示成“未录入”</b>。` }
    return
  }
  if (v === 'allpending') {
    banner.value = { tone: 'info', text: '本学期所有课程都未公布：图表、表格、摘要都不出现任何分值，平均分显示为「—」而不是 0。' }
    return
  }
  if (v === 'empty') {
    banner.value = { tone: 'info', text: '你还没有加入任何课程：不伪造平均分、不出现除零，课程表与图表都给出空态。' }
    return
  }
  if (v === 'nomatch') {
    filter.value = 'published'
    query.value = 'zzz'
    return
  }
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

function scoreCell(g) {
  if (!isPub(g)) return { locked: true, text: '未公布' }
  return { locked: false, text: `${g.score}/100`, cls: g.score < PASS_LINE ? 'fail' : g.score >= 85 ? 'high' : 'pass' }
}

function logout() {
  clearSession()
  go('login')
}
</script>

<template>
  <AppShell role="student">
    <div class="page-head">
      <div>
        <h1 class="page-title">你好，{{ store.session?.displayName || student.name }}</h1>
        <p class="page-sub">{{ subtitle }}</p>
      </div>
      <div class="head-actions">
        <label class="input sem-select" title="选择学期">
          <Icon name="calendar" :size="15" />
          <select v-model="semesterId">
            <option v-for="s in semesters()" :key="s.id" :value="s.id">{{ s.label }}{{ s.current ? '（当前）' : '' }}</option>
          </select>
          <Icon name="chevronDown" :size="14" />
        </label>
      </div>
    </div>

    <!-- 加载中 -->
    <template v-if="loading && !error">
      <div class="split stretch grades-top">
        <section class="card panel">
          <div class="panel-head"><span class="sk sk-line lg" style="width: 120px" /><span class="spacer" /><span class="loading-note"><span class="spinner" />正在加载成绩…</span></div>
          <span class="sk sk-block" style="height: 300px" />
        </section>
        <div class="side-stack">
          <section class="card panel"><span class="sk sk-line lg" style="width: 100px" /><div class="sk-stack" style="margin-top:16px"><span v-for="i in 3" :key="i" class="sk sk-cell" /></div></section>
          <section class="card panel"><span class="sk sk-line lg" style="width: 100px" /><div class="sk-stack" style="margin-top:16px"><span class="sk sk-line lg" style="width:50%" /><span class="sk sk-line" /></div></section>
        </div>
      </div>
      <section class="card panel"><div class="sk-stack"><span class="sk sk-line" style="height:30px" /><span v-for="i in 6" :key="i" class="sk sk-cell" /></div></section>
    </template>

    <!-- 失败 -->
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

      <div class="split stretch grades-top">
        <section class="card panel chart-panel">
          <div class="panel-head">
            <h2 class="panel-title bar-peach">课程成绩</h2>
            <span class="spacer" />
            <span class="legend"><i :style="{ background: COLOR.primary }" />已公布成绩</span>
            <span class="legend"><i :style="{ background: COLOR.rose }" />不及格</span>
            <span class="legend"><i :style="{ background: COLOR.mint }" />及格线 {{ PASS_LINE }}</span>
          </div>

          <svg v-if="chart" class="chart" :viewBox="`0 0 ${chart.W} ${chart.H}`" role="img" aria-label="各课程成绩折线图">
            <defs>
              <filter id="tipShadow" x="-30%" y="-40%" width="160%" height="200%">
                <feDropShadow dx="0" dy="3" stdDeviation="4" flood-color="#1f2a54" flood-opacity=".14" />
              </filter>
              <linearGradient id="gScore" x1="0" x2="0" y1="0" y2="1">
                <stop offset="0" :stop-color="COLOR.primary" stop-opacity=".16" />
                <stop offset="1" :stop-color="COLOR.primary" stop-opacity="0" />
              </linearGradient>
            </defs>
            <rect v-for="(b, i) in chart.bands" :key="`b${i}`" :x="b.x" :y="30" :width="b.w" :height="chart.H - 76" fill="#f8f9fc" />
            <g v-for="g in chart.grid" :key="`g${g.v}`">
              <line :x1="chart.L" :x2="chart.W - chart.R" :y1="g.y" :y2="g.y" stroke="#eceef3" :stroke-dasharray="g.dash" />
              <text :x="chart.L - 10" :y="g.y + 4" text-anchor="end" class="ax">{{ g.v }}</text>
            </g>
            <text v-for="(l, i) in chart.labels" :key="`x${i}`" :x="l.x" :y="chart.H - chart.B + 18" text-anchor="middle" class="ax">
              <tspan v-for="(line, li) in l.lines" :key="li" :x="l.x" :dy="li ? 14 : 0">{{ line }}</tspan>
            </text>
            <line :x1="chart.L" :x2="chart.W - chart.R" :y1="chart.passY" :y2="chart.passY" :stroke="COLOR.mint" stroke-width="1.5" stroke-dasharray="6 5" />
            <template v-if="chart.line">
              <path :d="chart.line.area" fill="url(#gScore)" />
              <path :d="chart.line.d" fill="none" :stroke="COLOR.primary" stroke-width="3" stroke-linecap="round" />
            </template>
            <g v-for="l in chart.locks" :key="`lock${l.x}`" :transform="`translate(${l.x},${l.y})`">
              <rect x="-34" y="-14" width="68" height="28" rx="14" fill="#fff" stroke="#d5d9e2" stroke-dasharray="4 3" />
              <text x="0" y="5" text-anchor="middle" class="tip-s">未公布</text>
            </g>
            <g v-for="d in chart.dots" :key="`dot${d.x}`">
              <rect :x="d.x - 21" :y="d.ty" width="42" height="22" rx="11" fill="#fff" filter="url(#tipShadow)" />
              <text :x="d.x" :y="d.ty + 15" text-anchor="middle" class="tip-t" :style="{ fill: d.color }">{{ d.g.score }}</text>
              <circle :cx="d.x" :cy="d.y" r="5.5" fill="#fff" :stroke="d.color" stroke-width="2.5" />
            </g>
            <text v-if="chart.none" :x="(chart.L + chart.W - chart.R) / 2" y="96" text-anchor="middle" class="tip-s">
              {{ list.length ? '本学期暂无已公布成绩' : '还没有任何课程成绩' }}
            </text>
          </svg>

          <div v-else class="empty-block">
            <span class="kpi-icon tone-sky"><Icon name="award" :size="24" /></span>
            <b>还没有课程成绩</b>
            <p>你还没有加入任何课程，因此没有可以展示的成绩曲线。</p>
          </div>

          <p class="panel-hint chart-foot">未公布的课程不画点、不显示分数；0 分是教师确认后的合法成绩，计入不及格。</p>
        </section>

        <div class="side-stack">
          <section class="card panel top-panel">
            <div class="panel-head">
              <h2 class="panel-title bar-lavender">最高 3 门</h2>
              <span class="spacer" />
              <span class="panel-hint">仅已公布课程</span>
            </div>
            <div v-for="(g, i) in top3" :key="g.code" class="top-item">
              <div class="top-line"><b>{{ g.name }}</b><span class="num">{{ g.score }}<small>/100</small></span></div>
              <div class="progress">
                <span :style="{ width: `${g.score}%`, '--fill': g.score < PASS_LINE ? 'var(--rose)' : ['var(--mint)', 'var(--lavender)', 'var(--peach)'][i] }" />
              </div>
            </div>
            <p v-if="!top3.length" class="panel-hint top-empty"><Icon name="lock" :size="16" />本学期还没有已公布的成绩</p>
          </section>

          <section class="card panel ov-panel">
            <div class="panel-head"><h2 class="panel-title bar-mint">本学期概览</h2></div>
            <div class="ov-avg">
              <span>平均分</span><b class="num">{{ avg ?? '—' }}</b>
              <small>{{ published.length ? `按 ${published.length} 门已公布课程计算` : '暂无已公布课程' }}</small>
            </div>
            <div class="ov-stats">
              <div><span>已公布</span><b>{{ published.length }}</b><small>/ {{ list.length }}</small></div>
              <div><span>不及格</span><b :class="{ 't-rose': failCount }">{{ failCount }}</b></div>
              <div><span>未公布</span><b>{{ pending.length }}</b></div>
            </div>
          </section>
        </div>
      </div>

      <section class="card panel">
        <div class="panel-head">
          <h2 class="panel-title">全部课程成绩</h2>
          <span class="tag">共 {{ list.length }} 门</span>
          <span class="spacer" />
          <div class="chip-tabs">
            <button type="button" :class="{ active: filter === 'all' }" @click="filter = 'all'">全部</button>
            <button type="button" :class="{ active: filter === 'published' }" @click="filter = 'published'">已公布</button>
            <button type="button" :class="{ active: filter === 'pending' }" @click="filter = 'pending'">未公布</button>
          </div>
          <label class="input sm search-box">
            <Icon name="search" :size="14" />
            <input v-model="query" placeholder="按课程名或代码筛选">
          </label>
        </div>

        <table v-if="filtered.length" class="table grades-table">
          <colgroup>
            <col style="width: 30%"><col style="width: 14%"><col style="width: 14%"><col style="width: 15%"><col style="width: 13%"><col style="width: 14%">
          </colgroup>
          <thead><tr><th>课程名称</th><th>课程代码</th><th>任课教师</th><th>公布状态</th><th>判定</th><th class="right">成绩</th></tr></thead>
          <tbody>
            <tr v-for="g in filtered" :key="g.code">
              <td class="course-name">{{ g.name }}</td>
              <td class="num muted">{{ g.code }}</td>
              <td>{{ g.teacher }}</td>
              <td>
                <span class="pill" :class="isPub(g) ? 'pill-ok' : 'pill-muted'">{{ isPub(g) ? '已公布' : '未公布' }}</span>
              </td>
              <td>
                <span v-if="!isPub(g)" class="muted">—</span>
                <span v-else-if="g.score < PASS_LINE" class="pill pill-fail">不及格</span>
                <span v-else class="muted">及格</span>
              </td>
              <td class="right">
                <span v-if="scoreCell(g).locked" class="score-badge locked"><Icon name="lock" :size="13" />未公布</span>
                <span v-else class="score-badge" :class="scoreCell(g).cls">{{ scoreCell(g).text }}</span>
              </td>
            </tr>
          </tbody>
        </table>

        <div v-else class="grade-none empty-block">
          <span class="kpi-icon tone-sky"><Icon name="search" :size="22" /></span>
          <b>{{ list.length ? '没有匹配的课程' : '还没有课程成绩' }}</b>
          <p>{{ list.length ? '换个关键词或筛选条件试试；清除条件可以恢复完整列表。' : '本学期你还没有加入任何课程，因此没有成绩可以展示。' }}</p>
          <button v-if="list.length" class="btn btn-ghost btn-sm" type="button" @click="clearFilters">清除筛选条件</button>
        </div>

        <div class="notice">
          <Icon name="shield" :size="16" />
          <span>{{ pending.length ? '每门课程独立判断是否公布，教师最终确认前不显示任何分数。' : '本学期所有课程均已公布。' }}你只能看到本人的最终成绩，看不到他人数据，也看不到教师的录入过程。</span>
        </div>
      </section>
    </template>
  </AppShell>
</template>

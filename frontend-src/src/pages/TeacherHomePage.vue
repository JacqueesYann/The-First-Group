<script setup>
import {desk, refreshDesk} from '../services/desk.js'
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
  if (desk.value) return desk.value.distributions
  const out = []
  viewCourses.value.forEach((c) => c.batches.forEach((b) => {
    if (b.status !== 'confirmed') return
    const entered = b.grades.filter((g) => g.score !== null && g.score !== undefined)
    if (!entered.length) return
    out.push({
      name: `${c.code} × ${b.klass}`,
      values: BANDS.map((band) => Math.round((entered.filter((g) => band.test(Number(g.score))).length / entered.length) * 1000) / 10),
    })
  }))
  return out
})
const compare = ref(['', ''])
watch(distributions, () => { compare.value = distributions.value.slice(0, 2).map(s => s.name) }, { immediate: true })
const series = computed(() => compare.value.map((name,i) => {
  const data = distributions.value.find(s => s.name === name)
  return { ...data, color: i ? 'var(--comparison)' : 'var(--signal)' }
}))

// Use the same percentage scale for both confirmed batches.
const scale = computed(() => Math.max(40, Math.ceil(Math.max(0, ...series.value.flatMap(s => s.values)) / 20) * 20))
function peak(values) {
  const max = Math.max(...values)
  const labels = BANDS.filter((_, i) => values[i] === max).map(band => band.label)
  return labels.length === 1 ? labels[0] + ' 分占比最高（' + max + '%）' : labels.length + ' 个分数段并列最高（各 ' + max + '%）'
}

const todos = computed(() => {
  if (desk.value) return desk.value.items
  const list = []
  viewCourses.value.forEach((c) => c.batches.forEach((b) => {
    const s = batchStats(b)
    if (b.status === 'empty') {
      list.push({ accent: 'accent-lavender', courseName: c.name, title: `${c.code} × ${b.klass}`, text: '该班暂无学生，先去加课程成员', action: '加成员', rank: 500, course: c.code, klass: b.klass, focus: 'members' })
    } else if (b.status === 'draft' && s.missing) {
      const all = s.missing === s.total
      list.push({
        accent: all ? 'accent-amber' : 'accent-primary',
        courseName: c.name, title: `${c.code} × ${b.klass}`,
        text: all ? `全班 ${s.total} 人均未录入` : `还有 ${s.missing} 人未录入`,
        action: '去录入',
        rank: (all ? 1000 : 0) + s.missing,
        course: c.code, klass: b.klass, focus: 'grades',
      })
    } else if (b.status === 'draft' && s.total) {
      list.push({ accent: 'accent-primary', courseName: c.name, title: c.code + ' × ' + b.klass, text: '录入完成，待核对公布', action: '去核对', rank: 0, course: c.code, klass: b.klass, focus: 'grades' })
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
      await refreshDesk()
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
          <span class="sk sk-line w60" style="width: min(320px, 80vw)" />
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
          <p class="page-sub">{{ today }}　·　本学期 {{ stats.courses }} 门课程</p>
        </div>
        <div class="head-actions">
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

        <div class="teaching">
          <div class="overview card">
            <dl class="metrics">
              <div><dt>未录入人数</dt><dd :class="{ 'has-gaps': stats.missing }">{{ stats.missing }}</dd></div>
              <div><dt>已确认批次</dt><dd>{{ stats.confirmed }} <small>/ {{ stats.batches }}</small></dd></div>
              <div><dt>不及格人数</dt><dd>{{ stats.fail }}</dd></div>
            </dl>
            <section class="queue">
              <div class="row-title">
                <h2>待办事项 <span>{{ todos.length }}</span></h2>
                <button v-if="todos.length > 3" class="link-btn" type="button" :aria-expanded="allTodos" @click="allTodos = !allTodos">{{ allTodos ? '收起' : '展开全部' }}</button>
              </div>
              <div v-for="t in allTodos ? todos : todos.slice(0, 3)" :key="t.title" class="todo-card" :class="t.accent">
                <div>
                  <h3>{{ t.courseName }} <small>· {{ t.klass }}</small></h3>
                  <p><span>{{ t.focus === 'members' ? '待补充' : t.rank ? '待录入' : '待核对' }}</span>{{ t.text }}</p>
                </div>
                <button class="btn btn-soft btn-sm" type="button" :title="t.title" @click="openTodo(t)">{{ t.action }}</button>
              </div>
              <div v-if="!todos.length" class="empty-block tight"><b>暂无待办</b><p>当前没有需要处理的批次。</p></div>
            </section>
            <section class="distribution">
              <div class="row-title">
                <h2>成绩分布</h2>
                <div class="comparisons">
                  <label v-for="(s,i) in series" :key="i" class="legend"><i :style="{ background: s.color }" />
                    <select v-if="distributions.length > 2" v-model="compare[i]" :aria-label="'对比批次 ' + (i+1)">
                      <option v-for="d in distributions" :key="d.name" :disabled="compare[1-i] === d.name">{{ d.name }}</option>
                    </select>
                    <template v-else>{{ s.name }}</template>
                  </label>
                </div>
              </div>
              <div v-if="series.length" class="plot" role="group" aria-label="已确认批次各分数段人数占比">
                <div v-for="tick in [scale, scale / 2, 0]" :key="tick" class="tick" :style="{ bottom: tick / scale * 100 + '%' }">{{ tick }}%</div>
                <div v-for="(band, i) in BANDS" :key="band.label" class="band">
                  <div v-for="line in series" :key="line.name" class="column" role="img"
                    :aria-label="line.name + ' · ' + band.label + ' 分 · ' + line.values[i] + '%'"
                    :style="{ height: line.values[i] / scale * 100 + '%', background: line.color }"
                    :title="line.name + ' · ' + band.label + ' 分 · ' + line.values[i] + '%'">
                    <span>{{ line.values[i] }}%</span>
                  </div>
                  <span class="band-label">{{ band.label }}</span>
                  <div class="compact-values" aria-hidden="true">
                    <span v-for="line in series" :key="line.name">{{ line.values[i] }}%</span>
                  </div>
                </div>
              </div>
              <div v-else class="empty-block tight">
                <span class="kpi-icon tone-muted" style="background: var(--surface-2); color: var(--faint)"><Icon name="chart" :size="22" /></span>
                <b>暂无已确认批次</b>
                <p>成绩分布只统计已确认批次里已录入的成绩；草稿与未录入都不进入分布。</p>
              </div>
              <p v-if="series.length" class="panel-hint">仅含已确认批次的已录入成绩，未录入不计入不及格。</p>
              <div v-if="series.length" class="peaks">
                <span v-for="line in series" :key="line.name">{{ line.name }} · {{ peak(line.values) }}</span>
              </div>
            </section>
          </div>
          <div class="details">
            <section class="card panel batches">
              <div class="panel-head">
                <h2 class="panel-title">课程批次</h2>
                <span class="spacer" />
                <span class="panel-hint">每个班级独立确认</span>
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
                  <button type="button" class="link-btn pg-klass" :title="batch.status === 'empty' ? '添加成员' : '查看成绩'" @click="go('workspace', { course: course.code, klass: batch.klass, focus: batch.status === 'empty' ? 'members' : 'grades' })">{{ batch.klass }}</button>
                  <div class="pg-count num">{{ batchStats(batch).total }} 人</div>
                  <div class="pg-bar">
                    <template v-if="batchStats(batch).total">
                      <div class="progress"><span :style="{ width: `${batchStats(batch).pct}%`, '--fill': batch.status === 'confirmed' ? 'var(--mint)' : 'var(--primary)' }" /></div>
                      <span class="num">{{ batchStats(batch).entered }}/{{ batchStats(batch).total }}</span>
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
              <div class="notice"><Icon name="info" :size="16" /><span>{{ noticeText }}</span></div></section>
            <section class="card panel activity">
              <div class="panel-head">
                <h2 class="panel-title">最近变更记录</h2>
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
              </div></section>
          </div>
        </div>
      </template>
    </template>
  </AppShell>
</template>

<style scoped src="../styles/teacher-home.css"></style>

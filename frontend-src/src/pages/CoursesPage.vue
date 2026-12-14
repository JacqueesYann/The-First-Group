<script setup>
import { computed, nextTick, onMounted, onUnmounted, reactive, ref, watch } from 'vue'
import Icon from '../components/Icon.vue'
import AppShell from '../components/AppShell.vue'
import { api } from '../services/api.js'
import { go, route } from '../services/router.js'
import { courses, notify, store } from '../services/store.js'
import { batchStats, courseStats } from '../data/mock.js'
import { plainText } from '../services/text.js'
import { createCourse, push, renameCourse } from '../services/remote.js'

const props = defineProps({ state: { type: Object, default: null } })

const variant = computed(() => props.state?.preset?.variant || 'default')
const filter = ref('all')
const loading = ref(false)
const error = ref('')
const banner = ref(null)

const dialog = reactive({ open: false, mode: 'new', code: '', name: '', originalCode: '', error: '' })
const saving = ref(false)
async function submitCourse() {
  if (saving.value) return
  saving.value = true
  try {
    if (dialog.mode === 'edit') await saveEdit()
    else await saveNew()
  } finally { saving.value = false }
}

const DOT = { confirmed: 'var(--mint)', draft: 'var(--amber)', empty: 'var(--faint)' }

/** alldone 只影响展示：把非空批次视为已确认，不改写共享数据 */
const viewCourses = computed(() => {
  if (variant.value === 'empty') return []
  const list = courses()
  if (variant.value !== 'alldone') return list
  return list.map((c) => ({
    ...c,
    batches: c.batches.map((b) => ({ ...b, status: 'confirmed' })),
  }))
})

const counts = computed(() => ({
  all: viewCourses.value.length,
  draft: viewCourses.value.filter((c) => c.batches.some((b) => b.status !== 'confirmed')).length,
  done: viewCourses.value.filter((c) => c.batches.length && c.batches.every((b) => b.status === 'confirmed')).length,
}))

const visible = computed(() => viewCourses.value.filter((c) => {
  if (filter.value === 'done') return c.batches.length && c.batches.every((b) => b.status === 'confirmed')
  if (filter.value === 'draft') return c.batches.some((b) => b.status !== 'confirmed')
  return true
}))

const summary = computed(() => {
  const batches = viewCourses.value.flatMap((c) => c.batches)
  return {
    courses: viewCourses.value.length,
    batches: batches.length,
    confirmed: batches.filter((b) => b.status === 'confirmed').length,
  }
})

function percent(course) {
  if (!course.batches.length) return 0
  return Math.round((course.batches.filter((b) => b.status === 'confirmed').length / course.batches.length) * 100)
}

function allDone(course) {
  return course.batches.length > 0 && course.batches.every((b) => b.status === 'confirmed')
}

function memberCount(course) {
  return course.batches.reduce((sum, b) => sum + b.grades.length, 0)
}

watch(() => props.state, () => apply(), { immediate: true })

function apply() {
  const v = variant.value
  error.value = ''
  loading.value = false
  banner.value = null
  filter.value = v === 'alldone' ? 'done' : 'all'

  if (v === 'loading') { loading.value = true; return }
  if (v === 'error') {
    loading.value = true
    api.load('课程列表', 'error').catch((e) => { error.value = e.message }).finally(() => { loading.value = false })
    return
  }
  if (v === 'nomembers') {
    if (!courses().some((c) => c.code === 'CS105')) {
      courses().push({
        code: 'CS105',
        name: '人工智能导论',
        tone: 'sky',
        teacher: '王建国',
        batches: [{ klass: '数据科学2202', status: 'empty', version: 0, savedAt: null, grades: [] }],
      })
    }
    banner.value = {
      tone: 'warn',
      text: 'CS105 × 数据科学2202 暂无成员：成员数为 <b>0</b>，进度 0/1。可以进入工作台把班级成员加入该课程批次。',
    }
    return
  }
  if (v === 'dupcode') {
    openNew()
    dialog.code = 'CS101'
    dialog.name = '数据结构（重修班）'
    nextTick(() => saveNew())
  }
}

function retry() {
  error.value = ''
  loading.value = true
  api.load('课程列表', 'ok').finally(() => { loading.value = false })
  notify('已重新拉取课程列表', 'ok')
}

function openNew() {
  Object.assign(dialog, { open: true, mode: 'new', code: '', name: '', originalCode: '', error: '' })
}
function openEdit(course) {
  Object.assign(dialog, {
    open: true,
    mode: 'edit',
    code: course.code,
    name: course.name,
    originalCode: course.code,
    error: '',
  })
}
function closeDialog() { dialog.open = false }

async function saveNew() {
  dialog.error = ''
  const code = dialog.code.trim().toUpperCase()
  const name = dialog.name.trim()
  if (!code || !name) { dialog.error = '课程代码与名称都必填。'; return }
  if (!/^[A-Z]{2,4}\d{2,4}$/.test(code)) { dialog.error = '课程代码格式如 CS105（2–4 位字母 + 2–4 位数字）。'; return }
  if (courses().some((c) => c.code.toUpperCase() === code)) {
    dialog.error = `课程代码 ${code} 已存在（对应「${courses().find((c) => c.code.toUpperCase() === code).name}」），不能重复创建。`
    notify(`新建被拒：课程代码 ${code} 已存在`, 'error')
    return
  }
  const ok = await push(() => createCourse(code, name))
  if (!ok) return
  const added = { code, name, tone: 'sky', teacher: store.session?.displayName || '王建国', batches: [] }
  courses().push(added)
  if (store.mode === 'api') store.teacherCourses.push(added)
  filter.value = 'all'
  banner.value = { tone: 'ok', text: `已创建课程 <b>${code} · ${name}</b>；还没有班级批次，进入工作台后可加入班级与成员。` }
  notify(`已创建课程 ${code}`, 'ok')
  closeDialog()
}

async function saveEdit() {
  dialog.error = ''
  const code = dialog.originalCode
  const name = dialog.name.trim()
  if (!name) { dialog.error = '课程名称不能为空。'; return }
  if (name.length > 80) { dialog.error = '课程名称不能超过 80 个字。'; return }
  const target = courses().find((c) => c.code === code)
  const ok = await push(() => renameCourse(code, name))
  if (!ok) return
  if (target) target.name = name
  const original = store.teacherCourses.find(c => c.code === code)
  if (original) original.name = name
  banner.value = { tone: 'ok', text: `已更新课程 <b>${code}</b> 的名称为「${name}」；课程代码作为引用键保持不变。` }
  notify(`课程 ${code} 已更新`, 'ok')
  closeDialog()
}

function openWorkspace(course, focus) {
  go('workspace', { course: course.code, focus })
}

function onEsc(event) {
  if (event.key === 'Escape' && dialog.open && !saving.value) closeDialog()
}
onMounted(() => {
  window.addEventListener('keydown', onEsc)
  if (route.query.create) openNew()
})
onUnmounted(() => window.removeEventListener('keydown', onEsc))
</script>

<template>
  <AppShell role="teacher" nav="courses">
    <div class="page-head">
      <div>
        <h1 class="page-title">我的课程</h1>
        <p class="page-sub">共 {{ summary.courses }} 门课程 · {{ summary.batches }} 个班 · 已确认 {{ summary.confirmed }} 个</p>
      </div>
      <div class="head-actions">
        <button class="btn btn-primary" type="button" @click="openNew"><Icon name="plus" :size="16" />新建课程</button>
      </div>
    </div>

    <!-- 加载中 -->
    <template v-if="loading && !error">
      <div class="toolbar"><span class="sk sk-line" style="width: 280px; height: 32px" /><span class="sk sk-line" style="width: 200px" /></div>
      <div class="course-grid">
        <article v-for="i in 4" :key="i" class="card course-card">
          <div class="cc-top"><span class="sk sk-circle" /><div class="sk-stack" style="flex:1"><span class="sk sk-line w25" /><span class="sk sk-line lg" style="width:60%" /></div></div>
          <div class="sk-stack"><span class="sk sk-line" style="height: 48px" /><span class="sk sk-line" style="height: 6px" /></div>
          <div class="sk-stack"><span class="sk sk-line w40" /></div>
          <div class="sk-stack"><span class="sk sk-line" style="height: 32px; width: 60%" /></div>
        </article>
      </div>
      <p class="loading-note" style="justify-content:center;display:flex;margin-top:16px"><span class="spinner" />正在加载课程列表…</p>
    </template>

    <!-- 加载失败 -->
    <section v-else-if="error" class="card fail-panel fail-card">
      <span class="kpi-icon tone-rose"><Icon name="alert" :size="24" /></span>
      <h3>课程列表加载失败</h3>
      <p>{{ error }} 这是「失败」，不是「没有课程」：页面不会把错误渲染成空列表，也不会显示逾期数据。</p>
      <div class="fail-actions"><button class="btn btn-primary" type="button" @click="retry"><Icon name="refresh" :size="16" />重试</button></div>
    </section>

    <template v-else>
      <!-- 空：无课程 -->
      <section v-if="!viewCourses.length" class="card panel">
        <div class="empty-block">
          <span class="kpi-icon tone-peach"><Icon name="book" :size="24" /></span>
          <b>还没有课程</b>
          <p>课程按任课关系建立。新建课程后，把班级加入批次，即可开始录入与确认成绩。</p>
          <button class="btn btn-primary" type="button" @click="openNew"><Icon name="plus" :size="16" />新建课程</button>
        </div>
      </section>

      <template v-else>
        <div v-if="banner" class="notice block" :class="banner.tone" style="margin-bottom: 18px">
          <Icon :name="banner.tone === 'warn' ? 'info' : 'checkCircle'" :size="16" />
          <span class="notice-body">{{ plainText(banner.text) }}</span>
        </div>

        <div class="toolbar">
          <div class="chip-tabs">
            <button type="button" :class="{ active: filter === 'all' }" @click="filter = 'all'">全部 {{ counts.all }}</button>
            <button type="button" :class="{ active: filter === 'draft' }" @click="filter = 'draft'">有草稿 {{ counts.draft }}</button>
            <button type="button" :class="{ active: filter === 'done' }" @click="filter = 'done'">全部已确认 {{ counts.done }}</button>
          </div>
          <span class="legend-group">
            <span class="legend"><i style="background: var(--mint)" />已确认</span>
            <span class="legend"><i style="background: var(--amber)" />草稿</span>
            <span class="legend"><i style="background: var(--faint)" />暂无学生</span>
          </span>
        </div>

        <div v-if="visible.length" class="course-grid">
          <article v-for="course in visible" :key="course.code" class="card course-card">
            <div class="cc-top">
              <span class="kpi-icon" :class="`tone-${course.tone}`"><Icon name="book" :size="20" /></span>
              <div class="cc-title">
                <span class="code-chip" :class="`tone-${course.tone}`">{{ course.code }}</span>
                <h3>{{ course.name }}</h3>
              </div>
              <button class="icon-btn" type="button" aria-label="修改课程" @click="openEdit(course)"><Icon name="edit" :size="16" /></button>
            </div>

            <div class="cc-stats">
              <div><span class="kpi-note">班级数</span><b>{{ course.batches.length }}</b></div>
              <div><span class="kpi-note">课程成员</span><b>{{ memberCount(course) }}</b></div>
              <div><span class="kpi-note">已确认</span><b>{{ course.batches.filter((b) => b.status === 'confirmed').length }} / {{ course.batches.length }}</b></div>
            </div>

            <div class="progress"><span :style="{ width: `${percent(course)}%`, '--fill': allDone(course) ? 'var(--mint)' : 'var(--primary)' }" /></div>

            <div class="cc-batches">
              <span v-for="b in course.batches" :key="b.klass" class="tag">
                <i class="dot" :style="{ background: DOT[b.status] }" />{{ b.klass }}<template v-if="!b.grades.length"> · 0 人</template>
              </span>
              <span v-if="!course.batches.length" class="tag">尚未加入班级</span>
            </div>

            <div v-if="!course.batches.length" class="notice">
              <Icon name="info" :size="16" />
              <span>该课程还没有班级批次：先加入班级，成绩录入才有可录学生。</span>
            </div>
            <div v-else-if="!memberCount(course)" class="notice warn">
              <Icon name="alert" :size="16" />
              <span>课程暂无成员：批次存在但人数为 0，进度不会凭空显示百分比。</span>
            </div>

            <div class="cc-actions">
              <button class="btn btn-ghost btn-sm" type="button" @click="openWorkspace(course, 'members')"><Icon name="users" :size="14" />成员</button>
              <button class="btn btn-ghost btn-sm" type="button" @click="openWorkspace(course, 'grades')"><Icon name="edit" :size="14" />成绩</button>
              <button class="btn btn-ghost btn-sm" type="button" @click="openWorkspace(course, 'stats')"><Icon name="chart" :size="14" />统计</button>
              <button class="btn btn-primary btn-sm cc-go" type="button" @click="openWorkspace(course)">进入工作台 <Icon name="arrowRight" :size="14" /></button>
            </div>
          </article>
        </div>

        <div v-else class="course-empty card panel">
          <div class="empty-block tight">
            <span class="kpi-icon tone-sky"><Icon name="filter" :size="22" /></span>
            <b>{{ filter === 'done' ? '还没有全部确认的课程' : '当前筛选下没有课程' }}</b>
            <p>{{ filter === 'done' ? '所有课程都还有草稿批次；把每个班级都最终确认后才会出现在这里。' : '切换到「全部」可以看到完整课程列表。' }}</p>
            <button class="btn btn-ghost btn-sm" type="button" @click="filter = 'all'">查看全部课程</button>
          </div>
        </div>
      </template>

      <div class="notice course-note">
        <Icon name="shield" :size="16" />
        <span><b>只看得到自己的课程：</b>服务端按登录凭据过滤，他人课程不会出现在列表里，而不是「显示了但点不动」。</span>
      </div>
    </template>

    <!-- 新建 / 修改课程弹窗 -->
    <div v-if="dialog.open" class="dialog-backdrop" @click.self="!saving && closeDialog()">
      <section class="dialog-card" role="dialog" aria-modal="true" :inert="saving"
        @keydown.enter="!$event.isComposing && $event.target.tagName === 'INPUT' && submitCourse()">
        <button class="dialog-close" type="button" aria-label="关闭" @click="closeDialog"><Icon name="x" :size="16" /></button>
        <h2>{{ dialog.mode === 'edit' ? '修改课程' : '新建课程' }}</h2>
        <p class="dialog-sub">{{ dialog.mode === 'edit' ? '课程代码是引用键，不可修改；这里只更新课程名称。' : '课程代码是唯一标识，创建后作为批次、成绩与导航的依据。' }}</p>
        <div class="dialog-fields">
          <div class="field">
            <label for="c-code">课程代码</label>
            <div class="input" :class="{ error: dialog.error }"><input id="c-code" v-model="dialog.code" :disabled="dialog.mode === 'edit'" placeholder="例如 CS105" style="text-transform: uppercase"></div>
          </div>
          <div class="field">
            <label for="c-name">课程名称</label>
            <div class="input"><input id="c-name" v-model="dialog.name" placeholder="例如 人工智能导论"></div>
          </div>
        </div>
        <div v-if="dialog.error" class="danger-note" role="alert">{{ dialog.error }}</div>
        <div class="dialog-actions">
          <button class="btn btn-ghost" type="button" @click="closeDialog">取消</button>
          <button class="btn btn-primary" type="button" :disabled="saving" @click="submitCourse">{{ saving ? '保存中…' : dialog.mode === 'edit' ? '保存修改' : '创建课程' }}</button>
        </div>
      </section>
    </div>
  </AppShell>
</template>

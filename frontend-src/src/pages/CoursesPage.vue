<script setup>
import { vModal, vFocusLoop } from '../components/modal.js'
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

const query = ref('')
const detail = ref(null)
const detailDialog = ref(null)
const createdInPreview = ref([])
const semester = computed(() => store.mode === 'api'
  ? store.teacherSemesters.find(term => term.id === store.teacherSemester)?.label
  : store.data.semesters.find(term => term.current)?.label)

const badges = {
  confirmed: { cls: 'pill-ok', label: '已确认' },
  draft: { cls: 'pill-draft', label: '草稿' },
  empty: { cls: 'pill-muted', label: '暂无学生' },
}

function courseBadge(course) {
  if (!course.batches.length) return { cls: 'pill-muted', label: '待分班' }
  if (!memberCount(course)) return { cls: 'pill-muted', label: '待加成员' }
  if (allDone(course)) return { cls: 'pill-ok', label: '全部已确认' }
  if (course.batches.some(b => b.status === 'empty')) return { cls: 'pill-draft', label: '待补成员' }
  if (course.batches.some(b => b.status === 'draft' && batchStats(b).missing)) {
    return { cls: 'pill-draft', label: '待录入' }
  }
  return { cls: 'pill-draft', label: '待确认' }
}

function resetSearch() {
  query.value = ''
  filter.value = 'all'
}

async function showDetails(course) {
  detail.value = course
  await nextTick()
  detailDialog.value?.showModal()
}

function openBatch(course, batch) {
  go('workspace', { course: course.code, klass: batch.klass, focus: batch.status === 'empty' ? 'members' : 'grades' })
}

watch(() => store.teacherSemester, () => {
  resetSearch()
  banner.value = null
  detailDialog.value?.close()
})

/** alldone 只影响展示：把非空批次视为已确认，不改写共享数据 */
const viewCourses = computed(() => {
  if (variant.value === 'empty') return courses().filter(c => createdInPreview.value.includes(c.code))
  const list = courses()
  if (variant.value !== 'alldone') return list
  return list.map((c) => ({
    ...c,
    batches: c.batches.map((b) => ({ ...b, status: 'confirmed' })),
  }))
})

const matches = computed(() => {
  const q = query.value.trim().toLowerCase()
  return viewCourses.value.filter(c => !q || [c.name, c.code, ...c.batches.map(b => b.klass)]
    .some(value => value.toLowerCase().includes(q)))
})

// Keep empty batches in the original pending group. A course without any
// batches is a separate case and must never count as fully confirmed.
const filters = computed(() => [
  { id: 'all', label: '全部', test: () => true },
  { id: 'draft', label: '未全部确认', test: c => c.batches.some(b => b.status !== 'confirmed') },
  { id: 'done', label: '全部已确认', test: allDone },
  ...(viewCourses.value.some(c => !c.batches.length)
    ? [{ id: 'unassigned', label: '待分班', test: c => !c.batches.length }] : []),
])
const counts = computed(() => Object.fromEntries(filters.value.map(item =>
  [item.id, matches.value.filter(item.test).length]
)))
const visible = computed(() => {
  const active = filters.value.find(item => item.id === filter.value)
  return active ? matches.value.filter(active.test) : matches.value
})

const summary = computed(() => {
  const batches = viewCourses.value.flatMap((c) => c.batches)
  return {
    courses: viewCourses.value.length,
    batches: batches.length,
    confirmed: batches.filter((b) => b.status === 'confirmed').length,
  }
})

function allDone(course) {
  return course.batches.length > 0 && course.batches.every((b) => b.status === 'confirmed')
}

function memberCount(course) {
  return course.batches.reduce((sum, b) => sum + b.grades.length, 0)
}

watch(() => props.state, () => apply(), { immediate: true })

function apply() {
  const v = variant.value
  createdInPreview.value = []
  query.value = ''
  detailDialog.value?.close()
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
  if (variant.value === 'empty') createdInPreview.value.push(code)
  resetSearch()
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
  query.value = ''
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
    <div class="page-head catalog-head">
      <div>
        <h1 class="page-title">我的课程</h1>
        <p v-if="!loading && !error" class="page-sub"><span>{{ semester || '当前学期' }}　·　</span>{{ summary.courses }} 门课程　·　{{ summary.batches ? '已确认 ' + summary.confirmed + ' / ' + summary.batches + ' 个批次' : '暂无班级批次' }}</p>
      </div>
      <div v-if="loading || error || viewCourses.length" class="head-actions">
        <button class="btn btn-primary" type="button" @click="openNew"><Icon name="plus" :size="16" />新建课程</button>
      </div>
    </div>

    <!-- 加载中 -->
    <template v-if="loading && !error">
      <div class="catalog-tools"><span class="sk sk-line" style="width:min(100%,320px);height:38px" /></div>
      <div class="course-grid catalog" aria-busy="true">
        <article v-for="i in 4" :key="i" class="card course-card">
          <div class="cc-top"><div class="sk-stack" style="flex:1"><span class="sk sk-line w25" /><span class="sk sk-line lg" style="width:60%" /></div></div>
          <div class="sk-stack"><span class="sk sk-line" style="height: 48px" /><span class="sk sk-line" style="height: 6px" /></div>
          <div class="sk-stack"><span class="sk sk-line w40" /></div>
          <div class="sk-stack"><span class="sk sk-line" style="height: 32px; width: 60%" /></div>
        </article>
      </div>
      <p role="status" class="loading-note" style="justify-content:center;display:flex;margin-top:16px"><span class="spinner" />正在加载课程列表…</p>
    </template>

    <!-- 加载失败 -->
    <section v-else-if="error" class="card fail-panel fail-card">
      <span class="kpi-icon tone-rose"><Icon name="alert" :size="24" /></span>
      <h3>课程列表加载失败</h3>
      <p>{{ error }} 请检查网络连接后重试。</p>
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

        <div class="catalog-tools" role="search" aria-label="检索课程">
          <div class="chip-tabs" aria-label="按课程状态筛选">
            <button v-for="item in filters" :key="item.id" type="button" :aria-pressed="filter === item.id"
              :class="{ active: filter === item.id }" @click="filter = item.id">
              {{ item.label }} <span>{{ counts[item.id] }}</span>
            </button>
          </div>
          <label class="input course-search">
            <Icon name="search" :size="16" />
            <input v-model="query" type="search" aria-label="搜索课程名称、代码或班级" placeholder="搜索课程名称、代码或班级">
          </label>
        </div>
        <div v-if="query.trim()" class="search-result" role="status">
          找到 {{ visible.length }} 门课程
          <button type="button" class="link-btn" @click="query = ''">清空搜索</button>
        </div>

        <div v-if="visible.length" class="course-grid catalog">
          <article v-for="course in visible" :key="course.code" class="card course-card"
            :class="{ inspecting: detail?.code === course.code }">
            <header class="course-heading">
              <div>
                <h2><button type="button" class="course-name" aria-haspopup="dialog" @click="showDetails(course)">
                  {{ course.name }} <Icon name="chevronRight" :size="16" />
                </button></h2>
              </div>
              <span class="pill" :class="courseBadge(course).cls">{{ courseBadge(course).label }}</span>
              <button class="icon-btn" type="button" aria-label="修改课程" :title="'修改课程 · ' + course.name" @click="openEdit(course)">
                <Icon name="edit" :size="16" />
              </button>
            </header>
            <p class="course-meta">{{ course.code }}　·　{{ semester || '当前学期' }}</p>
            <div class="batch-summary">
              <span><b>{{ course.batches.length }}</b> 个班级　·　<b>{{ memberCount(course) }}</b> 名成员</span>
              <span v-if="course.batches.length">已确认 <b>{{ courseStats(course).confirmed }} / {{ course.batches.length }}</b></span>
            </div>
            <div v-if="course.batches.length" class="progress" aria-hidden="true"><span :style="{ width: courseStats(course).pct + '%', '--fill': allDone(course) ? 'var(--mint)' : 'var(--primary)' }" /></div>
            <div v-if="course.batches.length" class="batch-links">
              <button v-for="batch in course.batches" :key="batch.klass" type="button"
                class="pill batch-link" :class="badges[batch.status].cls"
                :title="batch.status === 'empty' ? '管理班级成员' : '查看班级成绩'" @click="openBatch(course, batch)">
                {{ batch.klass }} · {{ badges[batch.status].label }}
              </button>
            </div>
            <p v-else class="setup-tip">尚未加入班级。进入工作台，添加首个班级批次。</p>
            <p v-if="course.batches.length && !memberCount(course)" class="setup-tip">课程暂无成员，点击班级即可添加。</p>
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
            <b>{{ query.trim() ? '没有匹配的课程' : '当前筛选下没有课程' }}</b>
            <p>{{ query.trim() ? '请检查课程名称、代码或班级，或切换课程状态。' : '切换到全部课程查看其他状态。' }}</p>
            <button class="btn btn-ghost btn-sm" type="button" @click="resetSearch">查看全部课程</button>
          </div>
        </div>
      </template>

      <p v-if="viewCourses.length" class="catalog-help"><Icon name="info" :size="14" />仅显示本人任教的课程。点击课程名查看详情，点击班级进入对应批次。</p>
    </template>

    <dialog v-focus-loop v-if="detail" ref="detailDialog" class="dialog-backdrop course-detail"
      aria-labelledby="detail-title" @close="detail = null" @click.self="detailDialog.close()">
      <section class="detail-body">
        <header class="course-heading">
          <div>
            <h2 id="detail-title">{{ detail.name }}</h2>
            <p>{{ detail.code }}　·　{{ semester || '当前学期' }}</p>
          </div>
          <button type="button" class="icon-btn" aria-label="关闭课程详情" @click="detailDialog.close()"><Icon name="x" :size="16" /></button>
        </header>
        <p class="detail-meta">任课教师 {{ detail.teacher || store.session?.displayName }}　·　{{ memberCount(detail) }} 名成员</p>
        <h3>班级批次 · {{ detail.batches.length }}</h3>
        <button v-for="batch in detail.batches" :key="batch.klass" type="button" class="batch-row" @click="openBatch(detail, batch)">
          <span>
            <strong>{{ batch.klass }}</strong>
            <small v-if="batch.grades.length">已录入 {{ batchStats(batch).entered }} / {{ batch.grades.length }} 人　·　未录入 {{ batchStats(batch).missing }} 人</small>
            <small v-else>添加课程成员</small>
          </span>
          <span class="pill" :class="badges[batch.status].cls">{{ badges[batch.status].label }}</span>
          <Icon name="chevronRight" :size="16" />
        </button>
        <p v-if="!detail.batches.length" class="setup-tip">尚未加入班级，可在工作台创建批次。</p>
        <div class="dialog-actions">
          <button class="btn btn-ghost" type="button" @click="openWorkspace(detail, 'stats')">课程统计</button>
          <button class="btn btn-primary" type="button" @click="openWorkspace(detail)">进入工作台 <Icon name="arrowRight" :size="14" /></button>
        </div>
      </section>
    </dialog>

    <!-- 新建 / 修改课程弹窗 -->
    <dialog v-modal @cancel.prevent aria-labelledby="courses-dialog-title" v-if="dialog.open" class="dialog-backdrop" @click.self="!saving && closeDialog()">
      <section class="dialog-card" :inert="saving"
        @keydown.enter="!$event.isComposing && $event.target.tagName === 'INPUT' && submitCourse()">
        <button class="dialog-close" type="button" aria-label="关闭" @click="closeDialog"><Icon name="x" :size="16" /></button>
        <h2 id="courses-dialog-title">{{ dialog.mode === 'edit' ? '修改课程' : '新建课程' }}</h2>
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
    </dialog>
  </AppShell>
</template>

<style scoped src="../styles/courses.css"></style>

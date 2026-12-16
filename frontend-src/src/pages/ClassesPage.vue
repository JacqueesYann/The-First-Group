<script setup>
import { vModal, vFocusLoop } from '../components/modal.js'
import { computed, nextTick, onMounted, onUnmounted, reactive, ref, watch } from 'vue'
import Icon from '../components/Icon.vue'
import AppShell from '../components/AppShell.vue'
import { api } from '../services/api.js'
import { classes, findClass, notify, pushChange, pushStatusChange, statusChanges, store } from '../services/store.js'
import { plainText } from '../services/text.js'
import { STATUS_OPTIONS } from '../data/mock.js'
import { route } from '../services/router.js'
import {
  addStudent, createClass, deleteClass, push, renameClass, renameStudent, transferStudent, updateEnrollment, loadTeacher,
} from '../services/remote.js'

const canManage = computed(() => store.mode === 'mock' || store.session?.role === 'admin')
const props = defineProps({ state: { type: Object, default: null } })

const variant = computed(() => props.state?.preset?.variant || 'default')
const loading = ref(false)
const error = ref('')
const selected = ref('计算机2101')
const query = ref('')
const statusFilter = ref('')
const banner = ref(null)

const TONES = ['blue', 'lavender', 'mint', 'peach', 'sky', 'rose']
const ENROLL_LABELS = { profile: '档案更正', major: '专业调整', status: '学籍状态' }

const dialog = reactive({
  open: false, kind: '', error: '',
  name: '', no: '', studentName: '', target: '', student: null, replacing: false,
  enrollYear: '', major: '', status: 'enrolled', reason: '',
})

const currentClass = computed(() => findClass(selected.value))
const roster = computed(() => currentClass.value?.students || [])
const unassigned = computed(() => store.data.unassigned || [])
const totalStudents = computed(() => classes().reduce((sum, c) => sum + c.students.length, 0) + unassigned.value.length)
const newCount = computed(() => roster.value.filter((s) => s.isNew).length)

const directoryQuery = ref('')
const enrollmentFilter = ref('')
const accountFilter = ref('')
const profileDrawer = ref(null)
const hasFilters = computed(() => Boolean(query.value.trim() || enrollmentFilter.value || accountFilter.value))
const enrolledCount = computed(() => roster.value.filter(s => (s.status || 'enrolled') === 'enrolled').length)
const directoryGroups = computed(() => {
  const q = directoryQuery.value.trim().toLowerCase()
  const matches = classes().filter(c => c.name.toLowerCase().includes(q))
  return [
    { label: '有学生', items: matches.filter(c => c.students.length) },
    { label: '空班级', items: matches.filter(c => !c.students.length) },
  ].filter(group => group.items.length)
})
const personalChanges = computed(() => {
  const no = dialog.student?.no
  return no == null ? [] : statusChanges().filter(row => String(row.no) === String(no))
})

function clearFilters() {
  query.value = ''
  enrollmentFilter.value = ''
  accountFilter.value = ''
}

watch(selected, () => {
  enrollmentFilter.value = ''
  accountFilter.value = ''
})
watch(() => route.key, () => { directoryQuery.value = '' })

const filtered = computed(() => {
  const q = query.value.trim().toLowerCase()
  return roster.value.filter(s =>
    (!q || `${s.no} ${s.name}`.toLowerCase().includes(q)) &&
    (!enrollmentFilter.value || (s.status || 'enrolled') === enrollmentFilter.value) &&
    (!accountFilter.value || accountPill(s.no).label === accountFilter.value)
  )
})

const accountOf = (no) => store.data.accounts.find((a) => a.username === no)
const accountPill = (no) => {
  const acc = accountOf(no)
  if (!acc) return { cls: 'pill-muted', label: '未开通' }
  if (acc.status === 'disabled') return { cls: 'pill-fail', label: '已停用' }
  return { cls: 'pill-ok', label: '已开通' }
}

const statusPill = (status) => {
  const label = STATUS_OPTIONS.find((o) => o.value === status)?.label || '在读'
  if (status === 'enrolled') return { cls: 'pill-ok', label }
  if (status === 'suspended') return { cls: 'pill-draft', label }
  if (status === 'withdrawn') return { cls: 'pill-fail', label }
  return { cls: 'pill-muted', label }
}

const filteredStatusChanges = computed(() => {
  const q = statusFilter.value.trim().toLowerCase()
  const rows = statusChanges()
  if (!q) return rows
  return rows.filter((r) => `${r.no} ${r.name} ${r.typeLabel} ${r.reason || ''}`.toLowerCase().includes(q))
})

function nowText() {
  const d = new Date()
  const pad = (n) => String(n).padStart(2, '0')
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())} ${pad(d.getHours())}:${pad(d.getMinutes())}`
}

/* ---------------- 状态预设 ---------------- */

watch(() => props.state, () => apply(), { immediate: true })
watch(() => route.key, () => {
  if (props.state) return
  clearFilters()
  selected.value = findClass(route.query.klass)?.name || classes()[0]?.name || ''
  query.value = route.query.no || ''
  if (route.query.klass) nextTick(() => document.querySelector('.master-detail > :last-child')?.scrollIntoView({ block: 'start' }))
}, { immediate: true })

function apply() {
  const v = variant.value
  error.value = ''
  loading.value = false
  banner.value = null
  selected.value = '计算机2101'
  clearFilters()

  if (v === 'addsuccess') {
    // 与真实「添加学生」走同一条路径，产物即状态：新行 + 计数更新 + 成功反馈
    const klass = '计算机2101'
    const student = { no: '20230111', name: '林嘉', isNew: true, enrollYear: '2023', major: '计算机科学与技术', status: 'enrolled', statusLabel: '在读' }
    const target = findClass(klass)
    if (target && !target.students.some((s) => s.no === student.no)) {
      target.students.push(student)
      store.data.accounts.push({ username: student.no, password: '123456', role: 'student', displayName: student.name, status: 'active' })
      banner.value = {
        tone: 'ok',
        text: `已添加 <b>${student.name}（${student.no}）</b>；登录账号已同步创建（初始口令 123456，首次登录需修改）。名单与人数已更新。`,
      }
    }
    return
  }
  if (v === 'dupno') {
    openAdd()
    dialog.no = '20230102'
    dialog.studentName = '王芳'
    nextTick(() => saveAdd())
    return
  }
  if (v === 'noclass') {
    store.data.classes = []
    selected.value = ''
    return
  }
  if (v === 'emptyroster' && store.mode === 'mock') {
    // 仅在空名单预设中补充一个空班，不清空已有班级的学生。
    const empty = classes().find(klass => klass.students.length === 0)
    if (!empty) store.data.classes.push({ id: 'demo-empty', name: '数据科学2203', tone: 'sky', students: [] })
    selected.value = empty?.name || '数据科学2203'
    return
  }
  if (v === 'rename') { openRename(currentClass.value); return }
  if (v === 'delete') { openDelete(currentClass.value); return }
  if (v === 'searchnone') { query.value = '赵老师'; return }
  if (v === 'searchhit') { query.value = '2023010'; return }
  if (v === 'noselect') { selected.value = ''; return }
  if (v === 'loading') { loading.value = true; return }
  if (v === 'error') {
    loading.value = true
    api.load('班级目录', 'error').catch((e) => { error.value = e.message }).finally(() => { loading.value = false })
  }
}

function retry() {
  error.value = ''
  loading.value = true
  api.load('班级目录', 'ok').finally(() => { loading.value = false })
  notify('已重新拉取班级目录', 'ok')
}

/* ---------------- 交互 ---------------- */

function selectClass(name) {
  selected.value = name
  clearFilters()
  directoryQuery.value = ''
  banner.value = null
  nextTick(() => {
    const panel = document.querySelector('.roster-panel')
    const top = document.querySelector('.topbar')?.getBoundingClientRect().bottom || 0
    if (panel && panel.getBoundingClientRect().top < top) panel.scrollIntoView({ block: 'start' })
  })
}

function openAdd() {
  Object.assign(dialog, { open: true, kind: 'add', error: '', no: '', studentName: '', name: '', target: '', student: null })
  if (!selected.value) {
    dialog.error = '请先在左侧选择一个班级，再添加学生。'
  }
}
function openNewClass() {
  Object.assign(dialog, { open: true, kind: 'newClass', error: '', name: '', no: '', studentName: '', target: '', student: null })
}
function openRename(klass) {
  if (!klass) return
  Object.assign(dialog, { open: true, kind: 'rename', error: '', name: klass.name, target: klass.name, student: null })
}
function openDelete(klass) {
  if (!klass) return
  Object.assign(dialog, { open: true, kind: 'delete', error: '', name: klass.name, target: klass.name, student: null })
}
function openEditStudent(student) {
  Object.assign(dialog, {
    open: true,
    kind: 'editStudent',
    error: '',
    no: student.no,
    name: student.name,
    studentName: '',
    target: selected.value || '',
    student,
  })
}
function openEnrollment(student) {
  Object.assign(dialog, {
    open: true, kind: 'enrollment', error: '', student,
    enrollYear: student.enrollYear || String(student.no || '').slice(0, 4),
    major: student.major || '', status: student.status || 'enrolled', reason: '',
  })
}
function closeDialog() {
  profileDrawer.value?.close()
  dialog.open = false
}

watch(() => dialog.open, async open => {
  if (open && dialog.kind === 'enrollment') {
    await nextTick()
    profileDrawer.value?.showModal()
  }
})

function showHistory() {
  const log = document.getElementById('enrollment-log')
  log?.focus({ preventScroll: true })
  log?.scrollIntoView({ block: 'start' })
}

async function saveAdd() {
  dialog.error = ''
  const no = dialog.no.trim()
  const name = dialog.studentName.trim()
  if (!no || !name) { dialog.error = '学号与姓名都必填。'; return }
  if (!/^\d{6,12}$/.test(no)) { dialog.error = '学号应为 6–12 位数字。'; return }
  const dup = classes().some((c) => c.students.some((s) => s.no === no)) || unassigned.value.some((s) => s.no === no)
  if (dup) {
    dialog.error = `学号 ${no} 已存在，不能重复创建学生；请改为转班或直接编辑原记录。`
    notify(`添加被拒：学号 ${no} 已存在`, 'error')
    return
  }
  const target = findClass(selected.value)
  if (!target) { dialog.error = '请先选择班级。'; return }
  target.students.push({ no, name, isNew: true, enrollYear: no.slice(0, 4), major: '计算机科学与技术', status: 'enrolled', statusLabel: '在读' })
  store.data.accounts.push({ username: no, password: '123456', role: 'student', displayName: name, status: 'active' })
  let initialPassword = ''
  const ok = await push(() => addStudent(selected.value, no, name), {
    onOk: (res) => { initialPassword = res.data?.initialPassword || '' },
  })
  if (!ok) return
  banner.value = { tone: 'ok', text: `已添加 ${name}（${no}）；登录账号已同步创建${initialPassword ? `，初始口令 ${initialPassword}` : ''}，首次登录需修改。` }
  notify(`已添加 ${name}（${no}）`, 'ok')
  closeDialog()
}

async function saveNewClass() {
  dialog.error = ''
  const name = dialog.name.trim()
  if (!name) { dialog.error = '班级名称必填。'; return }
  if (classes().some((c) => c.name === name)) { dialog.error = `班级「${name}」已存在。`; return }
  if (store.mode !== 'api') store.data.classes.push({ id: `C${Date.now()}`, name, tone: TONES[classes().length % TONES.length], students: [] })
  const ok = await push(() => createClass(name))
  if (!ok) return
  selected.value = name
  banner.value = { tone: 'ok', text: `已创建班级 <b>${name}</b>，可以开始添加学生。` }
  notify(`已创建班级 ${name}`, 'ok')
  closeDialog()
}

async function saveRename() {
  dialog.error = ''
  const name = dialog.name.trim()
  if (!name) { dialog.error = '班级名称必填。'; return }
  if (classes().some((c) => c.name === name && c.name !== dialog.target)) { dialog.error = '该班级名称已被占用。'; return }
  const klass = findClass(dialog.target)
  if (!klass) { dialog.error = '班级不存在。'; return }
  const before = klass.name
  const affected = store.data.courses.flatMap((c) => c.batches).filter((b) => b.klass === before).length
  const rosterCount = klass.students.length
  klass.name = name
  // 班级改名只影响名称展示：课程批次的成员与成绩仍按原关系保留
  store.data.courses.forEach((c) => c.batches.forEach((b) => { if (b.klass === before) b.klass = name }))
  const ok = await push(() => renameClass(before, name))
  if (!ok) return
  selected.value = name
  banner.value = {
    tone: 'info',
    text: `已把「${before}」重命名为「<b>${name}</b>」：名单 <b>${rosterCount} 人</b>、历史课程关系 <b>${affected} 个批次</b>及其成绩全部保持原样。`,
  }
  notify(`已重命名为 ${name}（人数与成绩未变）`, 'ok')
  closeDialog()
}

async function saveDelete() {
  const klass = findClass(dialog.target)
  if (!klass) { closeDialog(); return }
  const rosterCount = klass.students.length
  const affected = store.data.courses.flatMap((c) => c.batches).filter((b) => b.klass === klass.name).length
  // 只删班级关系：学生转入「无班级归属」，课程批次与成绩保留
  klass.students.forEach((s) => {
    store.data.unassigned.push({ ...s, klass: null, formerKlass: klass.name })
    pushChange({
      target: `${s.no} ${s.name}`,
      change: `班级归属 ${klass.name} → 无班级归属`,
      from: klass.name,
      to: '无班级归属',
      reason: `删除班级 ${klass.name}，学生与成绩保留`,
      tone: 'amber',
      kind: 'batch',
    })
  })
  const removedName = klass.name
  store.data.classes = store.data.classes.filter((c) => c.name !== klass.name)
  const ok = await push(() => deleteClass(removedName))
  if (!ok) return
  selected.value = classes()[0]?.name || ''
  banner.value = {
    tone: 'warn',
    text: `已删除班级 <b>${klass.name}</b>：只删除班级关系。<b>${rosterCount} 名学生</b>转入「无班级归属」，<b>${affected} 个课程批次</b>及其成绩记录全部保留，不级联删除。`,
  }
  notify(`已删除班级 ${klass.name}（学生与成绩保留）`, 'error')
  closeDialog()
}

async function saveEditStudent() {
  dialog.error = ''
  const name = dialog.name.trim()
  const no = dialog.student?.no || dialog.no
  if (!name) { dialog.error = '姓名必填。'; return }
  const to = findClass(dialog.target)
  if (!to) { dialog.error = '请选择所属班级。'; return }
  const from = currentClass.value
  if (!from || !dialog.student) { dialog.error = '当前没有选中班级。'; return }

  const nameChanged = name !== dialog.student.name
  const classChanged = to.name !== from.name
  if (!nameChanged && !classChanged) {
    closeDialog()
    return
  }

  if (nameChanged) {
    dialog.student.name = name
    const account = store.data.accounts.find((a) => a.username === no)
    if (account) account.displayName = name
    const ok = await push(() => renameStudent(no, name))
    if (!ok) return
  }

  if (classChanged) {
    const index = from.students.findIndex((s) => s.no === no)
    if (index < 0) { dialog.error = '学生不在当前名单中。'; return }
    const [student] = from.students.splice(index, 1)
    student.name = name
    to.students.push({ ...student, isNew: false })
    const ok = await push(() => transferStudent(no, to.name))
    if (!ok) return
    banner.value = {
      tone: 'info',
      text: `已把 <b>${name}（${no}）</b>从「${from.name}」转到「${to.name}」：只更新当前归属，历史课程成员关系与成绩不变。`,
    }
  }

  if (nameChanged && classChanged) {
    notify(`已更新 ${no}：姓名与班级`, 'ok')
  } else if (nameChanged) {
    notify(`已把 ${no} 的姓名改为 ${name}`, 'ok')
  } else {
    notify(`已转班到 ${to.name}`, 'ok')
  }
  closeDialog()
}

async function saveEnrollment() {
  dialog.error = ''
  const student = dialog.student
  if (!student) { dialog.error = '请先选择学生。'; return }
  const enrollYear = dialog.enrollYear.trim()
  const major = dialog.major.trim()
  const status = dialog.status
  if (!/^\d{4}$/.test(enrollYear)) { dialog.error = '入学年份应为 4 位数字。'; return }
  if (!major) { dialog.error = '专业不能为空。'; return }

  const diffs = []
  if (enrollYear !== (student.enrollYear || '')) {
    diffs.push({ type: 'profile', from: student.enrollYear || null, to: enrollYear })
  }
  if (major !== (student.major || '')) {
    diffs.push({ type: 'major', from: student.major || null, to: major })
  }
  if (status !== (student.status || 'enrolled')) {
    diffs.push({ type: 'status', from: statusPill(student.status).label, to: statusPill(status).label })
  }
  if (!diffs.length) { dialog.error = '学籍信息没有变化，无需保存。'; return }
  const reason = dialog.reason.trim()
  if (!reason) { dialog.error = '学籍异动必须填写原因。'; return }

  diffs.forEach((d) => pushStatusChange({
    no: student.no, name: student.name, type: d.type,
    typeLabel: ENROLL_LABELS[d.type], from: d.from, to: d.to, reason,
  }))
  student.enrollYear = enrollYear
  student.major = major
  student.status = status
  student.statusLabel = statusPill(status).label
  student.statusUpdatedAt = nowText()

  const ok = await push(() => updateEnrollment(student.no, { enrollYear, major, status, reason }))
  if (!ok) return
  banner.value = {
    tone: 'info',
    text: `已更新 <b>${student.name}（${student.no}）</b>的学籍档案：${statusPill(status).label} · ${major} · ${enrollYear} 级，${diffs.length} 项异动已留痕。`,
  }
  notify(`已更新 ${student.name} 的学籍档案`, 'ok')
  closeDialog()
}

const submitting = ref(false)
async function submitDialog() {
  if (submitting.value) return
  const map = {
    add: saveAdd,
    newClass: saveNewClass,
    rename: saveRename,
    delete: saveDelete,
    editStudent: saveEditStudent,
    enrollment: saveEnrollment,
  }
  submitting.value = true
  try {
    await map[dialog.kind]?.()
    if (!dialog.open && ['add', 'newClass'].includes(dialog.kind)) clearFilters()
    if (!dialog.open && ['rename', 'newClass', 'delete'].includes(dialog.kind)) directoryQuery.value = ''
    if (!dialog.open && store.mode === 'api') {
      // bootstrap 使用字符串返回长整型班级 ID，开设批次时不能用本地临时 ID。
      const res = await loadTeacher()
      if (res.status !== 200) notify('名单刷新失败，请重新加载页面', 'error')
    }
  } finally { submitting.value = false }
}

function onEsc(event) {
  if (event.key === 'Escape' && dialog.open && !submitting.value) closeDialog()
}
onMounted(() => window.addEventListener('keydown', onEsc))
onUnmounted(() => window.removeEventListener('keydown', onEsc))

const classOptions = computed(() => classes().map((c) => c.name))
</script>

<template>
  <AppShell role="teacher" nav="classes">
    <div class="page-head">
      <div>
        <h1 class="page-title">班级与学生</h1>
        <p v-if="!loading && !error" class="page-sub">{{ canManage ? '学籍管理' : '仅显示任课班级，学籍由管理员维护' }}　·　{{ classes().length }} 个班级　·　学生总数 {{ totalStudents }} 人</p>
      </div>
      <button v-if="canManage && !loading && !error" class="btn btn-ghost" type="button" @click="showHistory">
        <Icon name="history" :size="16" />学籍异动记录
      </button>
    </div>

    <!-- 加载中 / 失败 -->
    <template v-if="loading && !error">
      <div class="master-detail">
        <section class="card panel">
          <div class="panel-head"><span class="sk sk-line lg" style="width:100px" /></div>
          <div class="sk-stack"><span v-for="i in 4" :key="i" class="sk sk-cell" style="height: 40px" /></div>
        </section>
        <section class="card panel">
          <div class="panel-head"><span class="sk sk-line lg" style="width:180px" /><span class="spacer" /><span class="loading-note"><span class="spinner" />正在加载名单…</span></div>
          <div class="sk-stack"><span v-for="i in 8" :key="i" class="sk sk-cell" /></div>
        </section>
      </div>
    </template>

    <section v-else-if="error" class="card fail-panel fail-card">
      <span class="kpi-icon tone-rose"><Icon name="alert" :size="24" /></span>
      <h3>班级目录加载失败</h3>
      <p>{{ error }} 右侧不会显示上一次的名单，避免把旧数据当成新结果。</p>
      <div class="fail-actions"><button class="btn btn-primary" type="button" @click="retry"><Icon name="refresh" :size="16" />重试</button></div>
    </section>

    <template v-else>
      <div v-if="banner" class="notice block" :class="banner.tone">
        <Icon :name="banner.tone === 'warn' ? 'alert' : banner.tone === 'ok' ? 'checkCircle' : 'info'" :size="16" />
        <span class="notice-body">{{ plainText(banner.text) }}</span>
      </div>

      <div class="master-detail register card">
        <section class="directory" aria-label="班级目录">
          <div class="directory-head">
            <h2>班级目录</h2>
            <button v-if="canManage" class="icon-btn" type="button" aria-label="新建班级" title="新建班级" @click="openNewClass"><Icon name="plus" :size="16" /></button>
          </div>
          <div v-if="!classes().length" class="empty-block tight">
            <b>还没有班级</b>
            <button v-if="canManage" class="btn btn-primary btn-sm" type="button" @click="openNewClass">创建首个班级</button>
          </div>
          <template v-else>
            <label class="input directory-search">
              <Icon name="search" :size="16" />
              <input v-model="directoryQuery" type="search" placeholder="搜索班级" aria-label="搜索班级">
            </label>
            <div class="groups">
              <div v-for="group in directoryGroups" :key="group.label" class="group">
                <h3>{{ group.label }} · {{ group.items.length }}</h3>
                <button v-for="klass in group.items" :key="klass.name" type="button" class="class-option"
                  :aria-pressed="selected === klass.name" @click="selectClass(klass.name)">
                  <span>{{ klass.name }}</span><small>{{ klass.students.length }} 人</small>
                </button>
              </div>
              <div v-if="!directoryGroups.length" class="empty-block tight">
                <b>未找到班级</b>
                <button type="button" class="link-btn" @click="directoryQuery = ''">显示全部班级</button>
              </div>
            </div>
          </template>
          <details v-if="canManage && unassigned.length" class="unassigned">
            <summary>无班级归属 · {{ unassigned.length }} 人</summary>
            <p>{{ unassigned.map(s => s.name).join('、') }}</p>
            <p>保留成绩，不计入任何班级批次。</p>
          </details>
        </section>

        <section class="roster-panel" aria-label="学生名单">
          <template v-if="!selected">
            <div class="panel-head"><h2 class="panel-title">学生名单</h2></div>
            <div class="empty-block">
              <span class="kpi-icon tone-primary"><Icon name="users" :size="24" /></span>
              <b>{{ classes().length ? '先选择一个班级' : '还没有任何班级' }}</b>
              <p>{{ classes().length ? '在班级目录中选择班级，查看和管理学生名单。' : '班级是学生的当前归属，也是课程批次的基础。创建第一个班级后即可添加学生。' }}</p>
              <button v-if="classes().length" class="btn btn-primary btn-sm" type="button" @click="selectClass(classes()[0].name)">选择 {{ classes()[0].name }}</button>
              <button v-else-if="canManage" class="btn btn-primary btn-sm" type="button" @click="openNewClass"><Icon name="plus" :size="14" />创建首个班级</button>
            </div>
          </template>

          <template v-else>
            <div class="class-head">
              <div>
                <h2>{{ selected }}</h2>
                <p>学生 {{ roster.length }} 人　·　在读 {{ enrolledCount }} 人
                  <span v-if="newCount">　·　本次新增 {{ newCount }} 人</span>
                </p>
              </div>
              <div v-if="canManage" class="class-actions">
                <button class="link-btn" type="button" aria-label="重命名班级" @click="openRename(currentClass)"><Icon name="edit" :size="15" />重命名</button>
                <button class="link-btn remove-class" type="button" aria-label="删除班级" @click="openDelete(currentClass)"><Icon name="trash" :size="15" />删除班级</button>
              </div>
            </div>
            <div class="roster-tools" role="search" aria-label="检索学生">
              <label class="input">
                <Icon name="search" :size="16" />
                <input v-model="query" type="search" aria-label="按学号或姓名搜索" placeholder="按学号或姓名搜索">
              </label>
              <select v-model="enrollmentFilter" class="select" aria-label="筛选学籍状态">
                <option value="">全部学籍</option>
                <option v-for="option in STATUS_OPTIONS" :key="option.value" :value="option.value">{{ option.label }}</option>
              </select>
              <select v-model="accountFilter" class="select" aria-label="筛选登录账号">
                <option value="">全部账号</option>
                <option v-for="state in ['已开通','已停用','未开通']" :key="state">{{ state }}</option>
              </select>
              <button v-if="canManage" class="btn btn-primary" type="button" @click="openAdd"><Icon name="userPlus" :size="16" />添加学生</button>
            </div>
            <div v-if="hasFilters" class="filter-summary" role="status">
              匹配 {{ filtered.length }} / {{ roster.length }} 人
              <button class="link-btn" type="button" @click="clearFilters">清空筛选</button>
            </div>
            <table v-if="filtered.length" class="table student-list" :aria-label="selected + '学生名单'">
              <thead><tr>
                <th scope="col">姓名 / 学号</th><th scope="col">专业 / 入学年份</th>
                <th scope="col">学籍状态</th><th scope="col">登录账号</th><th v-if="canManage" scope="col" class="right">操作</th>
              </tr></thead>
              <tbody>
                <tr v-for="student in filtered" :key="student.no" :class="{ 'row-new': student.isNew }">
                  <td>
                    <button v-if="canManage" type="button" class="person-link" @click="openEnrollment(student)">
                      <span><strong>{{ student.name }}</strong> <small v-if="student.isNew" class="pill pill-ok no-dot">新增</small></span>
                      <span class="student-number">{{ student.no }}</span>
                    </button>
                    <span v-else class="person-link"><strong>{{ student.name }}</strong><span class="student-number">{{ student.no }}</span></span>
                  </td>
                  <td>{{ student.major || '专业未填' }}<small>{{ student.enrollYear ? student.enrollYear + ' 级' : '年份未填' }}</small></td>
                  <td><span class="pill" :class="statusPill(student.status).cls">{{ statusPill(student.status).label }}</span></td>
                  <td><span :class="{ 'disabled-account': accountPill(student.no).cls === 'pill-fail' }">{{ accountPill(student.no).label }}</span></td>
                  <td v-if="canManage" class="right">
                    <span class="student-actions">
                      <button type="button" class="link-btn" @click="openEnrollment(student)"><Icon name="file" :size="15" />学籍档案</button>
                      <button type="button" class="link-btn" @click="openEditStudent(student)">编辑</button>
                    </span>
                  </td>
                </tr>
              </tbody>
            </table>
            <div v-else class="empty-block">
              <span class="kpi-icon tone-primary"><Icon :name="hasFilters ? 'search' : 'users'" :size="24" /></span>
              <b>{{ hasFilters ? '没有匹配的学生' : '该班暂无学生' }}</b>
              <p>{{ hasFilters ? '请检查学号、姓名或筛选条件。' : !canManage ? '请联系学籍管理员维护班级名单。' : '点击上方「添加学生」，为这个班级建立名单。' }}</p>
              <button v-if="query" class="btn btn-ghost btn-sm" type="button" @click="query = ''">清空搜索</button>
            </div>
            <div class="roster-foot">
              <span id="stu-count">共 {{ filtered.length }} 人</span>
              <span>转班仅更新当前归属，历史课程与成绩保留。</span>
            </div>
          </template>
        </section>
      </div>

      <section v-if="canManage" id="enrollment-log" class="card panel enrollment-log" tabindex="-1">
        <div class="panel-head">
          <h2 class="panel-title bar-sky">学籍异动记录</h2>
          <span class="spacer" />
          <label class="input sm search-box">
            <Icon name="search" :size="16" />
            <input v-model="statusFilter" type="search" aria-label="搜索学籍异动记录" placeholder="按学号 / 姓名 / 事项搜索">
          </label>
        </div>
        <table v-if="filteredStatusChanges.length" class="table history-table">
          <thead><tr><th>时间</th><th>学生</th><th>事项</th><th>变更前</th><th>变更后</th><th>原因</th><th>操作人</th></tr></thead>
          <tbody>
            <tr v-for="row in filteredStatusChanges" :key="row.id">
              <td class="num">{{ row.time }}</td>
              <td>{{ row.name }}（{{ row.no }}）</td>
              <td><span class="tag">{{ row.typeLabel }}</span></td>
              <td>{{ row.from || '—' }}</td>
              <td>{{ row.to || '—' }}</td>
              <td>{{ row.reason || '—' }}</td>
              <td>{{ row.who || '—' }}</td>
            </tr>
          </tbody>
        </table>
        <div v-else class="empty-block tight">
          <span class="kpi-icon tone-sky"><Icon name="info" :size="20" /></span>
          <b>{{ statusFilter ? '没有匹配的学籍异动' : '暂无学籍异动记录' }}</b>
          <p>{{ statusFilter ? '清空搜索条件可查看完整流水。' : '学籍状态、专业、入学年份以及转班 / 班级归属变化都会自动留痕，记录只增不改。' }}</p>
          <button v-if="statusFilter" class="btn btn-ghost btn-sm" type="button" @click="statusFilter = ''">清空搜索</button>
        </div>
        <div class="table-foot"><span class="panel-hint">共 {{ filteredStatusChanges.length }} 条 · 记录只增不改</span></div>
      </section>
    </template>

    <!-- 弹窗 -->
    <dialog v-modal @cancel.prevent aria-labelledby="classes-dialog-title" v-if="canManage && dialog.open && dialog.kind !== 'enrollment'" class="dialog-backdrop" @click.self="!submitting && closeDialog()">
      <section class="dialog-card" :inert="submitting"
        @keydown.enter="!$event.isComposing && $event.target.tagName === 'INPUT' && submitDialog()">
        <button class="dialog-close" type="button" aria-label="关闭" @click="closeDialog"><Icon name="x" :size="16" /></button>

        <template v-if="dialog.kind === 'add'">
          <h2 id="classes-dialog-title">添加学生</h2>
          <p class="dialog-sub">加入 {{ selected || '（未选班级）' }}；学号同时作为登录名，账号在保存后同步创建。</p>
          <div class="dialog-fields">
            <div class="field"><label for="d-no">学号</label>
              <div class="input" :class="{ error: dialog.error }"><input id="d-no" v-model="dialog.no" placeholder="例如 20230111" maxlength="12"></div>
            </div>
            <div class="field"><label for="d-name">姓名</label>
              <div class="input"><input id="d-name" v-model="dialog.studentName" placeholder="请输入姓名"></div>
            </div>
          </div>
          <div v-if="dialog.error" class="danger-note" role="alert">{{ dialog.error }}</div>
          <p class="panel-hint" style="margin-top:12px">同名不同学号是允许的；学号已存在时会被拒绝并指出冲突字段。</p>
        </template>

        <template v-else-if="dialog.kind === 'newClass'">
          <h2 id="classes-dialog-title">新建班级</h2>
          <p class="dialog-sub">班级是学生的当前归属；课程按「课程 × 班级」建立批次。</p>
          <div class="dialog-fields">
            <div class="field"><label for="d-cname">班级名称</label>
              <div class="input" :class="{ error: dialog.error }"><input id="d-cname" v-model="dialog.name" placeholder="例如 计算机2103"></div>
            </div>
          </div>
          <div v-if="dialog.error" class="danger-note" role="alert">{{ dialog.error }}</div>
        </template>

        <template v-else-if="dialog.kind === 'rename'">
          <h2 id="classes-dialog-title">重命名班级</h2>
          <p class="dialog-sub">只修改名称：学生名单、课程成员关系与历史成绩都不变。</p>
          <div class="dialog-fields">
            <div class="field"><label for="d-rname">班级名称</label>
              <div class="input" :class="{ error: dialog.error }"><input id="d-rname" v-model="dialog.name"></div>
            </div>
          </div>
          <div class="dialog-list">
            <b>改名后保持不变</b>
            <ul>
              <li>名单人数：{{ (findClass(dialog.target)?.students || []).length }} 人</li>
              <li>历史课程关系与成绩：{{ store.data.courses.flatMap((c) => c.batches).filter((b) => b.klass === dialog.target).length }} 个批次</li>
            </ul>
          </div>
          <div v-if="dialog.error" class="danger-note" role="alert">{{ dialog.error }}</div>
        </template>

        <template v-else-if="dialog.kind === 'delete'">
          <h2 id="classes-dialog-title">删除班级 · 需要确认</h2>
          <p class="dialog-sub">你正在删除「{{ dialog.target }}」。这个操作会影响课程批次的班级归属，但不会删除学生与成绩。</p>
          <div class="danger-note">
            <b>⚠️ 危险操作，请确认影响范围：</b><br>
            · {{ (findClass(dialog.target)?.students || []).length }} 名学生的当前归属将变为「无班级归属」<br>
            · {{ store.data.courses.flatMap((c) => c.batches).filter((b) => b.klass === dialog.target).length }} 个课程批次仍保留，历史成绩一条不删<br>
            · 学生重新加入班级后可继续使用原有成绩记录
          </div>
          <div v-if="dialog.error" class="danger-note" role="alert">{{ dialog.error }}</div>
        </template>

        <template v-else-if="dialog.kind === 'editStudent'">
          <h2 id="classes-dialog-title">编辑学生</h2>
          <p class="dialog-sub">学号即登录名，不可修改；可改姓名与所属班级。转班只改当前归属，历史成绩不变。</p>
          <div class="dialog-fields">
            <div class="field"><label for="d-eno">学号</label>
              <div class="input is-readonly">
                <input id="d-eno" :value="dialog.no" readonly tabindex="-1">
              </div>
            </div>
            <div class="field"><label for="d-ename">姓名</label>
              <div class="input" :class="{ error: dialog.error }">
                <input id="d-ename" v-model="dialog.name" placeholder="请输入姓名">
              </div>
            </div>
            <div class="field"><label for="d-eclass">所属班级</label>
              <div class="input">
                <select id="d-eclass" v-model="dialog.target" style="border:0;outline:0;background:none;flex:1">
                  <option v-for="name in classOptions" :key="name" :value="name">{{ name }}</option>
                </select>
              </div>
            </div>
          </div>
          <div class="dialog-list">
            <b>说明</b>
            <ul>
              <li>学号不可改；录错学号需按正确学号重新添加</li>
              <li>更换班级不会自动加入新班课程批次，历史成绩保留在原批次</li>
            </ul>
          </div>
          <div v-if="dialog.error" class="danger-note" role="alert">{{ dialog.error }}</div>
        </template>

        <div class="dialog-actions">
          <button class="btn btn-ghost" type="button" @click="closeDialog">取消</button>
          <button v-if="dialog.kind === 'delete'" class="btn btn-danger" type="button" @click="submitDialog">确认删除班级</button>
          <button v-else-if="canManage" class="btn btn-primary" type="button" :disabled="submitting" @click="submitDialog">{{ submitting ? '保存中…' : '确认' }}</button>
        </div>
      </section>
    </dialog>
    <dialog v-focus-loop v-if="canManage && dialog.open && dialog.kind === 'enrollment'" ref="profileDrawer"
      class="dialog-backdrop profile-drawer" aria-labelledby="profile-title"
      @cancel.prevent="!submitting && closeDialog()" @click.self="!submitting && closeDialog()">
      <form class="profile-form" @submit.prevent="submitDialog" novalidate>
        <header>
          <h2 id="profile-title">学籍档案</h2>
          <button class="icon-btn" type="button" aria-label="关闭" :disabled="submitting" @click="closeDialog"><Icon name="x" :size="16" /></button>
        </header>
        <div class="profile-content">
          <section>
            <h3>基本信息</h3>
            <div class="profile-name">
              <strong>{{ dialog.student.name }}</strong>
              <span class="pill" :class="statusPill(dialog.student.status).cls">{{ statusPill(dialog.student.status).label }}</span>
            </div>
            <p>{{ dialog.student.no }}　·　{{ selected }}　·　账号{{ accountPill(dialog.student.no).label }}</p>
          </section>
          <section>
            <h3>编辑学籍档案</h3>
            <div class="dialog-fields" :inert="submitting">
              <div class="field"><label for="d-enroll">入学年份</label>
                <div class="input"><input id="d-enroll" v-model="dialog.enrollYear" placeholder="例如 2023" maxlength="4"></div>
              </div>
              <div class="field"><label for="d-status">学籍状态</label>
                <div class="input">
                  <select id="d-status" v-model="dialog.status" style="border:0;outline:0;background:none;flex:1">
                    <option v-for="option in STATUS_OPTIONS" :key="option.value" :value="option.value">{{ option.label }}</option>
                  </select>
                </div>
              </div>
              <div class="field"><label for="d-major">专业</label>
                <div class="input"><input id="d-major" v-model="dialog.major" placeholder="例如 计算机科学与技术"></div>
              </div>
              <div class="field"><label for="d-reason">异动原因（必填）</label>
                <div class="input"><input id="d-reason" v-model="dialog.reason" required placeholder="例如 个人申请休学，已审批通过"></div>
              </div>
            </div>
            <p>每项变更单独留痕，历史成绩与课程成员关系保持不变。</p>
          </section>
          <section class="personal-log">
            <h3>学籍异动记录 · {{ personalChanges.length }}</h3>
            <p v-if="!personalChanges.length">该学生暂无学籍异动记录。</p>
            <article v-for="item in personalChanges" :key="item.id">
              <strong>{{ item.typeLabel }}</strong>
              <div>{{ item.from || '—' }} → {{ item.to || '—' }}</div>
              <p>原因　{{ item.reason || '—' }}</p>
              <p>{{ item.time }}　·　{{ item.who || '—' }}</p>
            </article>
          </section>
        </div>
        <footer>
          <div v-if="dialog.error" role="alert" class="danger-note">{{ dialog.error }}</div>
          <div class="dialog-actions">
            <button type="button" class="btn btn-ghost" :disabled="submitting" @click="closeDialog">取消</button>
            <button type="submit" class="btn btn-primary" :disabled="submitting">{{ submitting ? '保存中…' : '保存学籍' }}</button>
          </div>
        </footer>
      </form>
    </dialog>
  </AppShell>
</template>

<style scoped src="../styles/classes.css"></style>

<script setup>
import { vModal } from '../components/modal.js'
import { computed, nextTick, onMounted, onUnmounted, reactive, ref, watch } from 'vue'
import GradeHistory from '../components/GradeHistory.vue'
import Icon from '../components/Icon.vue'
import AppShell from '../components/AppShell.vue'
import { get } from '../services/http.js'
import { api } from '../services/api.js'
import { go, route, guardHistory } from '../services/router.js'
import { changes, classes, findBatch, findClass, findCourse, notify, pushChange, store } from '../services/store.js'
import { PASS_LINE, batchStats } from '../data/mock.js'
import { plainText } from '../services/text.js'
import { reconcile } from '../services/review.js'
import {post as comparePost} from '../services/http.js'
import { readBatch, previewGradesCsv, loadTeacher } from '../services/remote.js'
import {
  addMembers as addMembersApi, confirmBatch, createBatch as createBatchApi, push, removeMember as removeMemberApi, reopenBatch, saveGrades, downloadGradesCsv, uploadGradesCsv,
  teacherReviews, decideReview,
} from '../services/remote.js'

const props = defineProps({ state: { type: Object, default: null } })

const TONES = ['blue', 'lavender', 'mint', 'peach', 'sky', 'rose']
const variant = computed(() => props.state?.preset?.variant || 'default')

const courseCode = ref('CS101')
const klass = ref('计算机2101')
const loading = ref(false)
const pending = ref(false)
const error = ref('')
const draftScores = reactive(new Map())
const draftRemarks = reactive(new Map())
const csvImport = reactive({ open: false, file: null, version: null, error: "" })
const dirty = computed(() => draftScores.size > 0 || draftRemarks.size > 0)
const memberQuery = ref('')
const gradeQuery = ref('')
const gradeFilter = ref('all')
function resetGradeView() {
  gradeQuery.value = ''
  gradeFilter.value = 'all'
}
const expanded = ref(false)
const banner = ref(null)
const sessionExpired = ref(false)
const conflict = ref(null)
const merge = ref(null)
const review = ref(null)
const risksOnly = ref(false)
const displayedChanges = computed(() => (review.value?.changes || []).filter(c => !risksOnly.value || c.crossing || c.to === 0))
const showStats = ref(false)

const confirmDialog = reactive({ open: false, mode: 'confirm', items: [] })
const memberDialog = reactive({ open: false, selected: [], klass: '' })

const course = computed(() => findCourse(courseCode.value))
const batch = computed(() => findBatch(courseCode.value, klass.value))
const rows = computed(() => (batch.value?.grades || []).map((row) => ({
  ...row,
  score: draftScores.has(row.no) ? draftScores.get(row.no) : row.score,
  remark: draftRemarks.has(row.no) ? draftRemarks.get(row.no) : (row.remark || ''),
})))
const changedRows = computed(() => rows.value.filter((row) => draftScores.has(row.no) || draftRemarks.has(row.no)))
const visibleGrades = computed(() => {
  const q = gradeQuery.value.trim().toLowerCase()
  return rows.value.filter(r => {
    if (!(r.no + ' ' + r.name).toLowerCase().includes(q)) return false
    // 按点击筛选时的状态保留名单，输入首位数字时不移除正在编辑的行。
    return gradeFilter.value === 'all' || filteredNumbers.value.has(r.no)
  })
})
const filteredNumbers = ref(new Set())
function selectGrades(kind) {
  gradeFilter.value = kind
  filteredNumbers.value = new Set(rows.value.filter(r => kind === 'changed' ? (draftScores.has(r.no) || draftRemarks.has(r.no)) : kindOf(r.score) === kind).map(r => r.no))
}
const stats = computed(() => {
  const count = { total: rows.value.length, missing: 0, invalid: 0, fail: 0, pass: 0 }
  for (const row of rows.value) count[kindOf(row.score)]++
  return count
})
const ready = computed(() => stats.value.total > 0 && !stats.value.invalid && !stats.value.missing)
const original = computed(() => new Map(batch.value?.grades.map(r => [r.no, r.score])))
const filters = computed(() => [
  ['all', '全部', stats.value.total], ['missing', '未录入', stats.value.missing],
  ['fail', '不及格', stats.value.fail], ['changed', '已修改', changedRows.value.length],
  ...(stats.value.invalid || gradeFilter.value === 'invalid' ? [['invalid', '无效', stats.value.invalid]] : []),
])
const history = ref([])
const historyState = ref('')
const moreChanges = ref(false)
const records = computed(() => store.mode === 'api' ? history.value : changes())
async function readHistory() {
  if (store.mode !== 'api' || !course.value) return
  const code = courseCode.value
  const request = ++historyRequest
  historyState.value = '正在读取…'
  const res = await get('/api/changes?limit=50&course=' + encodeURIComponent(code))
  if (request !== historyRequest || code !== courseCode.value) return
  if (res.status === 200) history.value = res.data || []
  historyState.value = res.status === 200 ? '' : '读取失败，请重试'
}
let historyRequest = 0
watch(courseCode, () => {
  history.value = []
  moreChanges.value = false
}, { flush: 'sync' })
watch([courseCode, () => batch.value?.version, () => batch.value?.status], readHistory, { immediate: true })

const reviews = ref([])
const reviewState = ref('')
const reviewForm = reactive({})
async function loadReviews() {
  if (store.mode !== 'api') { reviews.value = []; return }
  reviewState.value = '正在读取…'
  try {
    const res = await teacherReviews('pending')
    if (res.status === 200) {
      reviews.value = (res.data || []).filter(r => r.courseCode === courseCode.value)
      for (const r of reviews.value) if (!reviewForm[r.id]) reviewForm[r.id] = { newScore: '', reply: '' }
      reviewState.value = ''
    } else reviewState.value = '读取失败，请重试'
  } catch { reviewState.value = '读取失败，请重试' }
}
watch(courseCode, loadReviews, { immediate: true })

async function handleReview(id, action) {
  const form = reviewForm[id] || {}
  if ((form.reply || '').trim().length < 2) { notify('请填写处理意见', 'error'); return }
  if (action === 'approve' && (form.newScore === '' || form.newScore == null)) {
    notify('请填写核准成绩', 'error'); return
  }
  const payload = { reply: form.reply }
  if (action === 'approve') {
    payload.newScore = Number(form.newScore)
    if (!Number.isInteger(payload.newScore) || payload.newScore < 0 || payload.newScore > 100) {
      notify('请输入 0–100 的整数成绩', 'error')
      return
    }
  }
  const ok = await push(() => decideReview(id, action, payload), {
    onOk: () => notify(action === 'approve' ? '已提交管理员审核，原成绩仍可查询' : '已驳回复核申请', 'ok')
  })
  if (ok) {
    await loadReviews()
  }
}
const semesterLabel = computed(() => store.teacherSemesters.find((term) => term.id === store.teacherSemester)?.label)
const actionDisabled = computed(() => !batch.value || !rows.value.length || loading.value || pending.value || !!error.value || sessionExpired.value)
const saveStatus = computed(() => {
  if (error.value) return '加载失败 · 已暂停编辑'
  if (loading.value) return '正在加载…'
  if (sessionExpired.value) return '登录已过期 · 只读'
  if (!rows.value.length) return batch.value ? '请先添加成员' : '请先选择班级批次'
  if (pending.value) return '正在提交…'
  if (conflict.value) return '版本冲突 · ' + (draftScores.size + draftRemarks.size) + ' 项未保存'
  if (dirty.value) return (draftScores.size + draftRemarks.size) + ' 项未保存'
  if (batch.value?.status === 'confirmed') return '只读 · 学生可见'
  if (batch.value?.savedAt) return '已保存 · ' + batch.value.savedAt
  return batch.value ? '尚未保存' : '请先选择班级批次'
})
const readonly = computed(() => batch.value?.status === 'confirmed' || sessionExpired.value)

const courseMembers = computed(() => course.value?.batches.reduce((sum, b) => sum + b.grades.length, 0) || 0)
const unassigned = computed(() => store.data.unassigned || [])

const filteredMembers = computed(() => {
  const q = memberQuery.value.trim().toLowerCase()
  if (!q) return rows.value
  return rows.value.filter((r) => `${r.no} ${r.name}`.toLowerCase().includes(q))
})
const shownMembers = computed(() => (expanded.value ? filteredMembers.value : filteredMembers.value.slice(0, 5)))

/* ---------------- 分数判定（唯一口径） ---------------- */

function kindOf(raw) {
  if (raw === null || raw === undefined || String(raw).trim() === '') return 'missing'
  const text = String(raw).trim()
  if (!/^-?\d+(\.\d+)?$/.test(text)) return 'invalid'
  const value = Number(text)
  if (!Number.isInteger(value) || value < 0 || value > 100) return 'invalid'
  return value < PASS_LINE ? 'fail' : 'pass'
}

const verdicts = { missing: '未录入', invalid: '无效', fail: '不及格', pass: '及格' }

function remark(row, kind) {
  if (String(row.score).trim() === '缺考') return '暂不支持缺考标记，无法保存'
  if (kind === 'missing') return '留空不计分'
  if (kind === 'invalid') return '请输入 0–100 的整数'
  if (Number(row.score) === 0) return '有效成绩 · 计入不及格'
  return ''
}

const zeroCount = computed(() => rows.value.filter((r) => kindOf(r.score) === "fail" && Number(r.score) === 0).length)

/* ---------------- 状态预设 ---------------- */

watch(() => props.state, () => apply(), { immediate: true })
watch(() => [route.query.course, route.query.klass, store.teacherSemester], () => {
  if (props.state) return
  courseCode.value = route.query.course || store.data.courses[0]?.code || ''
  const target = findCourse(courseCode.value)
  const batches = target?.batches || []
  klass.value = batches.find((b) => b.klass === route.query.klass)?.klass
    || batches.find((b) => b.klass === store.selected?.klass)?.klass
    || batches[0]?.klass || ''
  resetFlags()
})

function resetFlags() {
  resetGradeView()
  merge.value = null
  csvImport.open = false
  review.value = null
  error.value = ''
  loading.value = false
  draftScores.clear(); draftRemarks.clear()
  memberQuery.value = ''
  expanded.value = false
  banner.value = null
  sessionExpired.value = false
  conflict.value = null
  showStats.value = false
  confirmDialog.open = false
  memberDialog.open = false
}

function apply() {
  resetFlags()
  const p = props.state?.preset || {}
  const v = p.variant || 'default'

  courseCode.value = p.course || route.query.course || store.data.courses[0]?.code || ''
  const target = findCourse(courseCode.value)
  klass.value = p.klass || target?.batches.find((b) => b.klass === route.query.klass)?.klass
    || target?.batches[0]?.klass || ''

  if (v === 'expired') {
    sessionExpired.value = true
    banner.value = { tone: 'danger', text: '登录状态已在页面运行中失效：成绩区变为只读，保存与最终确认都被拒绝。目标路径已保留，重新登录后会回到本页。' }
    return
  }
  if (v === 'unassigned') {
    if (!unassigned.value.some((s) => s.no === '20230110')) {
      unassigned.value.push({ no: '20230110', name: '郑楠', klass: null, formerKlass: '计算机2101' })
    }
    banner.value = { tone: 'warn', text: '课程成员里有 <b>1 名无班级归属成员（郑楠）</b>：不进入任何班级批次名单，也不参与该批次的人数、未录入与不及格统计。' }
    return
  }
  if (v === 'loading') { loading.value = true; return }
  if (v === 'error') {
    loading.value = true
    api.load('成绩区', 'error').catch((e) => { error.value = e.message }).finally(() => { loading.value = false })
    return
  }
  if (v === 'nomembers') {
    if (!store.data.courses.some((c) => c.code === 'CS105')) {
      store.data.courses.push({
        code: 'CS105',
        name: '人工智能导论',
        tone: 'sky',
        teacher: '王建国',
        batches: [{ klass: '数据科学2202', status: 'empty', version: 0, savedAt: null, grades: [] }],
      })
    }
    courseCode.value = 'CS105'
    klass.value = '数据科学2202'
    banner.value = { tone: 'info', text: '该课程没有任何成员：成员区与成绩区都是空态，不伪造学生行，也不把空集合算成“未录入”。' }
    return
  }
  if (v === 'searchnone') { memberQuery.value = '赵老师'; return }
  if (v === 'noroster') {
    klass.value = target.batches.find((b) => !b.grades.length)?.klass || klass.value
    banner.value = { tone: 'warn', text: '当前批次没有可录学生：表格为空态，不伪造学生行，也不会把“暂无学生”算成未录入或 0 分。' }
    return
  }
  if (v === 'invalid') {
    const list = batch.value?.grades || []
    if (list[0]) list[0].score = '101'
    if (list[1]) list[1].score = '-5'
    if (list[2]) list[2].score = '88.5'
    banner.value = { tone: 'danger', text: '当前批次存在非法值（101、-5、88.5 等）：行内高亮并逐条点名，保存与最终确认都会被阻止。' }
    return
  }
  if (v === 'allentered') {
    const list = batch.value?.grades || []
    list.forEach((row, i) => { if (kindOf(row.score) === 'missing') row.score = 72 + (i % 5) * 3 })
    banner.value = { tone: 'ok', text: '全部学生都已录入合法成绩：未录入为 0，合法 0 分仍保留为分数，可以进入最终确认。' }
    return
  }
  if (v === 'confirmdenied') {
    const list = batch.value?.grades || []
    const emptyRow = list.find((r) => kindOf(r.score) === 'missing')
    if (emptyRow) emptyRow.score = null
    nextTick(() => openConfirm())
    return
  }
  if (v === 'otherbatch') {
    const other = target.batches.find((b) => b.klass !== klass.value)
    if (other) klass.value = other.klass
    banner.value = { tone: 'info', text: '每个「课程 × 班级」批次独立保存与确认：修改一个批次不会改写其他批次的成绩、状态或统计。' }
    return
  }
  if (v === 'readonly') {
    const confirmed = target.batches.find((b) => b.status === 'confirmed')
    if (confirmed) {
      klass.value = confirmed.klass
    } else {
      courseCode.value = 'CS102'
      klass.value = '计算机2102'
    }
    banner.value = { tone: 'ok', text: '该批次已最终确认并公布：成绩只读，学生端可以看到了；如需修改必须走退回草稿的变更流程并留下记录。' }
    return
  }
  if (v === 'conflict') {
    conflict.value = { serverVersion: (batch.value?.version || 7) + 1, localVersion: batch.value?.version || 7 }
    banner.value = { tone: 'warn', text: '保存时检测到版本冲突：服务器上的批次版本比你打开时更新。系统拒绝覆盖，你的本地输入仍保留在页面上。' }
    return
  }
  if (v === 'stats') { showStats.value = true; return }
  if (v === 'changes') { return }
  if (v === 'addmember') {
    const confirmed = target.batches.find((b) => b.status === 'confirmed')
    if (confirmed) klass.value = confirmed.klass
    const current = batch.value
    if (current?.status === 'confirmed' && !current.grades.some((r) => r.no === '20230110')) {
      const before = current.status
      current.grades.push({ no: '20230110', name: '郑楠', score: null, addedAt: '2026-09-28 15:52' })
      current.status = 'draft'
      pushChange({
        target: `${courseCode.value} × ${klass.value}`,
        change: `批次状态 ${before} → 草稿`,
        from: '已确认',
        to: '草稿',
        reason: '已确认批次加入成员郑楠，自动退回草稿；该学生成绩暂不可见',
        tone: 'amber',
        kind: 'batch',
      })
      banner.value = { tone: 'warn', text: '已确认批次加入成员 <b>郑楠（20230110）</b> 后自动退回草稿：批次需要重新确认，该学生的成绩在确认前学生端不可见，变更只增不改。' }
    }
    return
  }
  if (v === 'removedenied') {
    const confirmed = target.batches.find((b) => b.status === 'confirmed')
    if (confirmed) {
      klass.value = confirmed.klass
    } else {
      courseCode.value = 'CS104'
      klass.value = '软件工程2201'
    }
    banner.value = { tone: 'danger', text: '已确认批次受保护：成员不能被移出。请先走退回草稿的变更流程，或联系管理员；本次操作已拒绝，数据没有任何变化。' }
  }
}

/* ---------------- 交互 ---------------- */

function switchBatch(name) {
  if (pending.value || merge.value || csvImport.open) return
  if (name === klass.value || !mayLeaveGrades()) return
  if (!props.state) {
    go('workspace', { course: courseCode.value, klass: name }, { replace: true, keepScroll: true })
    return
  }
  resetGradeView()
  klass.value = name
  memberQuery.value = ''
  expanded.value = false
  draftScores.clear(); draftRemarks.clear()
  banner.value = null
  conflict.value = null
}

function onScore(row, event) {
  if (readonly.value || pending.value) return
  const saved = batch.value.grades.find((item) => item.no === row.no)?.score
  const input = event.target.value.trim()
  banner.value = null
  if (input === String(saved ?? "")) draftScores.delete(row.no)
  else draftScores.set(row.no, input)
}

function onRemark(row, event) {
  if (readonly.value || pending.value) return
  const saved = batch.value.grades.find((item) => item.no === row.no)?.remark || ''
  const input = event.target.value.slice(0, 200)
  if (input.trim() === String(saved ?? '').trim()) draftRemarks.delete(row.no)
  else draftRemarks.set(row.no, input)
}

function applyServerBatch(view) {
  if (!view || !batch.value) return
  if (typeof view.version === 'number') batch.value.version = view.version
  if (view.status) batch.value.status = view.status
  if (view.savedAt !== undefined) batch.value.savedAt = view.savedAt
  if (view.confirmedAt !== undefined) batch.value.confirmedAt = view.confirmedAt
}

function applyServerGrades(grades) {
  if (!Array.isArray(grades) || !batch.value) return
  const byNo = new Map(grades.map((g) => [g.no, g]))
  batch.value.grades.forEach((g) => {
    const server = byNo.get(g.no)
    if (server && server.remark !== undefined) g.remark = server.remark
  })
}

function showSaveFailure(response, version) {
  if (response.code === 'VERSION_CONFLICT') {
    conflict.value = { serverVersion: response.data?.serverVersion ?? '未知', localVersion: version }
  }
  notify(response.message || '保存未通过，已保留本地输入', 'error')
}

function mayLeaveGrades() {
  if (pending.value) {
    notify('正在提交，请等本次操作完成', 'info')
    return false
  }
  if (!dirty.value) return true
  if (!window.confirm('当前有未保存的成绩。要放弃本次修改吗？')) return false
  draftScores.clear(); draftRemarks.clear()
  return true
}

function protectPageExit(event) {
  if (!dirty.value && !pending.value) return
  event.preventDefault()
  event.returnValue = ''
}

function startReopen() {
  confirmDialog.mode = 'reopen'
  confirmDialog.open = true
}

async function doReopen() {
  if (pending.value || batch.value?.status !== 'confirmed') return
  confirmDialog.open = false
  pending.value = true
  try {
    if (store.mode === 'api') {
      const result = await reopenBatch(courseCode.value, klass.value, batch.value.version)
      if (result.status !== 200) {
        showSaveFailure(result, batch.value.version)
        return
      }
      applyServerBatch(result.data?.batch)
      applyServerGrades(result.data?.grades)
    } else {
      batch.value.status = 'draft'
      batch.value.confirmedAt = null
      batch.value.version += 1
    }
    conflict.value = null
    banner.value = { tone: 'ok', text: '已退回草稿，学生端暂时看不到该批次成绩。' }
  } finally {
    pending.value = false
  }
}


async function exportCsv() {
  if (pending.value || !batch.value) return
  pending.value = true
  try {
    const result = await downloadGradesCsv(courseCode.value, klass.value)
    if (!(result.data instanceof Blob)) {
      notify(result.message || '导出成绩失败', 'error')
      return
    }
    const url = URL.createObjectURL(result.data)
    const link = document.createElement('a')
    link.href = url
    link.download = [courseCode.value, batch.value.semesterId, klass.value, '成绩'].join('_')
      .replace(/[\\/:*?"<>|]/g, '_') + '.csv'
    document.body.append(link)
    link.click()
    link.remove()
    notify('已请求下载服务器上的成绩 CSV', 'ok')
    window.setTimeout(() => URL.revokeObjectURL(url), 1000)
  } finally {
    pending.value = false
  }
}

const historyOpen = ref(false)

function restored(data) {
  historyOpen.value = false
  applyServerBatch(data.batch)
  batch.value.grades = data.grades
  resetGradeView()
  notify('已恢复 ' + data.changed + ' 人的记录，保存为草稿 v' + data.batch.version, 'ok')
}

function downloadErrors() {
  const rows = [['记录序号','学号','姓名','原始输入','修正提示']]
  for (const item of review.value.offenders) {
    rows.push([item.record, item.no, item.name, item.value, item.reason])
  }
  function cell(value) {
    const text = String(value ?? '')
    const safe = /^\s*[=+@-]/.test(text) ? "'" + text : text
    return '"' + safe.replaceAll('"', '""') + '"'
  }
  const csv = rows.map(row => row.map(cell).join(',')).join('\r\n')
  const url = URL.createObjectURL(new Blob(['\uFEFF',csv], {type:'text/csv;charset=utf-8'}))
  const link = document.createElement('a')
  link.href = url
  link.download = courseCode.value + '_导入错误_v' + csvImport.version + '.csv'
  link.click()
  setTimeout(() => URL.revokeObjectURL(url), 1000)
}

function chooseCsv() {
  review.value = null
  risksOnly.value = false
  if (actionDisabled.value || dirty.value || readonly.value || conflict.value) return
  Object.assign(csvImport, { open: true, file: null, version: batch.value.version, error: '' })
}

async function importCsv() {
  if (!csvImport.file || actionDisabled.value || dirty.value || readonly.value || conflict.value) return
  if (review.value && (review.value.offenders.length || !review.value.changes.length)) return
  if (csvImport.file.size > 1024 * 1024) {
    csvImport.error = '请选择不超过 1 MB 的 CSV 文件。'
    return
  }
  pending.value = true
  csvImport.error = ''
  try {
    const target = batch.value
    const send = review.value ? uploadGradesCsv : previewGradesCsv
    const result = await send(courseCode.value, klass.value, csvImport.version, csvImport.file)
    if (target !== batch.value || !csvImport.open) return
    if (result.status !== 200) {
      const rows = result.data?.offenders || []
      csvImport.error = [result.message, ...rows.slice(0, 5).map(row => row.no + ' ' + (row.reason || '分数无效'))]
        .filter(Boolean).join('；') || '导入失败，请检查文件后重试。'
      if (result.code === 'VERSION_CONFLICT') {
        showSaveFailure(result, csvImport.version)
        csvImport.open = false
      }
      return
    }
    if (send === previewGradesCsv) {
      review.value = result.data
      return
    }
    applyServerBatch(result.data.batch)
    batch.value.grades = result.data.grades
    resetGradeView()
    csvImport.open = false
    notify('已更新 ' + result.data.changed + ' 条，跳过空分 ' + result.data.skipped + ' 条。成绩仍为草稿。', 'ok')
  } finally {
    pending.value = false
  }
}

async function saveDraft() {
  if (actionDisabled.value || !dirty.value) return
  if (readonly.value) {
    notify(sessionExpired.value ? '登录状态已失效，无法保存' : '该批次已确认，成绩只读', 'error')
    return
  }
  if (conflict.value) {
    notify(`保存被拒：服务器版本 v${conflict.value.serverVersion} 高于本地 v${conflict.value.localVersion}，请刷新后再改`, 'error')
    return
  }
  const bad = rows.value.filter((r) => kindOf(r.score) === 'invalid')
  if (bad.length) {
    focusStudent(bad[0].no)
    notify(`有 ${bad.length} 处非法值，请修正后再保存`, 'error')
    return
  }
  const sendingVersion = batch.value.version
  pending.value = true
  try {
    if (store.mode === 'api') {
      const res = await saveGrades(courseCode.value, klass.value, sendingVersion, changedRows.value)
      if (res.status !== 200) {
        showSaveFailure(res, sendingVersion)
        return
      }
      applyServerBatch(res.data?.batch)
      if (res.data?.grades) batch.value.grades = res.data.grades
    } else {
      batch.value.grades = rows.value
      batch.value.version += 1
      const now = new Date()
      const pad = (n) => String(n).padStart(2, '0')
      batch.value.savedAt = `${pad(now.getMonth() + 1)}-${pad(now.getDate())} ${pad(now.getHours())}:${pad(now.getMinutes())}`
    }
    draftScores.clear(); draftRemarks.clear()
    resetGradeView()
    notify(`${klass.value} · 草稿已保存 v${batch.value.version} · 学生不可见`, 'ok')
  } finally {
    pending.value = false
  }
}

function openConfirm() {
  if (!batch.value || !rows.value.length || pending.value || conflict.value) return
  if (readonly.value) {
    notify(sessionExpired.value ? '登录状态已失效，无法确认' : '该批次已确认', 'error')
    return
  }
  const bad = rows.value
    .map((r) => ({ name: r.name, no: r.no, kind: kindOf(r.score) }))
    .filter((x) => x.kind === 'missing' || x.kind === 'invalid')
  confirmDialog.items = bad
  confirmDialog.mode = bad.length ? 'reject' : 'confirm'
  confirmDialog.open = true
}

function focusFirstBlocking() {
  const first = confirmDialog.items[0]
  confirmDialog.open = false
  if (first) focusStudent(first.no)
}

function scrollBehavior() {
  return window.matchMedia('(prefers-reduced-motion: reduce)').matches ? 'instant' : 'smooth'
}

function focusStudent(no) {
  resetGradeView()
  nextTick(() => {
    const input = document.querySelector(`tr[data-no="${CSS.escape(String(no))}"] .score-input`)
    if (input) {
      input.scrollIntoView({ block: 'center', behavior: scrollBehavior() })
      input.focus()
    }
  })
}

async function doConfirm() {
  if (pending.value) return
  confirmDialog.open = false
  pending.value = true
  try {
    // 真实后端按「库里的成绩」校验是否可确认，界面上的未保存修改必须先进库。
    // 原型（MOCK）本来就是内存态，跳过这一步。
    if (store.mode === 'api' && dirty.value) {
      const res = await saveGrades(courseCode.value, klass.value, batch.value.version, changedRows.value)
      if (res.status !== 200) {
        showSaveFailure(res, batch.value.version)
        return
      }
      applyServerBatch(res.data?.batch)
      if (res.data?.grades) batch.value.grades = res.data.grades
      draftScores.clear(); draftRemarks.clear()
    }

    const sendingVersion = batch.value.version
    if (store.mode === 'api') {
      const result = await confirmBatch(courseCode.value, klass.value, sendingVersion)
      if (result.status !== 200) {
        showSaveFailure(result, sendingVersion)
        return
      }
      applyServerBatch(result.data?.batch)
    } else {
      batch.value.grades = rows.value
      batch.value.status = 'confirmed'
      const now = new Date()
      const pad = (n) => String(n).padStart(2, '0')
      batch.value.confirmedAt = `${now.getFullYear()}-${pad(now.getMonth() + 1)}-${pad(now.getDate())} ${pad(now.getHours())}:${pad(now.getMinutes())}`
    }
    draftScores.clear(); draftRemarks.clear()
    resetGradeView()
    pushChange({
      target: `${courseCode.value} × ${klass.value}`,
      change: '批次状态 草稿 → 已确认',
      from: '草稿',
      to: '已确认',
      reason: '全班成绩均合法，最终确认并公布',
      tone: 'mint',
      kind: 'batch',
    })
    banner.value = { tone: 'ok', text: '已最终确认并公布：当前批次切换为只读，学生端「我的成绩」可以看到该课程的成绩。' }
    notify('已最终确认：该批次转为只读，学生端可见', 'ok')
  } finally {
    pending.value = false
  }
}

async function conflictReload() {
  if (pending.value) return
  if (store.mode !== 'api') { conflict.value = null; return }
  const target = batch.value
  pending.value = true
  try {
    const result = await comparePost('/api/desk/compare?code=' + encodeURIComponent(courseCode.value) + '&batch=' + target.id, target.grades)
    if (result.data?.changed?.length) notify('服务器已变更 ' + result.data.changed.length + ' 条原有记录，请核对', 'info')
    if (target !== batch.value) return
    if (result.status !== 200) return notify(result.message || '刷新失败，已保留输入', 'error')
    const { batch: view, grades } = result.data
    merge.value = { target, view, grades, ...reconcile(target.grades, draftScores, grades, view.status === 'confirmed', draftRemarks) }
    if (!merge.value.decisions.length) applyMerge()
  } finally {
    pending.value = false
  }
}

function applyMerge() {
  const plan = merge.value
  if (!plan || plan.target !== batch.value || plan.decisions.some(d => !d.choice)) return
  applyServerBatch(plan.view)
  batch.value.grades = plan.grades
  resetGradeView()
  draftScores.clear(); draftRemarks.clear()
  plan.retained.forEach((value, no) => draftScores.set(no, value))
  plan.retainedRemarks.forEach((value, no) => draftRemarks.set(no, value))
  for (const d of plan.decisions) {
    if (!d.reason && d.choice === 'local') (d.field === 'remark' ? draftRemarks : draftScores).set(d.no, d.local ?? '')
  }
  merge.value = null
  conflict.value = null
  banner.value = { tone: 'info', text: dirty.value ? '已保留 ' + (draftScores.size + draftRemarks.size) + ' 项本地修改，请核对后保存。' : '成绩已同步至服务器最新版本。' }
}

function openMembers(mode) {
  if (pending.value) return
  if (dirty.value || conflict.value) return notify('请先处理待保存成绩，再调整成员', 'info')
  if (readonly.value) {
    notify('批次只读（已确认或会话失效），不能调整成员', 'error')
    return
  }
  if (!classes().length) {
    notify('还没有任何班级，请先在「班级与学生」中创建班级并添加学生', 'error')
    return
  }
  const defaultKlass = klass.value
    || course.value?.batches[0]?.klass
    || classes()[0]?.name
    || ''
  memberDialog.open = true
  memberDialog.klass = defaultKlass
  memberDialog.mode = mode
  selectInitialMembers()
}

function selectInitialMembers() {
  memberDialog.selected = memberDialog.mode === 'class' ? candidates.value.map(s => s.no) : []
}

/** 当前课程下是否已有该班级批次（不做「退回第一个批次」的兜底） */
function batchOf(batchKlass) {
  return (course.value?.batches || []).find((b) => b.klass === batchKlass) || null
}

const candidates = computed(() => {
  const roster = findClass(memberDialog.klass)?.students || []
  const existing = batchOf(memberDialog.klass)
  const inBatch = new Set((existing?.grades || []).map((r) => r.no))
  return roster.filter((s) => !inBatch.has(s.no))
})

const openingNewBatch = computed(() => !!memberDialog.klass && !batchOf(memberDialog.klass))

const allCandidatesSelected = computed(() =>
  candidates.value.length > 0 && candidates.value.every((s) => memberDialog.selected.includes(s.no)),
)

function toggleCandidate(no) {
  const index = memberDialog.selected.indexOf(no)
  if (index >= 0) memberDialog.selected.splice(index, 1)
  else memberDialog.selected.push(no)
}

function toggleAllCandidates() {
  memberDialog.selected = allCandidatesSelected.value ? [] : candidates.value.map((s) => s.no)
}

/** 本地开设批次（与后端 createBatch 一致：按班全员加入） */
function openBatchLocally(batchKlass) {
  const roster = findClass(batchKlass)?.students || []
  const target = {
    klass: batchKlass,
    status: roster.length ? 'draft' : 'empty',
    version: 0,
    savedAt: null,
    confirmedAt: null,
    grades: roster.map((s) => ({ no: s.no, name: s.name, score: null })),
  }
  course.value.batches.push(target)
  klass.value = batchKlass
  store.selected.klass = batchKlass
  return target
}

async function addMembers() {
  if (pending.value) return
  const batchKlass = memberDialog.klass
  if (!batchKlass) {
    notify('请选择班级', 'error')
    return
  }

  let target = batchOf(batchKlass)

  // 新建课程后还没有批次：先开设「课程 × 班级」批次（全班加入），再结束
  if (!target) {
    if (memberDialog.mode === 'single') return notify('请先按班开设批次', 'info')
    const roster = findClass(batchKlass)?.students || []
    pending.value = true
    try {
      if (store.mode === 'api') {
        const res = await createBatchApi(courseCode.value, batchKlass)
        if (res.status !== 201) {
          notify(res.message || '开设批次失败', 'error')
          return
        }
        const server = res.data.batch
        target = { ...server, grades: roster.map(({ no, name }) => ({ no, name, score: null })) }
        course.value.batches.push(target)
        const all = store.teacherCourses.find((row) => row.code === courseCode.value)
        if (all && all.batches !== course.value.batches) all.batches.push(target)
        klass.value = target.klass
        store.selected.klass = target.klass
      } else target = openBatchLocally(batchKlass)
      if (store.mode !== 'api') pushChange({
        target: `${courseCode.value} × ${batchKlass}`,
        change: '开设批次',
        from: '—',
        to: `${roster.length} 人`,
        reason: '按班级当前名单生成',
        tone: 'sky',
        kind: 'batch',
      })
      banner.value = {
        tone: 'ok',
        text: `已开设批次 <b>${courseCode.value} × ${batchKlass}</b>，并加入该班 ${roster.length} 名学生（成绩默认未录入）。`,
      }
      notify(`已开设批次并加入 ${roster.length} 名成员`, 'ok')
      memberDialog.open = false
    } finally {
      pending.value = false
    }
    return
  }

  const roster = findClass(batchKlass)?.students || []
  const list = candidates.value.filter((s) => memberDialog.selected.includes(s.no))
  if (!list.length) {
    notify('请先勾选要加入的学生', 'info')
    return
  }

  const before = target.status
  if (before === 'confirmed' && !window.confirm('加入成员会撤销当前批次公布。是否继续？')) return
  if (store.mode === 'api') {
    await updateMembers(() => addMembersApi(courseCode.value, batchKlass, list.map(s => s.no)), batchKlass, '已加入成员')
    return
  }
  list.forEach((s) => target.grades.push({ no: s.no, name: s.name, score: null }))
  if (before === 'confirmed' || before === 'empty') {
    target.status = 'draft'
  }
  if (before === 'confirmed') {
    pushChange({
      target: `${courseCode.value} × ${batchKlass}`,
      change: '批次状态 已确认 → 草稿',
      from: '已确认',
      to: '草稿',
      reason: `加入成员 ${list.map((s) => s.name).join('、')}，已确认批次自动退回草稿`,
      tone: 'amber',
      kind: 'batch',
    })
  } else {
    pushChange({
      target: `${courseCode.value} × ${batchKlass}`,
      change: `加入成员 ${list.map((s) => s.name).join('、')}`,
      from: '—',
      to: `${target.grades.length} 人`,
      reason: '按班加入课程成员',
      tone: 'sky',
      kind: 'batch',
    })
  }

  pending.value = true
  try {
    const ok = await push(() => addMembersApi(courseCode.value, batchKlass, list.map((s) => s.no)))
    if (!ok) return
    klass.value = batchKlass
    banner.value = before === 'confirmed'
      ? { tone: 'warn', text: `已加入 ${list.length} 名成员。因为批次原为已确认，现已<b>退回草稿</b>，需要重新确认；新成员成绩在确认前学生端不可见。` }
      : { tone: 'ok', text: `已加入 ${list.length} 名成员，未录入人数随之增加（新成员默认留空，留空即未录入）。` }
    notify(`已加入 ${list.length} 名成员`, 'ok')
    memberDialog.open = false
  } finally {
    pending.value = false
  }
}

async function updateMembers(task, name, message) {
  pending.value = true
  try {
    const result = await task()
    if (result.status < 200 || result.status >= 300) return notify(result.message || '调整失败', 'error')
    memberDialog.open = false
    const fresh = await loadTeacher()
    if (fresh.status !== 200) {
      error.value = '成员已更新，名单同步失败，请重新加载页面'
      return
    }
    klass.value = name
    resetGradeView()
    memberQuery.value = ''
    notify(message, 'ok')
  } finally { pending.value = false }
}

async function removeMember(row) {
  if (pending.value) return
  if (dirty.value || conflict.value) return notify('请先处理待保存成绩，再调整成员', 'info')
  if (readonly.value) {
    banner.value = { tone: 'danger', text: `已确认批次不能移出成员：${row.name}（${row.no}）仍在本批次中，数据没有任何变化。` }
    notify('已确认批次不能移出成员', 'error')
    return
  }
  const target = batch.value
  const index = target.grades.findIndex((r) => r.no === row.no)
  if (index < 0) return
  if (!window.confirm('确定从 ' + klass.value + ' 移出 ' + row.name + '（' + row.no + '）？该生在本批次的成绩也会移除。')) return
  if (store.mode === 'api') {
    await updateMembers(() => removeMemberApi(courseCode.value, klass.value, row.no), klass.value, '已移出 ' + row.name)
    return
  }
  target.grades.splice(index, 1)
  pushChange({
    target: `${row.no} ${row.name}`,
    change: '移出课程成员',
    from: '在批次中',
    to: '已移出',
    reason: '教师手动移出（草稿批次）',
    tone: 'rose',
    kind: 'batch',
  })
  pending.value = true
  try {
    const ok = await push(() => removeMemberApi(courseCode.value, klass.value, row.no))
    if (!ok) return
    draftScores.delete(row.no)
    notify(`已移出 ${row.name}（${row.no}）`, 'ok')
  } finally {
    pending.value = false
  }
}

async function retry() {
  if (store.mode === 'api') {
    loading.value = true
    try {
      const result = await loadTeacher()
      if (result.status !== 200) { error.value = result.message || '加载失败'; return }
      error.value = ''
      notify('已更新批次名单和成绩', 'ok')
    } finally { loading.value = false }
    return
  }
  error.value = ''
  loading.value = true
  api.load('成绩区', 'ok').finally(() => { loading.value = false })
  notify('已重新拉取成绩区', 'ok')
}

function scrollTo(id) {
  if (id === 'changes') { moreChanges.value = true; void readHistory() }
  if (id === 'stats') showStats.value = true
  nextTick(() => document.getElementById(id)?.scrollIntoView({ behavior: scrollBehavior(), block: 'start' }))
}

const releaseGuard = guardHistory(mayLeaveGrades)
watch(() => route.key, () => {
  if (route.page === 'workspace' && route.query.focus) scrollTo(route.query.focus)
}, { flush: 'post' })
onMounted(() => {
  if (route.query.focus) scrollTo(route.query.focus)
  window.addEventListener('keydown', onEsc)
  window.addEventListener('beforeunload', protectPageExit)
})
onUnmounted(() => {
  releaseGuard()
  window.removeEventListener('keydown', onEsc)
  window.removeEventListener('beforeunload', protectPageExit)
})

function scoreKey(row, event) {
  if (event.isComposing || readonly.value || pending.value) return
  if (event.key === 'Escape') {
    draftScores.delete(row.no)
    event.target.value = original.value.get(row.no) ?? ''
    event.target.select()
    return
  }
  if (!['Enter', 'ArrowUp', 'ArrowDown'].includes(event.key)) return
  event.preventDefault()
  const backwards = event.key === 'ArrowUp' || (event.key === 'Enter' && event.shiftKey)
  const tr = event.target.closest('tr')
  const next = (backwards ? tr?.previousElementSibling : tr?.nextElementSibling)?.querySelector('.score-input')
  next?.focus()
  next?.select()
}

function onEsc(event) {
  if (event.isComposing) return
  if (event.key === '/' && !event.ctrlKey && !event.metaKey && !event.altKey &&
      !event.target.closest('input,textarea,select,[contenteditable]') && !document.querySelector('.dialog-backdrop,dialog[open]')) {
    event.preventDefault()
    document.getElementById('grade-search')?.focus()
    return
  }
  if ((event.ctrlKey || event.metaKey) && event.key.toLowerCase() === 's' && !readonly.value) {
    event.preventDefault()
    if (dirty.value && !document.querySelector('.dialog-backdrop,dialog[open]')) void saveDraft()
    return
  }
  if (event.key !== 'Escape') return
  if (pending.value) return
  merge.value = null
  csvImport.open = false
  confirmDialog.open = false
  memberDialog.open = false
}

const BATCH_PILL = { confirmed: { cls: 'pill-ok', label: '已确认' }, draft: { cls: 'pill-draft', label: '草稿' }, empty: { cls: 'pill-muted', label: '暂无学生' } }
</script>

<template>
  <AppShell role="teacher" nav="workspace" :course="courseCode" :before-navigate="mayLeaveGrades">
    <section v-if="!course" class="card panel empty-block">
      <h1 class="panel-title">暂无课程工作台</h1>
      <p>可在我的课程中创建或选择课程。</p>
      <button class="btn btn-primary" type="button" @click="go('courses')">查看我的课程</button>
    </section>
    <template v-else>
    <div class="page-head workspace-heading ledger-head">
      <div>
        <h1 class="page-title">{{ course.name }} <small>{{ course.code }}</small></h1>
        <p class="page-sub"><template v-if="semesterLabel">{{ semesterLabel }} · </template>任课教师 {{ course.teacher }} · {{ course.batches.length }} 个班级</p>
      </div>
      <div class="head-actions">
        <button class="btn btn-ghost" type="button" @click="scrollTo('members')"><Icon name="users" :size="16" />成员 {{ courseMembers }}</button>
        <button class="btn btn-ghost" type="button" @click="scrollTo('stats')"><Icon name="chart" :size="16" />课程统计</button>
        <button class="btn btn-ghost" type="button" @click="scrollTo('changes')"><Icon name="history" :size="16" />变更记录</button>
      </div>
    </div>

    <div class="seg ws-tabs workspace-batches ledger-tabs" role="group" aria-label="班级批次">
      <button
        v-for="b in course.batches"
        :key="b.klass"
        type="button"
        :class="{ active: klass === b.klass }"
        :aria-pressed="klass === b.klass"
        :disabled="pending"
        @click="switchBatch(b.klass)"
      >
        <span class="seg-dot" :style="{ background: klass === b.klass ? '#fff' : (b.status === 'confirmed' ? 'var(--mint)' : b.status === 'empty' ? 'var(--faint)' : 'var(--amber)') }" />{{ b.klass }}
      </button>
      <button
        v-if="!course.batches.length"
        class="btn btn-soft btn-sm"
        type="button"
        @click="openMembers('class')"
      >
        <Icon name="plus" :size="14" />开设班级批次
      </button>
    </div>

    <!-- 会话失效 -->
    <div v-if="sessionExpired" class="conflict-card">
      <Icon name="lock" :size="18" />
      <div>
        <b>登录状态已失效（S02）：</b>成绩区与成员操作都已锁为只读。登录后会自动回到「{{ course.code }} × {{ klass }}」这个目标路径。
      </div>
      <span class="push" />
      <button class="btn btn-primary btn-sm" type="button" @click="go('login', { state: 'S02-登录已过期-被拦截进入', from: 'workspace' })">重新登录</button>
    </div>

    <!-- 版本冲突 -->
    <div v-if="conflict" role="alert" class="conflict-card">
      <Icon name="alert" :size="18" />
      <div>
        <b>版本冲突：</b>服务器批次版本 v{{ conflict.serverVersion }}，你打开的是 v{{ conflict.localVersion }}。保存被拒绝，避免覆盖他人的修改；本地输入仍保留在表格里。
      </div>
      <span class="push" />
      <button class="btn btn-ghost btn-sm" type="button" :disabled="pending" @click="conflictReload">{{ dirty ? '对比并合并' : '刷新为最新版本' }}</button>
    </div>

    <!-- 状态横幅 -->
    <div v-if="banner" class="notice block" :class="banner.tone" style="margin-bottom: 20px">
      <Icon :name="banner.tone === 'danger' || banner.tone === 'warn' ? 'alert' : banner.tone === 'ok' ? 'checkCircle' : 'info'" :size="16" />
      <span class="notice-body">{{ plainText(banner.text) }}</span>
    </div>

    <section id="grades" class="card ledger">
      <div class="ledger-bar">
        <div class="ledger-heading">
          <h2>成绩录入</h2>
          <span v-if="batch" class="pill" :class="BATCH_PILL[batch.status].cls">{{ BATCH_PILL[batch.status].label }}</span>
          <span v-if="batch?.status === 'confirmed'" class="published"><Icon name="lock" :size="14"/>已公布</span>
          <span v-else-if="ready && !readonly && !conflict && !error && !loading" class="ready">待确认</span>
          <small v-if="batch">v{{ batch.version }}</small>
          <p :class="{ unsaved: dirty || conflict }" role="status">{{ saveStatus }}<template v-if="dirty && !conflict"> · {{ stats.invalid ? stats.invalid + ' 处无效，请修正' : '保存包含全班修改' }}</template></p>
        </div>
        <div v-if="batch" class="ledger-actions">
          <template v-if="store.mode === 'api'">
            <button v-if="batch.status !== 'confirmed'" class="btn btn-ghost" type="button"
              :disabled="actionDisabled || dirty || !!conflict" @click="chooseCsv">导入 CSV</button>
            <button class="btn btn-ghost" type="button" :disabled="actionDisabled || dirty || !!conflict" @click="historyOpen = true">版本历史</button>
            <button class="btn btn-ghost" type="button" :disabled="pending || sessionExpired" @click="exportCsv">{{ dirty ? '导出已保存' : '导出 CSV' }}</button>
          </template>
          <button v-if="conflict" class="btn btn-primary" :disabled="pending" @click="conflictReload">{{ dirty ? '处理冲突' : '同步版本' }}</button>
          <button v-else-if="batch.status === 'confirmed'" class="btn btn-ghost retract" type="button"
            :disabled="actionDisabled" @click="startReopen"><Icon name="refresh" :size="15" />退回草稿</button>
          <template v-else>
            <button class="btn" :class="dirty ? 'btn-primary' : 'btn-ghost'" type="button" :disabled="actionDisabled || !dirty" @click="saveDraft">
              <Icon name="save" :size="15" />保存草稿
            </button>
            <button class="btn" :class="ready && !dirty ? 'btn-primary' : 'btn-ghost'" type="button" :disabled="actionDisabled" @click="openConfirm">
              <Icon name="checkCircle" :size="15" />确认并公布
            </button>
          </template>
        </div>
      </div>
      <!-- 加载中 -->
      <div v-if="loading && !error" class="sk-stack">
        <div class="sk-stack">
          <span v-for="i in 8" :key="i" class="sk sk-cell" />
        </div>
        <p class="loading-note"><span class="spinner" />正在加载成绩…（不会先把空值显示成 0 分）</p>
      </div>

      <!-- 失败 -->
      <div v-else-if="error" class="empty-block">
        <span class="kpi-icon tone-rose"><Icon name="alert" :size="24" /></span>
        <b>成绩区加载失败</b>
        <p>{{ error }} 为避免误操作，加载失败时禁止保存与最终确认。</p>
        <div class="fail-actions"><button class="btn btn-primary btn-sm" type="button" @click="retry"><Icon name="refresh" :size="14" />重试</button></div>
      </div>

      <!-- 空：无可录学生 -->
      <div v-else-if="!stats.total" class="empty-block">
        <span class="kpi-icon tone-sky"><Icon name="users" :size="24" /></span>
        <b>{{ course.batches.length ? '该班暂无可录学生' : '尚未开设班级批次' }}</b>
        <p>
          {{ course.batches.length
            ? '当前批次还没有成员，所以没有可录入的成绩行。先加入班级成员，或切换到其他班级批次。'
            : '新建课程后需要先开设「课程 × 班级」批次，才能录入成绩。选择班级后将按该班名单加入成员。' }}
        </p>
        <div class="fail-actions">
          <button class="btn btn-primary btn-sm" type="button" @click="openMembers('class')">
            <Icon name="users" :size="14" />{{ course.batches.length ? '按班加入' : '开设班级批次' }}
          </button>
          <button class="btn btn-ghost btn-sm" type="button" @click="go('classes')">去班级与学生</button>
        </div>
      </div>

      <template v-else>
        <div class="ledger-tools">
          <label class="input"><Icon name="search" :size="16" /><input id="grade-search" v-model="gradeQuery" type="search" placeholder="搜索姓名或学号" aria-label="搜索成绩名单"><kbd>/</kbd></label>
          <div class="ledger-filters" role="group" aria-label="筛选成绩">
            <button v-for="[key, label, count] in filters" :key="key" type="button"
              :aria-pressed="gradeFilter === key" @click="selectGrades(key)">{{ label }} <b>{{ count }}</b></button>
          </div>
          <span v-if="gradeQuery || gradeFilter !== 'all'" role="status">显示 {{ visibleGrades.length }} 人</span>
          <span v-else-if="!readonly" class="key-help">↵ 下一行　↑ ↓ 切换　Esc 还原　Ctrl / ⌘ S 保存</span>
        </div>
        <div v-if="!visibleGrades.length" class="empty-block">没有匹配的学生 <button class="link-btn" @click="resetGradeView">清除筛选</button></div>
        <div v-else class="ledger-scroll" role="region" aria-label="成绩表" tabindex="0">
          <table class="ledger-grid" aria-label="学生成绩">
            <thead><tr><th>学生 <span>／ 学号</span></th><th>成绩 <span>／ 100</span></th><th>判定</th><th>教师备注与修改提示</th></tr></thead>
            <tbody>
              <tr v-for="row in visibleGrades" :key="row.no" :data-no="row.no" :class="{ modified: draftScores.has(row.no) || draftRemarks.has(row.no) }">
                <th scope="row">{{ row.name }} <span>{{ row.no }}</span></th>
                <td>
                  <input class="score-input" :class="'is-' + kindOf(row.score)"
                    :value="row.score ?? ''" placeholder="未录入" inputmode="numeric"
                    :readonly="readonly || pending" :aria-invalid="kindOf(row.score) === 'invalid'"
                    :aria-label="row.name + ' 的分数'" :aria-describedby="'note-' + row.no"
                    @input="onScore(row, $event)" @focus="$event.target.select()"
                    @blur="$event.target.value = row.score ?? ''" @keydown="scoreKey(row, $event)">
                </td>
                <td><span class="verdict" :class="kindOf(row.score)">{{ verdicts[kindOf(row.score)] }}</span></td>
                <td :id="'note-' + row.no" class="has-note">
                  <input class="remark-input" :value="row.remark || ''" placeholder="教师备注" maxlength="200"
                    :readonly="readonly || pending" :aria-label="row.name + ' 的成绩备注'" @input="onRemark(row, $event)">
                  <strong v-if="draftRemarks.has(row.no)">备注未保存</strong>
                  <strong v-if="draftScores.has(row.no)">原 {{ original.get(row.no) ?? '未录入' }} → {{ row.score === '' ? '未录入' : row.score }} · 未保存</strong>
                  <span :class="{ invalid: kindOf(row.score) === 'invalid' }">{{ remark(row,kindOf(row.score)) }}</span>
                </td>
              </tr>
            </tbody>
          </table>
        </div>
        <footer class="ledger-foot">
          <span>已录入 <b>{{ stats.pass + stats.fail }} / {{ stats.total }}</b> 人</span>
          <progress :max="stats.total" :value="stats.pass + stats.fail" aria-label="录入进度"/>
          <span>0 分 {{ zeroCount }} 人 · 低于 {{ PASS_LINE }} 分为不及格</span>
          <span v-if="dirty"><template v-if="gradeFilter !== 'all'">再次点击筛选更新名单。</template>{{ store.mode === 'api' ? '保存草稿后可导入 CSV' : '草稿仅教师可见' }}</span>
          <span v-else>{{ readonly ? '已锁定编辑' : '草稿仅教师可见 · 全班录入完成后可确认公布' }}</span>
        </footer>
      </template>
    </section>

    <!-- 课程级统计（S19） -->
    <section v-if="showStats" id="stats" class="card panel stack">
      <div class="panel-head">
        <h2 class="panel-title bar-mint">课程级统计 · 未录入不并入不及格</h2>
        <span class="spacer" />
        <span class="panel-hint">按已保存成绩汇总</span>
        <button class="link-btn" @click="showStats = false">收起</button>
      </div>
      <div class="workspace-table-scroll" role="region" aria-label="课程统计表" tabindex="0">
      <table class="table">
        <thead><tr><th>班级批次</th><th>人数</th><th>已录入</th><th>未录入</th><th>不及格</th><th>其中 0 分</th><th>状态</th></tr></thead>
        <tbody>
          <tr v-for="b in course.batches" :key="b.klass">
            <td>{{ b.klass }}</td>
            <td class="num">{{ batchStats(b).total }}</td>
            <td class="num">{{ batchStats(b).entered }}</td>
            <td class="num"><b v-if="batchStats(b).missing" class="t-amber">{{ batchStats(b).missing }}</b><template v-else>0</template></td>
            <td class="num"><b v-if="batchStats(b).fail" class="t-rose">{{ batchStats(b).fail }}</b><template v-else>0</template></td>
            <td class="num">{{ b.grades.filter((r) => kindOf(r.score) === 'fail' && Number(r.score) === 0).length }}</td>
            <td><span class="pill" :class="BATCH_PILL[b.status].cls">{{ BATCH_PILL[b.status].label }}</span></td>
          </tr>
        </tbody>
      </table>
      </div>
      <div class="notice">
        <Icon name="info" :size="16" />
        <span>课程级「未录入」只统计留空项；0 分是合法成绩，计入不及格而不是未录入。两个口径不会互相抵扣。</span>
      </div>
    </section>

    <div class="split stretch">
      <!-- 成员 -->
      <section id="members" class="card panel">
        <div class="panel-head">
          <h2 class="panel-title bar-sky">课程成员 · {{ klass }}</h2>
          <span class="panel-hint">{{ rows.length }} 人</span>
          <span class="spacer" />
          <label class="input sm member-search">
            <Icon name="search" :size="14" />
            <input aria-label="搜索课程成员" v-model="memberQuery" placeholder="按学号或姓名搜索">
          </label>
          <button class="btn btn-ghost btn-sm" type="button" @click="openMembers('single')"><Icon name="userPlus" :size="14" />单独加入</button>
          <button class="btn btn-primary btn-sm" type="button" @click="openMembers('class')"><Icon name="users" :size="14" />按班加入</button>
        </div>

        <div v-if="shownMembers.length" class="workspace-table-scroll" role="region" aria-label="成员表" tabindex="0">
        <table class="table">
          <thead><tr><th>学号</th><th>姓名</th><th>班级归属（加入时快照）</th><th class="right">操作</th></tr></thead>
          <tbody>
            <tr v-for="(row, index) in shownMembers" :key="row.no">
              <td class="num">{{ row.no }}</td>
              <td>
                <span class="person">
                  <span class="avatar sm" :class="TONES[index % TONES.length]">{{ row.name.slice(-1) }}</span>{{ row.name }}
                </span>
              </td>
              <td><span class="tag">{{ klass }}</span></td>
              <td class="right">
                <span class="row-actions">
                  <button type="button" @click="removeMember(row)"><Icon name="logout" :size="14" />移出</button>
                </span>
              </td>
            </tr>
          </tbody>
        </table>
        </div>

        <div v-else class="empty-block tight">
          <span class="kpi-icon tone-sky"><Icon name="search" :size="22" /></span>
          <b>{{ memberQuery ? '没有匹配的成员' : '该课程还没有成员' }}</b>
          <p>{{ memberQuery ? `按「${memberQuery}」没有找到课程成员；清空搜索后回到完整名单，成绩数据不受影响。` : '批次没有任何成员，成绩区也就没有可录学生。先按班加入或单独加入成员。' }}</p>
          <div class="fail-actions">
            <button v-if="memberQuery" class="btn btn-ghost btn-sm" type="button" @click="memberQuery = ''">清空搜索</button>
            <button class="btn btn-primary btn-sm" type="button" @click="openMembers('class')">加入成员</button>
          </div>
        </div>

        <!-- 无班级归属成员 -->
        <template v-if="unassigned.length">
          <div class="notice warn inline">
            <Icon name="alert" :size="16" />
            <span class="notice-body">
              <b>无班级归属成员 {{ unassigned.length }} 人（不计入按班名单）：</b>
              <span v-for="s in unassigned" :key="s.no" class="tag" style="margin: 4px 6px 0 0">{{ s.name }} · {{ s.no }}</span>
              <br>他们没有当前班级归属，因此不会出现在任何班级批次的成绩表与统计里。
            </span>
          </div>
        </template>

        <button v-if="filteredMembers.length > 5" class="link-btn expand" type="button" @click="expanded = !expanded">
          {{ expanded ? '收起' : `展开全部 ${filteredMembers.length} 人` }} <Icon name="chevronDown" :size="14" />
        </button>
      </section>

      <!-- 变更记录 -->
      <section id="changes" class="card panel">
        <div class="panel-head">
          <h2 class="panel-title bar-peach">变更记录</h2>
          <span class="spacer" />
          <span class="panel-hint">{{ store.mode === 'api' ? '本课程 · 最近 50 条' : '仅任课教师可见' }}</span>
          <button v-if="store.mode === 'api'" class="link-btn" @click="readHistory">刷新</button>
        </div>
        <p role="status" v-if="historyState || !records.length">{{ historyState || '暂无变更记录' }}</p>
        <div v-for="item in records.slice(0, moreChanges ? records.length : variant === 'changes' ? 6 : 2)" :key="item.id ?? item.time + item.change" class="list-card" :class="`accent-${item.tone}`">
          <h4>{{ item.change }}</h4>
          <div class="sub">{{ item.target }}</div>
          <div class="meta-row">
            <span><Icon name="clock" :size="13" />{{ item.time }}</span>
            <span><Icon name="user" :size="13" />{{ item.who }}</span>
          </div>
          <div class="change-diff" style="margin-top: 8px">
            <span class="from">{{ item.from }}</span>
            <Icon name="arrowRight" :size="12" />
            <span class="to" :class="{ bad: String(item.to).includes('草稿') || String(item.to).includes('移出') }">{{ item.to }}</span>
          </div>
          <div class="reason">{{ item.reason }}</div>
        </div>
        <p class="panel-hint side-foot">记录只增不改，任何角色都不能编辑或删除。已加载 {{ records.length }} 条。<button v-if="records.length > (variant === 'changes' ? 6 : 2)" class="link-btn" @click="moreChanges = !moreChanges">{{ moreChanges ? '收起' : '展开全部' }}</button></p>
      </section>

      <!-- 成绩复核申请 -->
      <section id="reviews" class="card panel">
        <div class="panel-head">
          <h2 class="panel-title bar-sky">成绩复核申请</h2>
          <span class="spacer" />
          <span class="panel-hint">{{ store.mode === 'api' ? '本课程 · 待处理' : '仅任课教师可见' }}</span>
          <button v-if="store.mode === 'api'" class="link-btn" @click="loadReviews">刷新</button>
        </div>
        <p role="status" v-if="reviewState || !reviews.length">{{ reviewState || '暂无待处理的复核申请' }}</p>
        <div v-for="r in reviews" :key="r.id" class="list-card accent-sky">
          <h4>{{ r.studentName }} · {{ r.studentNo }}</h4>
          <div class="sub">{{ r.courseName }} · {{ r.klass }} · {{ r.semesterId }}</div>
          <div class="sub">{{ r.reason }}</div>
          <div class="meta-row">
            <span><Icon name="clock" :size="13" />{{ r.createdAt }}</span>
            <span>原成绩 {{ r.scoreBefore }}</span>
          </div>
          <div class="review-controls">
            <label class="input"><span>拟更正成绩</span><input type="number" min="0" max="100" v-model="reviewForm[r.id].newScore" placeholder="0–100"></label>
            <label class="input"><span>处理意见</span><input type="text" v-model="reviewForm[r.id].reply" maxlength="300" placeholder="请说明依据与处理结果"></label>
            <button class="btn btn-primary btn-sm" type="button" @click="handleReview(r.id, 'approve')">提交更正审核</button>
            <button class="btn btn-ghost btn-sm" type="button" @click="handleReview(r.id, 'reject')">驳回</button>
          </div>
        </div>
        <p class="panel-hint side-foot">管理员在业务中心批准后仅更新该生的成绩。审核期间全班仍可查询原成绩。</p>
      </section>
    </div>

    <!-- 最终确认弹窗 -->
    <dialog v-modal v-if="confirmDialog.open" aria-labelledby="confirmation-title" class="dialog-backdrop" @cancel.prevent @click.self="confirmDialog.open = false">
      <section class="dialog-card">
        <button class="dialog-close" type="button" aria-label="关闭" @click="confirmDialog.open = false"><Icon name="x" :size="16" /></button>

        <template v-if="confirmDialog.mode === 'reopen'">
          <h2 id="confirmation-title">退回草稿</h2>
          <p class="dialog-sub">退回后，学生将暂时看不到 {{ klass }} 的该批次成绩。更正后可重新公布。</p>
          <div class="dialog-actions">
            <button class="btn btn-ghost" type="button" @click="confirmDialog.open = false">取消</button>
            <button class="btn withdraw" type="button" :disabled="pending" @click="doReopen">撤回公布</button>
          </div>
        </template>
        <template v-else-if="confirmDialog.mode === 'reject'">
          <h2 id="confirmation-title">无法最终确认</h2>
          <p class="dialog-sub">{{ course.code }} × {{ klass }}：以下 {{ confirmDialog.items.length }} 名学生需要先修正，批次仍保持草稿。</p>
          <div class="dialog-list">
            <b>逐条点名</b>
            <ul>
              <li v-for="item in confirmDialog.items" :key="item.no">
                {{ item.name }}（{{ item.no }}）——{{ item.kind === 'missing' ? '未录入：留空不等于 0 分' : '非法值：请输入 0–100 的整数' }}
              </li>
            </ul>
          </div>
          <div class="dialog-actions">
            <button class="btn btn-ghost" type="button" @click="confirmDialog.open = false">返回修改</button>
            <button class="btn btn-primary" type="button" @click="focusFirstBlocking">去修正（{{ confirmDialog.items[0]?.name }}）</button>
          </div>
        </template>

        <template v-else>
          <h2 id="confirmation-title">最终确认并公布</h2>
          <p>{{ course.name }} · {{ semesterLabel }}</p>
          <p v-if="dirty" class="save-first">将先保存全班 {{ draftScores.size + draftRemarks.size }} 项修改，再公布成绩。</p>
          <p class="dialog-sub">{{ course.code }} × {{ klass }}：确认后该批次转为只读，学生端将看到成绩。</p>
          <div class="dialog-list">
            <b>确认前核对</b>
            <ul>
              <li>学生 {{ stats.total }} 人，全部为合法成绩（未录入 {{ stats.missing }}）</li>
              <li>不及格 {{ stats.fail }} 人（含 0 分 {{ zeroCount }} 人）；0 分是合法成绩</li>
              <li>当前版本 v{{ batch?.version }}，确认后学生端「我的成绩」可见</li>
            </ul>
          </div>
          <div class="dialog-actions">
            <button class="btn btn-ghost" type="button" @click="confirmDialog.open = false">再检查一遍</button>
            <button class="btn btn-primary" type="button" :disabled="pending" @click="doConfirm">{{ pending ? '处理中…' : '确认并公布' }}</button>
          </div>
        </template>
      </section>
    </dialog>

    <dialog v-modal aria-label="合并成绩" v-if="merge" class="dialog-backdrop" @cancel.prevent>
      <section class="dialog-card grade-review">
        <h2>核对同时修改的成绩</h2>
        <p class="dialog-sub">服务器 v{{ merge.view.version }} · 自动保留 {{ merge.retained.size + merge.retainedRemarks.size }} 项。合并后仍需手动保存。</p>
        <div class="review-scroll">
          <table>
            <thead><tr><th>学生</th><th>原值</th><th>本地</th><th>服务器</th><th>采用</th></tr></thead>
            <tbody><tr v-for="d in merge.decisions" :key="d.field + d.no">
              <td>{{ d.name }} · {{ d.no }} · {{ d.field === 'remark' ? '备注' : '成绩' }}</td><td>{{ d.before ?? '空' }}</td><td>{{ d.local ?? '空' }}</td><td>{{ d.server ?? '空' }}</td>
              <td><select v-model="d.choice" :aria-label="d.no + (d.field === 'remark' ? ' 采用备注' : ' 采用成绩')">
                <option disabled value="">{{ d.reason || '请选择' }}</option>
                <option v-if="!d.reason" value="local">本地</option>
                <option value="server">{{ d.reason ? '放弃本地修改' : '服务器' }}</option>
              </select></td>
            </tr></tbody>
          </table>
        </div>
        <button class="btn btn-ghost" @click="merge = null">取消</button>
        <button class="btn btn-primary" :disabled="merge.decisions.some(d => !d.choice)" @click="applyMerge">应用选择</button>
      </section>
    </dialog>
    <GradeHistory v-if="historyOpen && batch" :code="courseCode" :klass="klass" :version="batch.version"
      :locked="readonly || batch.status !== 'draft'" @close="historyOpen = false" @restored="restored"
      @conflict="historyOpen = false; showSaveFailure($event, batch.version)" />
    <dialog v-modal aria-labelledby="csv-title" v-if="csvImport.open" class="dialog-backdrop" @cancel.prevent>
      <section class="dialog-card grade-review">
        <h2 id="csv-title">导入成绩 CSV</h2>
        <p class="dialog-sub">{{ courseCode }} · {{ klass }} · {{ batch?.semesterId }} · v{{ csvImport.version }}</p>
        <p class="dialog-sub">可先导出当前批次，保留学号、姓名和成绩列。空分会跳过，导入后仍需手动公布。</p>
        <form @submit.prevent="importCsv" @keydown.esc.stop="!pending && (csvImport.open = false)">
          <label for="grade-csv">选择 CSV 文件（请保留导出模板首行的学期、课程和批次标识）</label>
          <input id="grade-csv" type="file" accept=".csv,text/csv" :disabled="pending"
            @change="csvImport.file = $event.target.files[0] || null; csvImport.error = ''; review = null; risksOnly = false">
          <template v-if="review">
            <p class="review-summary" role="status">新增 {{ review.added }} · 覆盖 {{ review.changes.length - review.added }} · 不变 {{ review.unchanged }} · 空分跳过 {{ review.skipped }} · 跨及格线 {{ review.crossed }}</p>
            <details v-if="review.offenders.length" open>
              <summary>请修正 {{ review.offenders.length }} 条记录后重新选文件，尚未写入</summary>
              <button class="btn btn-ghost" type="button" @click="downloadErrors">下载错误报告</button>
              <p>按报告中的记录序号修正原 CSV，再用上方文件选择框重新预览。</p>
              <div class="review-scroll"><p v-for="(o,i) in review.offenders" :key="i">{{ o.no }} {{ o.name }} {{ o.value }} · {{ o.reason }}</p></div>
            </details>
            <details v-if="review.absentMissing.length">
              <summary>文件未包含且仍缺分的学生（{{ review.absentMissing.length }}）</summary>
              <div class="review-scroll"><p v-for="s in review.absentMissing" :key="s.no">{{ s.no }} · {{ s.name }}</p></div>
            </details>
            <p v-if="!review.changes.length && !review.offenders.length">没有可写入的变化。</p>
            <template v-if="review.changes.length">
              <label><input type="checkbox" v-model="risksOnly"> 只看跨及格线或零分（不影响导入范围）</label>
              <div class="review-scroll">
                <table><thead><tr><th>记录</th><th>学生</th><th>原分</th><th>新分</th><th>变化</th></tr></thead>
                  <tbody><tr v-for="c in displayedChanges" :key="c.no">
                    <td>{{ c.record }}</td><td>{{ c.name }} · {{ c.no }}</td><td>{{ c.from ?? '空' }}</td><td>{{ c.to }}</td>
                    <td>{{ c.crossing ? (c.to >= PASS_LINE ? '转及格' : '转不及格') : c.from == null ? '新增' : (c.to > c.from ? '+' : '') + (c.to - c.from) }}</td>
                  </tr></tbody>
                </table>
                <p v-if="!displayedChanges.length">没有符合筛选的记录</p>
              </div>
            </template>
          </template>
          <p v-if="csvImport.error" role="alert">{{ csvImport.error }}</p>
          <div class="dialog-actions">
            <button class="btn btn-ghost" type="button" :disabled="pending" @click="csvImport.open = false">取消</button>
            <button class="btn btn-primary" type="submit" :disabled="!csvImport.file || pending || !!review?.offenders.length || review?.changes.length === 0">{{ pending ? '处理中…' : review ? '写入 ' + review.changes.length + ' 条草稿' : '预览并核对' }}</button>
          </div>
        </form>
      </section>
    </dialog>

    <!-- 加入成员弹窗 -->
    <dialog v-modal @cancel.prevent aria-labelledby="workspace-dialog-title" v-if="memberDialog.open" class="dialog-backdrop" @click.self="!pending && (memberDialog.open = false)">
      <section class="dialog-card" :inert="pending">
        <button class="dialog-close" type="button" aria-label="关闭" @click="memberDialog.open = false"><Icon name="x" :size="16" /></button>
        <h2 id="workspace-dialog-title">{{ openingNewBatch ? '开设班级批次' : '加入课程成员' }}</h2>
        <p class="dialog-sub">
          <template v-if="openingNewBatch">
            课程 {{ course.code }} 还没有「{{ memberDialog.klass || '所选班级' }}」批次。确认后将开设批次，并按该班当前名单全部加入（成绩默认未录入）。
          </template>
          <template v-else>
            加入 {{ course.code }} × {{ memberDialog.klass }}。新成员默认留空（未录入），需要录入后才能确认。
          </template>
        </p>

        <div class="dialog-fields">
          <div class="field">
            <label for="m-class">{{ openingNewBatch ? '开设班级' : '来源班级' }}</label>
            <div class="input">
              <select id="m-class" v-model="memberDialog.klass" :disabled="memberDialog.mode === 'single'" @change="selectInitialMembers" style="border:0;outline:0;background:none;flex:1">
                <option v-for="c in store.data.classes" :key="c.name" :value="c.name">{{ c.name }}（{{ c.students.length }} 人）</option>
              </select>
            </div>
          </div>
        </div>

        <div v-if="candidates.length" class="dialog-list">
          <b v-if="openingNewBatch">该班 {{ candidates.length }} 人将全部加入</b>
          <div v-else style="display:flex;align-items:center;justify-content:space-between;gap:12px">
            <label style="display:flex;align-items:center;gap:8px;cursor:pointer">
              <input type="checkbox" :checked="allCandidatesSelected" @change="toggleAllCandidates">
              <b>{{ allCandidatesSelected ? '取消全选' : '全选' }}（{{ memberDialog.selected.length }}/{{ candidates.length }}）</b>
            </label>
              <span class="panel-hint">仅加入勾选的学生</span>
          </div>
          <div style="display:grid;gap:6px;margin-top:6px;max-height:220px;overflow:auto">
            <label v-for="s in candidates" :key="s.no" style="display:flex;align-items:center;gap:8px">
              <input
                type="checkbox"
                :checked="openingNewBatch || memberDialog.selected.includes(s.no)"
                :disabled="openingNewBatch"
                @change="toggleCandidate(s.no)"
              >
              <span>{{ s.name }} · {{ s.no }}</span>
            </label>
          </div>
        </div>
        <div v-else class="dialog-list">
          <b>{{ openingNewBatch ? '该班暂无学生' : '没有可加入的学生' }}</b>
          {{ openingNewBatch ? '请先在「班级与学生」中添加学生。' : '该班级的学生都已在批次中。' }}
        </div>

        <div v-if="openingNewBatch && candidates.length" class="notice" style="margin-top:12px">
          <Icon name="info" :size="16" />
          <span>开设批次会加入全班学生，之后可在课程成员列表中调整。</span>
        </div>
        <div v-else-if="batch?.status === 'confirmed'" class="danger-note">
          <b>注意：</b>当前批次已确认。加入成员会按原型规则<b>退回草稿</b>并生成只增不改的变更记录，学生端暂时看不到该课程成绩。
        </div>

        <div class="dialog-actions">
          <button class="btn btn-ghost" type="button" @click="memberDialog.open = false">取消</button>
          <button class="btn btn-primary" type="button" :disabled="pending || !candidates.length || (!openingNewBatch && !memberDialog.selected.length)" @click="addMembers">
            {{ pending ? '正在提交…' : openingNewBatch ? '开设并加入' : '加入 ' + memberDialog.selected.length + ' 人' }}
          </button>
        </div>
      </section>
    </dialog>
    </template>
  </AppShell>
</template>

<style scoped>
.remark-input { display: block; width: 100%; min-width: 0; height: 32px; padding: 0 8px; border: 1px solid var(--line); border-radius: var(--radius); background: var(--surface); font-size: 13px; color: var(--ink) }
.remark-input:read-only { border-style: dashed; color: var(--muted) }
.remark-input:hover { border-color: var(--muted) }
.dialog-card.grade-review { width: min(720px, 94vw); max-width: 94vw; max-height: 90vh; overflow: auto; overflow-wrap: anywhere }
.grade-review input[type=file] { max-width: 100% }
.review-summary { background: var(--mint-50); color: var(--success-ink); padding: 12px; border-radius: var(--radius); font-weight: 600 }
.grade-review details { margin: 12px 0; color: var(--warning-ink) }
.grade-review summary { cursor: pointer }
.review-scroll { overflow: auto; max-height: 32vh; margin: 12px 0 }
.review-scroll table { width: 100%; font-size: 14px; white-space: nowrap; border-collapse: collapse }
.review-scroll th { position: sticky; top: 0; background: var(--surface-2) }
.review-scroll td, .review-scroll th { padding: var(--space-3); text-align: left; border-bottom: 1px solid var(--line) }
.review-scroll select { padding: var(--space-2); border-radius: var(--radius-sm); border: 1px solid var(--line-strong) }
.review-controls { display: flex; align-items: flex-end; gap: 8px; flex-wrap: wrap; margin-top: 10px }
.review-controls .input { flex: 1 1 180px; min-width: 0 }
.review-controls .input span { display: block; font-size: 12px; opacity: .75; margin-bottom: 4px }
.review-controls input { width: 100%; padding: var(--space-2); border-radius: var(--radius-sm); border: 1px solid var(--line-strong); background: var(--surface); color: inherit; font: inherit }
</style>

<style scoped src="../styles/workspace.css"></style>

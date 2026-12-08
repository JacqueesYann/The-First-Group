<script setup>
import { computed, nextTick, onMounted, onUnmounted, reactive, ref, watch } from 'vue'
import Icon from '../components/Icon.vue'
import AppShell from '../components/AppShell.vue'
import { api } from '../services/api.js'
import { classes, findClass, notify, pushChange, store } from '../services/store.js'
import { plainText } from '../services/text.js'
import {
  addStudent, createClass, deleteClass, push, renameClass, renameStudent, transferStudent,
} from '../services/remote.js'

const props = defineProps({ state: { type: Object, default: null } })

const variant = computed(() => props.state?.preset?.variant || 'default')
const loading = ref(false)
const error = ref('')
const selected = ref('计算机2101')
const query = ref('')
const banner = ref(null)

const TONES = ['blue', 'lavender', 'mint', 'peach', 'sky', 'rose']

const dialog = reactive({
  open: false, kind: '', error: '',
  name: '', no: '', studentName: '', target: '', student: null, replacing: false,
})

const currentClass = computed(() => findClass(selected.value))
const roster = computed(() => currentClass.value?.students || [])
const unassigned = computed(() => store.data.unassigned || [])
const totalStudents = computed(() => classes().reduce((sum, c) => sum + c.students.length, 0) + unassigned.value.length)
const newCount = computed(() => roster.value.filter((s) => s.isNew).length)

const filtered = computed(() => {
  const q = query.value.trim().toLowerCase()
  if (!q) return roster.value
  return roster.value.filter((s) => `${s.no} ${s.name}`.toLowerCase().includes(q))
})

const accountOf = (no) => store.data.accounts.find((a) => a.username === no)
const accountPill = (no) => {
  const acc = accountOf(no)
  if (!acc) return { cls: 'pill-muted', label: '未开通' }
  if (acc.status === 'disabled') return { cls: 'pill-fail', label: '已停用' }
  return { cls: 'pill-ok', label: '已开通' }
}

/* ---------------- 状态预设 ---------------- */

watch(() => props.state, () => apply(), { immediate: true })

function apply() {
  const v = variant.value
  error.value = ''
  loading.value = false
  banner.value = null
  selected.value = '计算机2101'
  query.value = ''

  if (v === 'addsuccess') {
    // 与真实「添加学生」走同一条路径，产物即状态：新行 + 计数更新 + 成功反馈
    const klass = '计算机2101'
    const student = { no: '20230111', name: '林嘉', isNew: true }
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
  if (v === 'emptyroster') { selected.value = '数据科学2202'; return }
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
  query.value = ''
  banner.value = null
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
function openRenameStudent(student) {
  Object.assign(dialog, { open: true, kind: 'renameStudent', error: '', name: student.name, target: student.no, student })
}
function openTransfer(student) {
  Object.assign(dialog, { open: true, kind: 'transfer', error: '', target: classes().find((c) => c.name !== selected.value)?.name || '', student })
}
function closeDialog() { dialog.open = false }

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
  target.students.push({ no, name, isNew: true })
  store.data.accounts.push({ username: no, password: '123456', role: 'student', displayName: name, status: 'active' })
  const ok = await push(() => addStudent(selected.value, no, name))
  if (!ok) return
  banner.value = { tone: 'ok', text: `已添加 <b>${name}（${no}）</b>；登录账号已同步创建（初始口令 123456）。` }
  notify(`已添加 ${name}（${no}）`, 'ok')
  closeDialog()
}

async function saveNewClass() {
  dialog.error = ''
  const name = dialog.name.trim()
  if (!name) { dialog.error = '班级名称必填。'; return }
  if (classes().some((c) => c.name === name)) { dialog.error = `班级「${name}」已存在。`; return }
  store.data.classes.push({ id: `C${Date.now()}`, name, tone: TONES[classes().length % TONES.length], students: [] })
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

async function saveRenameStudent() {
  dialog.error = ''
  const name = dialog.name.trim()
  if (!name) { dialog.error = '姓名必填。'; return }
  dialog.student.name = name
  const account = store.data.accounts.find((a) => a.username === dialog.target)
  if (account) account.displayName = name
  const ok = await push(() => renameStudent(dialog.target, name))
  if (!ok) return
  notify(`已把 ${dialog.target} 的姓名改为 ${name}`, 'ok')
  closeDialog()
}

async function saveTransfer() {
  dialog.error = ''
  const to = findClass(dialog.target)
  if (!to) { dialog.error = '请选择目标班级。'; return }
  const from = currentClass.value
  if (!from) { dialog.error = '当前没有选中班级。'; return }
  if (to.name === from.name) { dialog.error = '目标班级与当前班级相同。'; return }
  const index = from.students.findIndex((s) => s.no === dialog.student.no)
  if (index < 0) { dialog.error = '学生不在当前名单中。'; return }
  const [student] = from.students.splice(index, 1)
  to.students.push({ ...student, isNew: false })
  const ok = await push(() => transferStudent(student.no, to.name))
  if (!ok) return
  banner.value = {
    tone: 'info',
    text: `已把 <b>${student.name}（${student.no}）</b>从「${from.name}」转到「${to.name}」：只更新当前归属，历史课程成员关系与成绩不变。`,
  }
  notify(`已转班到 ${to.name}`, 'ok')
  closeDialog()
}

function submitDialog() {
  const map = { add: saveAdd, newClass: saveNewClass, rename: saveRename, delete: saveDelete, renameStudent: saveRenameStudent, transfer: saveTransfer }
  map[dialog.kind]?.()
}

function onEsc(event) {
  if (event.key === 'Escape' && dialog.open) closeDialog()
}
onMounted(() => window.addEventListener('keydown', onEsc))
onUnmounted(() => window.removeEventListener('keydown', onEsc))

const targetOptions = computed(() => classes().filter((c) => c.name !== selected.value).map((c) => c.name))
</script>

<template>
  <AppShell role="teacher" nav="classes">
    <div class="page-head">
      <div>
        <h1 class="page-title">班级与学生</h1>
        <p class="page-sub">班级目录全局共享 · 学生转班只改当前归属，不改写历史课程与成绩</p>
      </div>
      <div class="head-actions">
        <button class="btn btn-ghost" type="button" @click="openNewClass"><Icon name="plus" :size="16" />新建班级</button>
        <button class="btn btn-primary" type="button" @click="openAdd"><Icon name="userPlus" :size="16" />添加学生</button>
      </div>
    </div>

    <!-- 加载中 / 失败 -->
    <template v-if="loading && !error">
      <div class="kpi-row cols-3">
        <div v-for="i in 3" :key="i" class="card sk-kpi"><span class="sk sk-circle" /><div class="sk-stack" style="flex:1"><span class="sk sk-line w40" /><span class="sk sk-line lg" style="width:50%" /></div></div>
      </div>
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
      <div class="kpi-row cols-3">
        <div class="card kpi">
          <span class="kpi-icon tone-lavender"><Icon name="layers" :size="20" /></span>
          <div><div class="kpi-label">班级数</div><div class="kpi-value">{{ classes().length }}</div></div>
        </div>
        <div class="card kpi">
          <span class="kpi-icon tone-primary"><Icon name="users" :size="20" /></span>
          <div><div class="kpi-label">学生总数</div><div class="kpi-value">{{ totalStudents }}</div></div>
        </div>
        <div class="card kpi">
          <span class="kpi-icon tone-mint"><Icon name="userPlus" :size="20" /></span>
          <div>
            <div class="kpi-label">{{ selected ? selected + ' 人数' : '当前班级人数' }}</div>
            <div class="kpi-value">
              {{ selected ? roster.length : '—' }}
              <small v-if="newCount">本次新增 {{ newCount }} 人</small>
            </div>
          </div>
        </div>
      </div>

      <div v-if="banner" class="notice block" :class="banner.tone">
        <Icon :name="banner.tone === 'warn' ? 'alert' : banner.tone === 'ok' ? 'checkCircle' : 'info'" :size="16" />
        <span class="notice-body">{{ plainText(banner.text) }}</span>
      </div>

      <div class="master-detail" style="margin-top: 20px">
        <!-- 左：班级目录 -->
        <section class="card panel">
          <div class="panel-head">
            <h2 class="panel-title bar-lavender">班级目录</h2>
            <span class="spacer" />
            <button class="icon-btn" type="button" aria-label="新建班级" @click="openNewClass"><Icon name="plus" :size="16" /></button>
          </div>

          <div v-if="!classes().length" class="empty-block tight">
            <span class="kpi-icon tone-lavender"><Icon name="layers" :size="22" /></span>
            <b>还没有班级</b>
            <p>先创建第一个班级，才能添加学生与建立课程批次。</p>
            <button class="btn btn-primary btn-sm" type="button" @click="openNewClass"><Icon name="plus" :size="14" />创建首个班级</button>
          </div>

          <div v-else class="klass-list">
            <button
              v-for="klass in classes()"
              :key="klass.name"
              class="klass-item"
              :class="{ active: selected === klass.name }"
              type="button"
              @click="selectClass(klass.name)"
            >
              <span class="klass-mark" :class="`tone-${klass.tone}`">{{ klass.name.slice(0, 1) }}</span>
              <span class="klass-text"><b>{{ klass.name }}</b><span>{{ klass.students.length }} 人</span></span>
              <span class="klass-more" title="重命名 / 删除" @click.stop>
                <button type="button" aria-label="重命名班级" @click.stop="openRename(klass)"><Icon name="edit" :size="15" /></button>
                <button type="button" aria-label="删除班级" @click.stop="openDelete(klass)"><Icon name="trash" :size="15" /></button>
              </span>
            </button>
          </div>

          <div v-if="unassigned.length" class="notice inline">
            <Icon name="info" :size="16" />
            <span class="notice-body"><b>无班级归属 {{ unassigned.length }} 人：</b>{{ unassigned.map((s) => s.name).join('、') }}。这些学生保留成绩，但不计入任何班级批次。</span>
          </div>
        </section>

        <!-- 右：名单 -->
        <section class="card panel">
          <template v-if="!selected">
            <div class="panel-head"><h2 class="panel-title">学生名单</h2></div>
            <div class="empty-block">
              <span class="kpi-icon tone-primary"><Icon name="users" :size="24" /></span>
              <b>{{ classes().length ? '先选择一个班级' : '还没有任何班级' }}</b>
              <p>{{ classes().length ? '左侧班级目录里的名单才会加载到这里；未选择时不会显示任何学生的学号、姓名或账号状态。' : '班级是学生的当前归属，也是课程批次的基础。创建第一个班级后即可添加学生。' }}</p>
              <button v-if="classes().length" class="btn btn-primary btn-sm" type="button" @click="selectClass(classes()[0].name)">选择 {{ classes()[0].name }}</button>
              <button v-else class="btn btn-primary btn-sm" type="button" @click="openNewClass"><Icon name="plus" :size="14" />创建首个班级</button>
            </div>
          </template>

          <template v-else>
            <div class="panel-head">
              <h2 class="panel-title">{{ selected }} · 学生名单</h2>
              <span class="spacer" />
              <label class="input sm search-box">
                <Icon name="search" :size="16" />
                <input v-model="query" placeholder="按学号或姓名搜索">
              </label>
              <button class="btn btn-primary btn-sm" type="button" @click="openAdd"><Icon name="userPlus" :size="14" />添加学生</button>
            </div>

            <table v-if="filtered.length" class="table">
              <thead><tr><th>学号</th><th>姓名</th><th>当前班级归属</th><th>登录账号</th><th class="right">操作</th></tr></thead>
              <tbody>
                <tr v-for="(student, index) in filtered" :key="student.no" :class="{ 'row-new': student.isNew }">
                  <td class="num">{{ student.no }}</td>
                  <td>
                    <span class="person">
                      <span class="avatar sm" :class="TONES[index % TONES.length]">{{ student.name.slice(-1) }}</span>{{ student.name }}
                      <span v-if="student.isNew" class="pill pill-ok no-dot">新增</span>
                    </span>
                  </td>
                  <td><span class="tag">{{ selected }}</span></td>
                  <td><span class="pill" :class="accountPill(student.no).cls">{{ accountPill(student.no).label }}</span></td>
                  <td class="right">
                    <span class="row-actions">
                      <button type="button" @click="openRenameStudent(student)"><Icon name="edit" :size="14" />改姓名</button>
                      <button type="button" @click="openTransfer(student)"><Icon name="swap" :size="14" />转班</button>
                    </span>
                  </td>
                </tr>
              </tbody>
            </table>

            <div v-else class="empty-block">
              <span class="kpi-icon tone-sky"><Icon name="search" :size="24" /></span>
              <b>{{ query ? '没有匹配的学生' : '该班暂无学生' }}</b>
              <p>{{ query ? `按「${query}」没有找到学号或姓名匹配的学生，清空搜索可恢复完整名单。` : '这个班级还没有任何学生。添加学生后，名单、人数与课程批次都会同步更新。' }}</p>
              <div class="fail-actions">
                <button v-if="query" class="btn btn-ghost btn-sm" type="button" @click="query = ''">清空搜索</button>
                <button class="btn btn-primary btn-sm" type="button" @click="openAdd"><Icon name="userPlus" :size="14" />添加学生</button>
              </div>
            </div>

            <div class="table-foot">
              <span class="panel-hint" id="stu-count">{{ query ? `匹配 ${filtered.length} 人` : `共 ${filtered.length} 人` }}</span>
              <span class="notice"><Icon name="info" :size="16" /><span>转班只改当前归属；已有课程成员关系与成绩历史保持不变。</span></span>
            </div>
          </template>
        </section>
      </div>
    </template>

    <!-- 弹窗 -->
    <div v-if="dialog.open" class="dialog-backdrop" @click.self="closeDialog" @keydown.esc="closeDialog">
      <section class="dialog-card" role="dialog" aria-modal="true">
        <button class="dialog-close" type="button" aria-label="关闭" @click="closeDialog"><Icon name="x" :size="16" /></button>

        <template v-if="dialog.kind === 'add'">
          <h2>添加学生</h2>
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
          <h2>新建班级</h2>
          <p class="dialog-sub">班级是学生的当前归属；课程按「课程 × 班级」建立批次。</p>
          <div class="dialog-fields">
            <div class="field"><label for="d-cname">班级名称</label>
              <div class="input" :class="{ error: dialog.error }"><input id="d-cname" v-model="dialog.name" placeholder="例如 计算机2103"></div>
            </div>
          </div>
          <div v-if="dialog.error" class="danger-note" role="alert">{{ dialog.error }}</div>
        </template>

        <template v-else-if="dialog.kind === 'rename'">
          <h2>重命名班级</h2>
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
          <h2>删除班级 · 需要确认</h2>
          <p class="dialog-sub">你正在删除「{{ dialog.target }}」。这个操作会影响课程批次的班级归属，但不会删除学生与成绩。</p>
          <div class="danger-note">
            <b>⚠️ 危险操作，请确认影响范围：</b><br>
            · {{ (findClass(dialog.target)?.students || []).length }} 名学生的当前归属将变为「无班级归属」<br>
            · {{ store.data.courses.flatMap((c) => c.batches).filter((b) => b.klass === dialog.target).length }} 个课程批次仍保留，历史成绩一条不删<br>
            · 学生重新加入班级后可继续使用原有成绩记录
          </div>
          <div v-if="dialog.error" class="danger-note" role="alert">{{ dialog.error }}</div>
        </template>

        <template v-else-if="dialog.kind === 'renameStudent'">
          <h2>修改姓名</h2>
          <p class="dialog-sub">学号 {{ dialog.target }} · 只改姓名，不影响账号与成绩。</p>
          <div class="dialog-fields">
            <div class="field"><label for="d-sname">姓名</label>
              <div class="input" :class="{ error: dialog.error }"><input id="d-sname" v-model="dialog.name"></div>
            </div>
          </div>
          <div v-if="dialog.error" class="danger-note" role="alert">{{ dialog.error }}</div>
        </template>

        <template v-else-if="dialog.kind === 'transfer'">
          <h2>转班</h2>
          <p class="dialog-sub">把 {{ dialog.student?.name }}（{{ dialog.student?.no }}）从「{{ selected }}」转到其他班级。</p>
          <div class="dialog-fields">
            <div class="field"><label for="d-target">目标班级</label>
              <div class="input">
                <select id="d-target" v-model="dialog.target" style="border:0;outline:0;background:none;flex:1">
                  <option v-for="name in targetOptions" :key="name" :value="name">{{ name }}</option>
                </select>
              </div>
            </div>
          </div>
          <div class="dialog-list">
            <b>转班只更新当前归属</b>
            <ul><li>历史课程成员关系与已录入/已确认成绩保持不变</li><li>新班级的课程批次不会自动加入该学生</li></ul>
          </div>
          <div v-if="dialog.error" class="danger-note" role="alert">{{ dialog.error }}</div>
        </template>

        <div class="dialog-actions">
          <button class="btn btn-ghost" type="button" @click="closeDialog">取消</button>
          <button v-if="dialog.kind === 'delete'" class="btn btn-danger" type="button" @click="submitDialog">确认删除班级</button>
          <button v-else class="btn btn-primary" type="button" @click="submitDialog">确认</button>
        </div>
      </section>
    </div>
  </AppShell>
</template>

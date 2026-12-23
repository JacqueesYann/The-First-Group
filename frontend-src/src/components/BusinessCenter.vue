<script setup>
import { computed, ref } from 'vue'
import RegistrationPanel from './RegistrationPanel.vue'
import InsightsPanel from './InsightsPanel.vue'
import Icon from './Icon.vue'
import { vFocusLoop } from './modal.js'
import { store } from '../services/store.js'
import { get, post } from '../services/http.js'

const dialog = ref()
const opened = ref(false)
const tab = ref('申请审批')
const tabs = ['申请审批', '选课与考试', '分析与帮扶']
const student = store.session.role === 'student'
const admin = store.session.role === 'admin'
const data = ref({ records: [], options: [] })
const busy = ref(false)
const message = ref('')
const error = ref('')
const filter = ref('全部')
const form = ref({ kind: student ? 'review' : 'publish', batch: '', reason: '' })
const answers = ref({})
const scores = ref({})
const labels = { correction:'成绩更正审核', review:'成绩复核', publish:'发布审核', suspended:'休学', enrolled:'复学' }
const states = { proposed:'更正待审核', completed:'已更正公布', pending:'处理中', approved:'已通过', rejected:'已驳回' }
const needsBatch = computed(() => ['review','publish'].includes(form.value.kind))
const pending = computed(() => data.value.records.filter(r => ['pending','proposed'].includes(r.state)))
const records = computed(() => {
  if (filter.value === '进行中') return pending.value
  if (filter.value === '已结束') return data.value.records.filter(r => !['pending','proposed'].includes(r.state))
  return data.value.records
})

function canDecide(r) {
  return r.state === 'pending' && r.applicant !== store.session.username &&
    (r.kind === 'review' ? r.handler === store.session.username : data.value.admin)
}

async function run(path, body) {
  if (busy.value) return
  busy.value = true
  message.value = ''
  error.value = ''
  try {
    if (path) {
      const response = await post('/api/' + path, body)
      if (response.status !== 200) throw new Error(response.message || '提交失败，请重试')
      if (path === 'requests') {
        form.value.reason = ''
        filter.value = '全部'
      }
      message.value = path === 'requests' ? '申请已提交' : '处理结果已保存'
    }
    const response = await get('/api/requests')
    if (response.status !== 200) throw new Error(response.message || '读取失败')
    data.value = response.data
  } catch (e) {
    error.value = e.message
  } finally {
    busy.value = false
  }
}

function decide(r, state) {
  const body = { answer: answers.value[r.id], state }
  if (state === 'approved' && r.kind === 'review') body.newScore = scores.value[r.id]
  if (state === 'approved' && r.kind === 'correction' &&
    !confirm('确认发布 ' + r.correction.student_name + ' 的更正成绩？通过后学生将立即看到新成绩。')) return
  run('requests/' + r.id + '/decision', body)
}

function open() {
  opened.value = true
  tab.value = tabs[0]
  filter.value = '全部'
  dialog.value.showModal()
  run()
}
</script>

<template>
  <button class="entry" aria-haspopup="dialog" @click="open"><Icon name="layers" :size="16"/>业务中心</button>
  <Teleport to="body">
    <dialog ref="dialog" v-focus-loop class="center" aria-label="业务中心" @close="opened=false">
      <header>
        <h2>业务中心</h2>
        <button class="icon-btn" aria-label="关闭" @click="dialog.close()"><Icon name="x" :size="18"/></button>
      </header>
      <nav aria-label="业务分类">
        <button v-for="name in tabs" :key="name" :aria-pressed="tab===name" @click="tab=name">{{ name }}</button>
      </nav>
      <div v-if="opened" :key="tab" class="content">
        <template v-if="tab===tabs[0]">
          <p v-if="busy || message" role="status">{{ busy ? '正在处理…' : message }}</p>
          <p v-if="error" role="alert">{{ error }} <button class="link-btn" @click="run()">重新加载</button></p>
          <section v-if="!admin">
            <h3>发起申请</h3>
            <form class="request" @submit.prevent="run('requests',form)">
              <label>申请事项
                <select v-model="form.kind" :disabled="busy">
                  <option v-for="k in student ? ['review','suspended','enrolled'] : ['publish']" :key="k" :value="k">{{labels[k]}}</option>
                </select>
              </label>
              <label v-if="needsBatch">课程批次
                <select v-model="form.batch" required :disabled="busy || !data.options.length">
                  <option value="">{{data.options.length ? '选择课程批次' : '暂无符合条件的批次'}}</option>
                  <option v-for="b in data.options" :key="b.id" :value="String(b.id)">{{b.semester_id}} · {{b.name}} · {{b.class_name}}</option>
                </select>
              </label>
              <div class="row full">
                <input v-model.trim="form.reason" :disabled="busy" required :minlength="form.kind==='review'?5:1"
                  maxlength="300" aria-label="申请说明" :placeholder="form.kind==='review'?'复核理由（5–300 字）':'申请说明'">
                <button class="btn btn-primary" :disabled="busy || (needsBatch && !form.batch) || form.reason.length < (form.kind==='review'?5:1)">提交</button>
              </div>
            </form>
            <small v-if="!student">审核通过后，请在课程工作台确认发布。</small>
          </section>
          <section>
            <div class="row">
              <h3>{{ student ? '我的申请' : '申请与审批记录' }}</h3>
              <div class="filters">
                <button v-for="name in ['全部','进行中','已结束']" :key="name" :aria-pressed="filter===name" @click="filter=name">
                  {{name}}{{name==='进行中' ? ' '+pending.length : ''}}
                </button>
              </div>
            </div>
            <p v-if="!records.length && !busy && !error" class="empty">暂无{{filter==='全部'?'':filter+'的'}}申请记录</p>
            <article v-for="r in records" :key="r.id">
              <div class="row">
                <strong>{{labels[r.kind]}} · {{r.subject}}</strong>
                <span class="state" :data-state="r.state">{{canDecide(r)?'待我处理':states[r.state]}}</span>
              </div>
              <small v-if="r.batch_ref">批次 #{{r.batch_ref}} · v{{r.revision}}</small>
              <p v-if="r.correction">{{r.correction.semester_id}} · {{r.correction.klass_name}} · {{r.correction.student_name}}（{{r.correction.student_no}}）<br>
                原成绩 {{r.correction.score_before}} <strong v-if="r.correction.new_score!=null">→ 拟更正 {{r.correction.new_score}}</strong>
              </p>
              <details v-if="r.preview">
                <summary>核对送审成绩 · {{r.preview.length}} 人</summary>
                <div class="preview"><p v-for="g in r.preview" :key="g.student_no">{{g.student_no}} · {{g.score??'未录入'}}</p></div>
              </details>
              <p>{{r.applicant}} · {{r.reason}}</p>
              <p v-if="r.answer">处理人 {{r.handler}} · {{r.answer}}</p>
              <div v-if="canDecide(r)" class="row">
                <input v-if="r.kind==='review'" v-model="scores[r.id]" type="number" min="0" max="100" aria-label="拟更正成绩" placeholder="拟更正成绩（0–100）">
                <input v-model.trim="answers[r.id]" aria-label="处理意见" placeholder="填写处理意见" maxlength="300">
                <button class="btn btn-primary" :disabled="busy || !answers[r.id] || (r.kind==='review' && !Number.isInteger(scores[r.id]))" @click="decide(r,'approved')">{{r.kind==='review'?'提交更正审核':r.kind==='correction'?'批准并公布':'通过'}}</button>
                <button class="btn btn-ghost reject" :disabled="busy || !answers[r.id]" @click="decide(r,'rejected')">驳回</button>
              </div>
            </article>
          </section>
        </template>
        <RegistrationPanel v-else-if="tab===tabs[1]"/>
        <InsightsPanel v-else/>
      </div>
    </dialog>
  </Teleport>
</template>
<style scoped>
.entry { display:inline-flex; align-items:center; gap:6px; white-space:nowrap; color:var(--ink); font-size:13px; font-weight:550; border-radius:var(--radius); padding:8px }
.entry:hover { background:var(--primary-100) }
.entry svg { color:var(--signal-ink) }
.center { margin:auto; padding:0; border:1px solid var(--line); width:min(810px,calc(100vw - 32px)); height:min(740px,90dvh); max-width:none; max-height:none; background:var(--surface); color:var(--ink); border-radius:var(--radius-login); font:var(--fs-base)/1.55 var(--font); box-shadow:var(--shadow-pop) }
.center[open] { display:flex; flex-direction:column; overflow:hidden }
.center::backdrop { background:rgb(23 25 22 / 45%) }
header,nav,.content { padding-inline:clamp(16px,4vw,32px) }
header { display:flex; align-items:center; justify-content:space-between; padding-block:20px 12px }
h2 { font-size:22px; letter-spacing:-.03em; margin:0 }
nav { display:flex; gap:clamp(12px,4vw,28px); border-bottom:1px solid var(--line) }
nav button, .filters button, .entry { background:transparent; border:0; cursor:pointer }
nav button { font-size:14px; padding-block:10px; color:var(--muted); font-weight:550; border-bottom:2px solid transparent }
nav button[aria-pressed=true] { color:var(--ink); border-color:var(--signal) }
nav button:hover { color:var(--signal-ink) }
.content { overflow:auto; overscroll-behavior:contain; padding-block:24px; scrollbar-gutter:stable; overflow-wrap:anywhere }
.content :deep(h3) { font-size:var(--fs-section); letter-spacing:-.015em; margin:0 }
.content :deep(article) { padding:16px 0; border-top:1px solid var(--line) }
.content :deep(article:first-of-type) { margin-top:12px }
.content :deep(section + section),.content :deep(* + h3) { margin-top:28px }
.content :deep(strong) { font-weight:600 }
.content :deep(small) { display:block; margin-top:6px; color:var(--muted); font-size:12px }
.content :deep(p) { margin:8px 0; color:var(--ink-2) }
.content :deep([role=status]:not(:empty)),.content :deep([role=alert]) { position:sticky; top:0; z-index:1; padding:10px 12px; border-radius:var(--radius-lg); background:var(--mint-50); color:var(--success-ink); margin:0 0 16px }
.content :deep([role=alert]) { background:var(--rose-50); color:var(--error-ink) }
.content :deep(.row),.content :deep(article form) { display:flex; gap:8px; align-items:center; justify-content:space-between; flex-wrap:wrap }
.content :deep(input),.content :deep(select) { background:var(--surface); color:var(--ink); border:1px solid var(--line-strong); border-radius:var(--radius); font:inherit; font-size:14px; padding:0 12px; height:40px; flex:1 1 160px; min-width:0; max-width:100% }
.content :deep(input:hover),.content :deep(select:hover) { border-color:var(--muted) }
.content :deep(:disabled) { opacity:.55; cursor:not-allowed }
.center :deep(:focus-visible) { outline:2px solid var(--focus); outline-offset:2px }
.request { display:grid; grid-template-columns:minmax(130px,1fr) minmax(0,2fr); gap:12px; margin-top:16px }
.request label { font-size:12px; color:var(--muted); min-width:0 }
.request select { width:100%; display:block; margin-top:4px }
.full { grid-column:1/-1 }
.filters { background:var(--surface-2); display:flex; padding:3px; border-radius:var(--radius-lg) }
.filters button { color:var(--muted); font-size:12px; padding:5px 10px; border-radius:var(--radius) }
.filters button[aria-pressed=true] { background:var(--surface); color:var(--ink); font-weight:600 }
.content :deep(.empty) { padding:32px 12px; text-align:center; color:var(--muted); background:var(--surface-2); border-radius:var(--radius-lg); margin-top:16px }
.state { border-radius:var(--radius); padding:3px 8px; font-size:12px; background:var(--amber-50); color:var(--warning-ink) }
.state:is([data-state=approved],[data-state=completed]) { background:var(--mint-50); color:var(--success-ink) }
.state[data-state=rejected] { background:var(--rose-50); color:var(--error-ink) }
.reject { color:var(--error-ink) }
summary { color:var(--signal-ink); cursor:pointer }
.preview { max-height:200px; overflow:auto; display:grid; grid-template-columns:repeat(auto-fit,minmax(135px,1fr)); font-variant-numeric:tabular-nums }
@media(max-width:600px) {
  .entry { padding:6px 2px }
  .entry svg { display:none }
  .center { width:calc(100vw - 16px); height:94dvh }
  .request { grid-template-columns:1fr }
  .content { scrollbar-gutter:auto }
  nav { justify-content:space-between; gap:4px }
  nav button { font-size:13px }
}
</style>

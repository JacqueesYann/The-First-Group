<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { store } from '../services/store.js'
import { get, post } from '../services/http.js'
import { actionable, comparison, examSummary, queue, stage, suggestion } from '../services/support.js'

const student = store.session.role === 'student'
const data = ref(null)
const loading = ref(false), saving = ref(false), error = ref(''), message = ref('')
const query = ref(''), filter = ref('all'), selected = ref('')
const notes = reactive({}), results = reactive({})
const steps = {plan:'待制定方案', reply:'待学生反馈', close:'待教师结案', closed:'已结案'}
const actions = {plan:'制定方案', reply:'提交反馈', close:'记录结果并结案'}
const kinds = {makeup:'补考', retake:'重修'}
const levels = {high:'高', medium:'中', low:'低'}
const cases = computed(() => data.value?.cases ?? [])
const mine = computed(() => cases.value.filter(r => actionable(r, student)).length)
const rows = computed(() => queue(cases.value, student, filter.value, query.value))
const summary = computed(() => examSummary(rows.value))
const busy = computed(() => loading.value || saving.value)
const examKey = (r,kind) => r.gid + ':' + kind
const noteKey = r => r.gid + ':' + stage(r)
const exam = (r,kind) => r.exams.find(e => e.kind === kind)

async function refresh() {
  loading.value = true
  error.value = ''
  try {
    const res = await get('/api/insights')
    if (res.status === 200 && res.data) data.value = res.data
    else error.value = res.message || '暂时无法读取帮扶记录'
  } finally { loading.value = false }
}
onMounted(refresh)

async function submit(path, body, success, clear) {
  if (busy.value || error.value) return
  saving.value = true
  message.value = ''
  try {
    const res = await post(path,body)
    if (res.status === 200) {
      clear?.()
      message.value = success
    } else {
      message.value = res.message || '提交失败，请刷新核对'
    }
    if ([200,400,404,409].includes(res.status) || !res.status) await refresh()
  } finally { saving.value = false }
}
function follow(r) {
  const key = noteKey(r), note = notes[key]?.trim()
  if (!note || !actionable(r, student)) return
  if (stage(r)==='close' && !confirm('确认结案？提交后将无法修改本次跟进结果。')) return
  submit('/api/insights/'+r.gid,{action:stage(r),note},actions[stage(r)]+'已保存',()=>delete notes[key])
}
function register(r,kind) {
  if (!confirm('确认报名「'+r.name+'」'+kinds[kind]+'？报名后无法在此取消。')) return
  submit('/api/registration/'+r.bid,{op:kind},kinds[kind]+'报名成功')
}
function record(r,kind) {
  const key = examKey(r,kind), value = results[key]
  if (!Number.isInteger(value) || value < 0 || value > 100) return
  if (!confirm('确认登记 '+r.student_name+' 的'+kinds[kind]+'成绩 '+value+' 分？只能登记一次，原成绩保留。')) return
  submit('/api/registration/'+r.bid,{op:'result',value:String(value),kind,no:r.student_no},
    kinds[kind]+'成绩已登记',()=>delete results[key])
}
</script>

<template>
<div class="support" :aria-busy="busy">
  <div class="heading">
    <h3>学业预警与帮扶</h3>
    <button class="plain" :disabled="busy" @click="message='';refresh()">刷新记录</button>
  </div>
  <p v-if="error" role="alert">{{ error }}，请刷新重试。</p>
  <p role="status" v-if="busy || message">{{ saving ? '正在提交…' : loading ? '正在读取…' : message }}</p>
  <template v-if="data && !error">
    <details class="overview">
      <summary>{{ student ? '我的学期趋势' : '教学分析' }} · {{ data.terms.length }} 个学期
        <span v-if="data.terms.length">最近均分 {{ data.terms[0].mean_score }}</span>
      </summary>
      <p>只统计{{student?'本人':'本人任课范围内'}}已公布的非空成绩，低于 60 分提示跟进。</p>
      <div v-for="t in data.terms" :key="t.semester_id" class="trend">
        <strong>{{ t.semester_id }}</strong>
        <meter :value="t.mean_score" max="100" :aria-label="t.semester_id+'平均分'"/>
        <span>均分 {{ t.mean_score }} · {{ t.failed }} / {{ t.total }} 未及格</span>
      </div>
    </details>
    <p v-for="a in data.anomalies" :key="[a.semester_id,a.name,a.class_name].join('/')" class="alert">
      请复核 · {{a.semester_id}} {{a.name}} {{a.class_name}}（{{a.total}} 人） · {{a.reason}}
    </p>
    <p v-if="!cases.length" class="empty">{{data.terms.length ? '暂无需要跟进的记录' : '暂无已公布成绩'}}</p>
    <template v-else>
      <div class="tools">
        <input type="search" v-model="query" aria-label="搜索帮扶记录" :placeholder="student?'课程、学期':'姓名、学号、班级或课程'">
        <select v-model="filter" aria-label="帮扶状态">
          <option value="all">全部记录 · {{cases.length}}</option>
          <option value="mine">待我处理 · {{mine}}</option>
          <option value="pending">复测待录入</option>
          <option value="results">已有复测结果</option>
          <option v-for="(label,key) in steps" :key="key" :value="key">{{label}}</option>
        </select>
      </div>
      <p class="hint">显示 {{rows.length}} / {{cases.length}} 条 · 同状态按风险分从高到低排列</p>
      <div v-if="summary.completed || summary.pending" class="totals" aria-label="当前列表复测统计">
        <strong>复测</strong>
        <span v-if="summary.completed">达标 {{summary.passed}} / {{summary.completed}} 人次</span>
        <span v-if="summary.completed">平均变化 {{summary.meanChange>0?'+':''}}{{summary.meanChange}} 分</span>
        <span v-if="summary.pending">待录入 {{summary.pending}} 人次</span>
        <small>按筛选结果汇总。补考、重修分别计次，未录入的成绩不参与计算。</small>
      </div>
      <div v-if="!rows.length" class="empty">
        没有匹配的记录
        <button class="plain" @click="filter='all';query=''">清除筛选</button>
      </div>
      <article v-for="r in rows" :key="r.gid" :data-case="r.gid">
        <button class="case-head" :aria-expanded="selected===r.gid"
          @click="selected=selected===r.gid?'':r.gid">
          <span class="points">{{r.score}}<small>分</small></span>
          <span class="identity">
            <strong>{{student ? r.name : r.student_name+' · '+r.name}}</strong>
            <small>{{student?r.code:r.student_no}} · {{r.class_name}} · {{r.semester_id}}</small>
          </span>
          <span class="status" :class="{due:actionable(r,student),done:r.outcome}">{{steps[stage(r)]}}</span>
          <span aria-hidden="true" class="chevron">⌄</span>
        </button>
        <div v-if="selected===r.gid" class="detail">
          <div class="evidence">
            <strong>{{levels[r.assessment.level]}}风险 · {{r.assessment.risk}} / 100</strong>
            <span>未及格 {{r.assessment.failed}} / {{r.assessment.total}} 门次</span>
            <span v-if="r.assessment.termCount>1">均分趋势 {{r.assessment.trendSlope>0?'+':''}}{{r.assessment.trendSlope}} 分 / 学期</span>
            <span v-else>仅 1 个学期，暂不判断趋势</span>
          </div>
          <details class="explain">
            <summary>查看依据与{{student?'学习':'跟进'}}建议</summary>
            <p>{{suggestion(r)}}</p>
            <small>按{{student?'本人':'当前教师可见'}}的 {{r.assessment.termCount}} 个已公布学期计算，学期均分的平均值为 {{r.assessment.average}}。风险分综合低于 75 的均分差、不及格比例和下降斜率，仅供参考，不影响成绩。</small>
          </details>
          <div class="history" v-if="r.plan_text">
            <p><b>帮扶方案</b>{{r.plan_text}}</p>
            <p v-if="r.feedback"><b>学生反馈</b>{{r.feedback}}</p>
            <p v-if="r.outcome"><b>已结案</b>{{r.outcome}}</p>
          </div>
          <div v-if="r.exams.length || (student && r.score<60)" class="exam">
            <strong>补考与重修</strong>
            <small>按报名时成绩比较，保留课程原分。</small>
            <div class="attempt" :class="{join:student && !exam(r,kind)}" v-for="(label,kind) in kinds" :key="kind">
              <template v-if="exam(r,kind)">
                <span>{{label}} · {{comparison(exam(r,kind))}}</span>
                <form v-if="!student && exam(r,kind).result_score == null" @submit.prevent="record(r,kind)">
                  <input v-model.number="results[examKey(r,kind)]" :aria-label="label+'分数'" placeholder="0–100" type="number" required min="0" max="100">
                  <button :disabled="busy">登记{{label}}成绩</button>
                </form>
              </template>
              <button v-else-if="student && r.score<60" class="plain" :disabled="busy" @click="register(r,kind)">报名{{label}}</button>
            </div>
          </div>
          <form v-if="actionable(r,student)" class="edit" @submit.prevent="follow(r)">
            <textarea v-model="notes[noteKey(r)]" rows="3" required maxlength="300" :aria-label="actions[stage(r)]+'内容'"
              :placeholder="student?'写下完成情况和仍有困难的地方':r.feedback?'记录跟进结果和后续安排':'填写学习目标、练习内容和反馈时间'"></textarea>
            <div class="heading">
              <button v-if="stage(r)==='plan'" type="button" class="plain" :disabled="busy || !!notes[noteKey(r)]?.trim()"
                @click="notes[noteKey(r)]=suggestion(r)">填入建议草稿</button>
              <small v-else>{{notes[noteKey(r)]?.length||0}} / 300</small>
              <button :disabled="busy || !notes[noteKey(r)]?.trim()">{{actions[stage(r)]}}</button>
            </div>
          </form>
        </div>
      </article>
    </template>
  </template>
</div>
</template>

<style scoped>
.support{color:var(--ink);font-size:14px;line-height:1.55;min-width:0}
.heading,.tools,.trend,.attempt,.attempt form,.evidence{display:flex;align-items:center;gap:8px;flex-wrap:wrap}
.heading,.attempt{justify-content:space-between}
h3{font-size:18px;font-weight:650;margin:0}
.support button,.support input,.support select,.support textarea{font:inherit;padding:8px 12px;border-radius:10px;border:1px solid var(--line-strong);margin:0;max-width:100%;min-width:0}
.support button{background:var(--graphite);border-color:transparent;color:white;cursor:pointer;font-weight:550}
.support button:disabled{opacity:.5;cursor:default}
.support button:not(:disabled):hover{background:var(--primary-600)}
.support button.plain{color:var(--ink);background:var(--surface);border-color:var(--line)}
.support button.plain:hover:not(:disabled),.support button.case-head:hover:not(:disabled){background:var(--surface-2)}
.support :focus-visible{outline:2px solid var(--focus);outline-offset:2px}
.support p{margin:8px 0}
.support small,.hint,.support [role=status]{font-size:12px;color:var(--muted)}
[role=alert],.alert{color:var(--error-ink)}
.overview{background:var(--surface-2);border-radius:10px;padding:12px 16px;margin:16px 0}
summary{cursor:pointer;font-weight:550}
summary span{float:right}
.trend{margin-top:8px}
meter{flex:1;min-width:48px}
.tools input{flex:1 1 180px}
.tools select{background:white;color:inherit}
.empty{padding:24px 0;text-align:center}
.support article{border-top:1px solid var(--line);padding:0;overflow-wrap:anywhere}
.support button.case-head{width:100%;margin:0;border:0;display:grid;grid-template-columns:48px 1fr auto 16px;gap:12px;align-items:center;text-align:left;color:var(--ink);background:transparent;padding:16px 4px}
.identity{min-width:0}
.identity small,.identity strong{display:block}
.identity small{margin-top:4px;font-weight:400}
.points{white-space:nowrap;font-size:21px;font-weight:600;font-variant-numeric:tabular-nums}
.points small{margin-left:4px}
.chevron{font-size:18px;line-height:1}
[aria-expanded=true] .chevron{transform:rotate(180deg)}
.status{font-size:12px;padding:4px 8px;border-radius:6px;background:var(--surface-2);color:var(--ink-2);justify-self:start}
.status.due{background:var(--signal-soft);color:var(--signal-ink)}
.status.done{background:var(--mint-50);color:var(--success-ink)}
.support button.case-head[aria-expanded=true]{background:var(--surface-2)}
.detail{padding:12px 4px 16px}
.totals{display:flex;gap:4px 12px;align-items:baseline;flex-wrap:wrap;margin:12px 0;font-size:13px}
.totals small{flex-basis:100%}
.attempt.join{display:inline-flex;margin-right:8px}
.exam>small{display:block}
.evidence,.explain,.exam{font-size:13px}
.evidence{gap:4px 16px;font-variant-numeric:tabular-nums}
.explain{margin-top:8px;color:var(--ink-2)}
.history,.exam{margin-top:16px;padding:12px 16px;background:var(--surface-2);border-radius:10px}
.history p{white-space:pre-wrap}
.history b,.exam strong{margin-right:12px}
.attempt:not(:empty){margin-top:8px}
.attempt input{width:88px}
.edit textarea{width:100%;resize:vertical;margin:12px 0 8px;display:block}
@media(max-width:540px){
 .support button.case-head{grid-template-columns:50px 1fr 16px;gap:8px;padding:12px 0}
 .status{grid-area:2/2}
 .chevron{grid-area:1/3}
 .tools input,.tools select{width:100%;flex-basis:100%}
 .overview{padding:12px}
 summary span{float:none;display:block;margin-top:4px}
 .heading,.exam{font-size:13px}
 .support button{padding:8px}
 .exam small{display:block}
 .attempt input{width:76px}
}
</style>

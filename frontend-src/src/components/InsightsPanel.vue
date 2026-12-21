<script setup>
import {onMounted,ref} from 'vue'
import {store} from '../services/store.js'
import {get,post} from '../services/http.js'
const student=store.session.role==='student'
const data=ref({}),msg=ref(''),busy=ref(false)
async function refresh(){
  const res=await get('/api/insights')
  if(res.status===200)data.value=res.data
  else msg.value=res.message
}
onMounted(refresh)
async function submit(r){
  if(busy.value)return
  busy.value=true
  try{
    const action=student?'reply':r.feedback?'close':'plan'
    const res=await post('/api/insights/'+r.gid,{action,note:r.note})
    msg.value=res.status===200?'已保存':res.message
    if(res.status===200)await refresh()
  }finally{busy.value=false}
}
</script>
<template>
<h3>{{student?'我的学期趋势':'教学分析'}}</h3>
<small>按已公布的课程批次计算算术平均分，低于 60 分提示跟进。</small>
<p v-if="!data.terms?.length">暂无已公布成绩</p>
<div v-for="t in data.terms" :key="t.semester_id" class="trend">
<strong>{{t.semester_id}}</strong>
<meter :value="t.mean_score" max="100" :aria-label="t.semester_id+'平均分'"/>
均分 {{t.mean_score}} · {{t.failed}} / {{t.total}} 未及格
</div>
<p v-for="a in data.anomalies">请复核 · {{a.semester_id}} {{a.name}} {{a.class_name}}（{{a.total}} 人） · {{a.reason}}</p>
<h3>学业预警与帮扶</h3>
<p role="status">{{msg}}</p>
<p v-if="!data.cases?.length">暂无跟进记录</p>
<article v-for="r in data.cases" :key="r.gid">
<strong>{{r.semester_id}} · {{r.name}} · {{r.student_no}} · {{r.score}} 分</strong>
<p v-if="r.plan_text">帮扶方案 · {{r.plan_text}}</p>
<p v-if="r.feedback">学生反馈 · {{r.feedback}}</p>
<p v-if="r.outcome">已结案 · {{r.outcome}}</p>
<form v-else-if="student ? r.plan_text&&!r.feedback : !r.plan_text||r.feedback" @submit.prevent="submit(r)">
<input required maxlength="300" v-model.trim="r.note" placeholder="填写跟进内容">
<button :disabled="busy">{{student?'提交反馈':r.feedback?'记录结果并结案':'制定方案'}}</button>
</form>
</article>
</template>
<style scoped>
.trend{display:flex;align-items:center;flex-wrap:wrap;gap:12px;margin:12px 0}
meter{flex:1;min-width:80px;height:18px}
article{overflow-wrap:anywhere}
</style>

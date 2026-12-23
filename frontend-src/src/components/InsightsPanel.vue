<script setup>
import {onMounted,ref} from 'vue'
import {store} from '../services/store.js'
import {get,post} from '../services/http.js'
const student=store.session.role==='student'
const data=ref({}),msg=ref(''),busy=ref(false)
const loading=ref(true),error=ref('')
async function refresh(){
  loading.value=true
  error.value=''
  try {
    const res=await get('/api/insights')
    if(res.status!==200) throw new Error(res.message || '无法读取分析数据')
    data.value=res.data
  } catch(e) {
    error.value=e.message
  } finally {
    loading.value=false
  }
}
onMounted(refresh)
async function submit(r){
  if(busy.value)return
  busy.value=true
  try{
    const action=student?'reply':r.feedback?'close':'plan'
    const res=await post('/api/insights/'+r.gid,{action,note:r.note})
    if(res.status!==200) throw new Error(res.message || '保存失败')
    msg.value='已保存'
    await refresh()
  }catch(e){error.value=e.message}finally{busy.value=false}
}
</script>
<template>
<p v-if="loading" role="status">正在读取分析数据…</p>
<p v-else-if="error" role="alert">{{error}} <button class="link-btn" @click="refresh">重试</button></p>
<template v-if="data.terms">
<h3>{{student?'我的学期趋势':'教学分析'}}</h3>
<small>按已公布的课程批次计算算术平均分，低于 60 分提示跟进。</small>
<p v-if="!data.terms?.length">暂无已公布成绩</p>
<div v-for="t in data.terms" :key="t.semester_id" class="trend">
<strong>{{t.semester_id}}</strong>
<div class="track" aria-hidden="true"><span :style="{width:t.mean_score+'%'}" /></div>
均分 {{t.mean_score}} · {{t.failed}} / {{t.total}} 未及格
</div>
<p v-for="a in data.anomalies">请复核 · {{a.semester_id}} {{a.name}} {{a.class_name}}（{{a.total}} 人） · {{a.reason}}</p>
<section v-if="!student && data.comparisons">
  <h3>平行班成绩对比</h3>
  <small>同课程、同学期的已公布批次，每批至少 5 人。参照均分按其他班学生人数加权，原始均分相差至少 15 分时提示复核。</small>
  <p v-if="!data.comparisons.length">暂无符合条件的平行班。</p>
  <article v-for="item in data.comparisons" :key="item.batch_ref">
    <strong>{{item.code}} · {{item.class_name}} · {{item.semester_id}}</strong>
    <p>本班 {{item.total}} 人均分 {{item.mean}} · 其他班 {{item.peers}} 人均分 {{item.reference}}</p>
    <strong :class="{alert:item.flagged}">{{item.flagged?'建议复核':'正常范围'}} · 差值 {{item.difference>0?'+':''}}{{item.difference}} 分</strong>
    <p v-if="item.flagged">请核对试卷难度、评分口径和导入批次。</p>
  </article>
</section>
<h3>学业预警与帮扶</h3>
<p role="status">{{msg}}</p>
<p v-if="!data.cases?.length">暂无跟进记录</p>
<article v-for="r in data.cases" :key="r.gid">
<strong>{{r.semester_id}} · {{r.name}} · {{r.student_no}} · {{r.score}} 分</strong>
<p v-if="r.plan_text">帮扶方案 · {{r.plan_text}}</p>
<p v-if="r.feedback">学生反馈 · {{r.feedback}}</p>
<p v-if="r.outcome">已结案 · {{r.outcome}}</p>
<form v-else-if="student ? r.plan_text&&!r.feedback : !r.plan_text||r.feedback" @submit.prevent="submit(r)">
<input :aria-label="r.name+'跟进内容'" required maxlength="300" v-model.trim="r.note" placeholder="填写跟进内容">
<button class="btn btn-primary" :disabled="busy || loading">{{student?'提交反馈':r.feedback?'记录结果并结案':'制定方案'}}</button>
</form>
</article>
</template>
</template>
<style scoped>
.trend{display:flex;align-items:center;flex-wrap:wrap;gap:12px;margin:12px 0}
.track{flex:1;min-width:60px;height:6px;background:var(--surface-2);border-radius:var(--radius)}
.track span{display:block;height:100%;background:var(--graphite);border-radius:inherit}
.trend:first-of-type .track span{background:var(--signal)}
article{overflow-wrap:anywhere}
.alert{color:var(--warning-ink)}
</style>

<script setup>
import RegistrationPanel from './RegistrationPanel.vue'
import InsightsPanel from './InsightsPanel.vue'
const opened=ref(false), tab=ref('申请审批')
import {ref} from 'vue'
import {store} from '../services/store.js'
import {get,post} from '../services/http.js'
const dialog=ref()
const student=store.session?.role==='student'
const data=ref({records:[],options:[]}), busy=ref(false), message=ref('')
const form=ref({kind:student?'review':'publish',batch:'',reason:''})
const answers=ref({})
const labels={review:'成绩复核',publish:'发布审核',suspended:'休学',enrolled:'复学'}
const states={pending:'处理中',approved:'已通过',rejected:'已驳回'}
async function run(path,body) {
  if (busy.value) return
  busy.value=true
  message.value=''
  try {
    if(path){
      const res=await post('/api/'+path,body)
      if(res.status!==200){message.value=res.message;return}
      form.value.reason=''
      message.value='已保存，返回原页面后请刷新数据'
    }
    const res=await get('/api/requests')
    if(res.status===200)data.value=res.data
    else message.value=res.message
  } finally {busy.value=false}
}
function decide(r,state){
  if(state==='approved' && r.kind==='review' && !confirm('将撤回整批公布，修正后需重新发布。确认继续？'))return
  run('requests/'+r.id+'/decision',{answer:answers.value[r.id],state})
}
</script>
<template>
<button class="entry" @click="opened=true;dialog.showModal();run()">业务中心</button>
<dialog ref="dialog" class="center" aria-label="业务中心" @close="opened=false">
<header><strong>业务中心</strong><button @click="dialog.close()">关闭</button></header>
<nav aria-label="业务分类"><button v-for="name in ['申请审批','选课与考试','分析与帮扶']" :key="name" :aria-pressed="tab===name" @click="tab=name">{{name}}</button></nav>
<template v-if="tab==='申请审批'">
<p role="status">{{message}}</p>
<section>
<h3>发起申请</h3>
<form @submit.prevent="run('requests',form)">
<select v-model="form.kind" aria-label="申请事项">
<option v-for="k in student?['review','suspended','enrolled']:['publish']" :key="k" :value="k">{{labels[k]}}</option>
</select>
<select v-if="['review','publish'].includes(form.kind)" v-model="form.batch" required aria-label="课程批次">
<option value="">选择课程批次</option>
<option v-for="b in data.options" :key="b.id" :value="String(b.id)">{{b.semester_id}} · {{b.name}} · {{b.class_name}}</option>
</select>
<input v-model.trim="form.reason" required maxlength="300" placeholder="申请说明">
<button :disabled="busy">提交</button>
</form>
<small v-if="!student">发布审核通过后由任课教师在工作台确认发布。</small>
</section>
<section>
<h3>申请与审批记录</h3>
<p v-if="!data.records.length">暂无记录</p>
<article v-for="r in data.records" :key="r.id">
<strong>{{labels[r.kind]}} · {{r.subject}} {{r.batch_ref?'#'+r.batch_ref:''}}</strong> · {{states[r.state]}}
<details v-if="r.preview"><summary>核对送审版本 {{r.revision}} · {{r.preview.length}} 条成绩</summary>
<p v-for="g in r.preview" :key="g.student_no">{{g.student_no}} · {{g.score??'未录入'}}</p></details>
<p>{{r.applicant}} · {{r.reason}}</p>
<p v-if="r.answer">处理人 {{r.handler}} · {{r.answer}}</p>
<div v-if="r.state==='pending' && r.applicant!==store.session.username && (r.kind==='review'?r.handler===store.session.username:data.admin)">
<input v-model.trim="answers[r.id]" placeholder="填写处理意见" maxlength="300">
<button :disabled="busy" @click="decide(r,'approved')">通过</button>
<button :disabled="busy" @click="decide(r,'rejected')">驳回</button>
</div>
</article>
</section>
</template>
<section v-if="opened && tab==='选课与考试'"><RegistrationPanel /></section>
<section class="support-panel" v-if="opened && tab==='分析与帮扶'"><InsightsPanel /></section>
</dialog>
</template>
<style scoped>
.center :deep(section:not(.support-panel) button),.center :deep(section:not(.support-panel) input){padding:7px 10px;margin:4px;border-radius:8px;border:1px solid #ddd;max-width:100%}
.center :deep(section:not(.support-panel) button){background:#263d36;color:white;cursor:pointer}
.center :deep(section:not(.support-panel) article){padding:10px 0;border-top:1px solid #ddd}
.entry{font-size:13px;white-space:nowrap;color:inherit}
.center{margin:auto;width:min(720px,95vw);max-height:85vh;border:0;border-radius:18px;padding:24px;background:#faf9f6;color:#252a28;overflow:auto;font-size:14px;line-height:1.7;text-align:left;white-space:normal}
.center::backdrop{background:#17191666}
header,form,article div{display:flex;align-items:center;gap:8px;flex-wrap:wrap}
header{justify-content:space-between;font-size:20px}
section{background:white;padding:16px;margin-top:14px;border:1px solid #deded8;border-radius:12px}
article{border-top:1px solid #eee;padding:12px 0;overflow-wrap:anywhere}
h3{margin:0 0 10px;font-size:16px}
button,input,select{font:inherit;cursor:pointer}
.center button,input,select{border:1px solid #ddd;padding:7px 10px;border-radius:8px;max-width:100%;background:white;color:inherit}
.center button{background:#263d36;color:white}
.center button:disabled{opacity:.5}
input{flex:1;min-width:125px}
p{margin:6px 0}
[role=status]{color:#99431c}
nav{display:flex;gap:8px;flex-wrap:wrap;margin:16px 0}
.center nav button[aria-pressed=false]{background:white;color:#263d36}
@media(max-width:520px){.center{padding:14px}.center nav button{padding:6px;font-size:13px}}
</style>

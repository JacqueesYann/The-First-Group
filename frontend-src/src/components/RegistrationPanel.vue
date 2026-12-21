<script setup>
import {ref,onMounted} from 'vue'
import {get,post} from '../services/http.js'
import {store} from '../services/store.js'
const student=store.session.role==='student'
const rows=ref({}),busy=ref(false),msg=ref('')
async function load(){
  const res=await get('/api/registration')
  if(res.status===200) rows.value=res.data
  else msg.value=res.message
}
onMounted(load)
async function save(r,op){
  if(busy.value)return
  busy.value=true
  try{
    const res=await post('/api/registration/'+r.bid,{op,value:r.input,kind:r.kind,no:r.student_no})
    msg.value=res.status===200?'已更新':res.message
    await load()
  }finally{busy.value=false}
}
</script>
<template>
<h3>选课与退课</h3>
<p role="status">{{msg}}</p>
<small v-if="!student">设置总名额，填 0 停止选课。仅对本班在读学生开放。</small>
<p v-if="!rows.courses?.length">暂无开放课程</p>
<article v-for="r in rows.courses" :key="r.bid">
{{r.semester_id}} · {{r.name}} · {{r.class_name}} · {{r.used_count}} / {{r.capacity||'未开放'}}
<template v-if="student">
<button v-if="!r.joined_count" @click="save(r,'join')">选课</button>
<button v-else-if="r.removable" @click="save(r,'drop')">退课</button>
<span v-else>已加入</span>
</template>
<template v-else>
<input type="number" min="0" max="9999" placeholder="总名额" v-model="r.input">
<button @click="save(r,'capacity')">设置名额</button>
</template>
</article>
<h3>补考与重修</h3>
<p>单独记录报名和结果，保留原成绩。</p>
<article v-if="student" v-for="r in rows.failures" :key="r.bid">
{{r.semester_id}} · {{r.name}} · {{r.score}} 分
<button @click="save(r,'makeup')">报名补考</button>
<button @click="save(r,'retake')">报名重修</button>
</article>
<article v-for="r in rows.exams" :key="r.bid+r.student_no+r.kind">
{{r.name}} · {{r.student_no}} · {{r.kind==='makeup'?'补考':'重修'}} · 原分 {{r.original_score}} · {{r.result_score??'待录入'}}
<template v-if="!student && r.result_score==null">
<input type="number" min="0" max="100" placeholder="分数" v-model="r.input">
<button @click="save(r,'result')">提交结果</button>
</template>
</article>
</template>

<script setup>
import { ref, onMounted } from 'vue'
import { get, post } from '../services/http.js'
import { store } from '../services/store.js'

const student = store.session.role === 'student'
const rows = ref({ courses: [], exams: [], failures: [] })
const busy = ref(false)
const message = ref('')
const error = ref('')
const examTypes = { makeup: '补考', retake: '重修' }

function registered(id, kind) {
  return rows.value.exams.some(exam => exam.bid === id && exam.kind === kind)
}

async function load(row, op) {
  if (busy.value) return
  busy.value = true
  error.value = ''
  message.value = ''
  try {
    if (row) {
      if (op === 'drop' && !confirm('确认退出「' + row.name + '」？')) return
      const result = await post('/api/registration/' + row.bid, {
        op, value: row.input, kind: row.kind, no: row.student_no
      })
      if (result.status !== 200) throw new Error(result.message || '操作失败')
      message.value = row.name + ' · 已更新'
    }
    const result = await get('/api/registration')
    if (result.status !== 200) throw new Error(result.message || '读取失败')
    rows.value = result.data
  } catch (e) {
    error.value = e.message
  } finally {
    busy.value = false
  }
}
onMounted(() => load())
</script>

<template>
  <p v-if="busy || message" role="status">{{busy ? '正在处理…' : message}}</p>
  <p v-if="error" role="alert">{{error}} <button class="link-btn" @click="load()">重新加载</button></p>
  <section>
    <h3>{{student ? '选课与退课' : '课程名额'}}</h3>
    <small v-if="!student">名额包含现有学生。填 0 停止选课，仅对本班在读学生开放。</small>
    <p class="empty" v-if="!rows.courses.length && !busy && !error">暂无可选课程</p>
    <article class="row" v-for="r in rows.courses" :key="r.bid">
      <div>
        <strong>{{r.name}} · {{r.class_name}}</strong>
        <small>{{r.semester_id}} · 已加入 {{r.used_count}} 人 · {{r.capacity ? '总名额 '+r.capacity : '未开放'}}</small>
      </div>
      <template v-if="student">
        <button v-if="!r.joined_count" class="btn btn-primary" :disabled="busy || r.used_count>=r.capacity" @click="load(r,'join')">{{r.used_count>=r.capacity?'已满员':'选课'}}</button>
        <button v-else-if="r.removable" class="btn btn-ghost" :disabled="busy" @click="load(r,'drop')">退课</button>
        <span v-else>已加入</span>
      </template>
      <form v-else @submit.prevent="load(r,'capacity')">
        <input required type="number" min="0" max="9999" placeholder="总名额" :aria-label="r.name+r.class_name+'总名额'" v-model="r.input">
        <button class="btn btn-primary" :disabled="busy">设置名额</button>
      </form>
    </article>
  </section>
  <section>
    <h3>补考与重修</h3>
    <small>单独记录报名和结果，保留原成绩。</small>
    <p v-if="!busy && !error && !rows.exams.length && (!student || !rows.failures.length)" class="empty">暂无补考或重修记录</p>
    <template v-if="student">
      <article v-for="r in rows.failures" :key="r.bid" class="row">
        <div><strong>{{r.name}} · {{r.score}} 分</strong><small>{{r.semester_id}}</small></div>
        <div class="row">
          <button v-for="(name,kind) in examTypes" :key="kind" class="btn btn-ghost"
            :disabled="busy || registered(r.bid,kind)" @click="load(r,kind)">{{registered(r.bid,kind)?'已报名':'报名'}}{{name}}</button>
        </div>
      </article>
    </template>
    <article v-for="r in rows.exams" :key="r.bid+r.student_no+r.kind" class="row">
      <div><strong>{{r.name}} · {{examTypes[r.kind]}}</strong>
        <small>{{r.student_no}} · 原分 {{r.original_score}} · {{r.result_score == null ? '待录入' : '结果 '+r.result_score+' 分'}}</small>
      </div>
      <form v-if="!student && r.result_score==null" @submit.prevent="load(r,'result')">
        <input required type="number" min="0" max="100" :aria-label="r.student_no+examTypes[r.kind]+'分数'" placeholder="分数" v-model="r.input">
        <button class="btn btn-primary" :disabled="busy">提交结果</button>
      </form>
    </article>
  </section>
</template>

<style scoped>
form { max-width:100% }
form input[type=number] { flex:1 1 90px; width:104px }
</style>

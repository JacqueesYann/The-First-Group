<script setup>
import BrandMark from '../components/BrandMark.vue'
import { computed } from 'vue'
import Icon from '../components/Icon.vue'
import { go } from '../services/router.js'
import { logoutSession, store } from '../services/store.js'

const props = defineProps({ state: { type: Object, default: null }, query: { type: Object, default: () => ({}) } })

const PAGE_LABEL = {
  workspace: '课程工作台', classes: '班级与学生', courses: '我的课程',
  'teacher-home': '教师首页', 'my-grades': '我的成绩',
}

const roleLine = computed(() => {
  if (!store.session) return '未登录'
  return store.session.role !== 'student' ? `教师 · ${store.session.displayName}` : `学生 · ${store.session.displayName}`
})

const target = computed(() => PAGE_LABEL[props.query.from] || '受保护页面')

function home() {
  if (!store.session) return 'login'
  return store.session.role !== 'student' ? 'teacher-home' : 'my-grades'
}

async function logout() {
  await logoutSession()
  go('login')
}
</script>

<template>
  <main class="denied-wrap">
    <section class="denied-card">
      <div class="brand" style="justify-content: center; width: auto; margin-bottom: 22px">
        <BrandMark />学绩台
      </div>
      <span class="kpi-icon tone-amber"><Icon name="shield" :size="28" /></span>
      <h1>无法访问该页面</h1>
      <p>
        当前账号没有访问「{{ target }}」的权限，或者该资源不存在。<br>
        为避免泄露信息，系统对这两种情况给出同一个中性结果：不提示资源是否存在，也不显示任何业务数据。
      </p>
      <div class="denied-meta">
        <div>当前身份：{{ roleLine }}</div>
        <div>请求路径：{{ target }}</div>
        <div>状态编号：{{ state?.id || 'S03-越权与资源不存在-统一拒绝' }}</div>
      </div>
      <div class="denied-actions">
        <button class="btn btn-primary" type="button" @click="go(home())"><Icon name="home" :size="16" />返回安全入口</button>
        <button class="btn btn-ghost" type="button" @click="logout"><Icon name="logout" :size="16" />重新登录</button>
      </div>
    </section>
  </main>
</template>

<script setup>
import BrandMark from './BrandMark.vue'
import { computed } from 'vue'
import Icon from './Icon.vue'
import NotificationPanel from './NotificationPanel.vue'
import { selectTeacherSemester } from '../services/remote.js'
import { go } from '../services/router.js'
import { logoutSession, courses, notify, store } from '../services/store.js'

const props = defineProps({
  role: { type: String, default: 'teacher' }, // teacher | student
  nav: { type: String, default: 'home' },     // home | classes | courses | workspace
  course: { type: String, default: '' },
  beforeNavigate: { type: Function, default: null },
})

const isStudent = computed(() => props.role === 'student')
const teacherName = computed(() => store.session?.displayName || '王建国')
const studentName = computed(() => store.session?.displayName || '李明')
const studentNo = computed(() => store.session?.username || '20230101')

const NAV = [
  { id: 'home', page: 'teacher-home', label: '首页', icon: 'home' },
  { id: 'classes', page: 'classes', label: '班级与学生', icon: 'users' },
  { id: 'courses', page: 'courses', label: '我的课程', icon: 'book' },
]

function navigate(page, query) {
  if (props.beforeNavigate && !props.beforeNavigate()) return
  go(page, query)
}

function changeSemester(event) {
  if (props.beforeNavigate && !props.beforeNavigate()) {
    event.target.value = store.teacherSemester
    return
  }
  selectTeacherSemester(event.target.value)
}

async function logout() {
  if (props.beforeNavigate && !props.beforeNavigate()) return
  await logoutSession()
  go('login')
}

function demoSelfCheck() {
  notify('顶栏全局搜索是原型演示入口；班级名单与成绩表内的搜索可实际过滤。', 'info')
}
</script>

<template>
  <div class="app" :class="{ 'no-side': isStudent, 'student-shell': isStudent, 'workspace-shell': nav === 'workspace' }">
    <header class="topbar">
      <a
        class="brand"
        href="#"
        @click.prevent="navigate(isStudent ? 'my-grades' : 'teacher-home')"
      >
        <BrandMark />学绩台
      </a>

      <label v-if="store.mode === 'mock'" class="top-search">
        <Icon name="search" :size="16" />
        <input
          type="search"
          :placeholder="isStudent ? '搜索课程名称' : '搜索课程、班级或学生'"
          aria-label="全局搜索（原型演示）"
          @keyup.enter="demoSelfCheck"
          @search="demoSelfCheck"
        >
      </label>

      <div class="top-actions">
        <select v-if="!isStudent && store.mode === 'api'" aria-label="教学学期"
          :value="store.teacherSemester" @change="changeSemester" class="semester-select">
          <option v-for="term in store.teacherSemesters" :key="term.id" :value="term.id">{{ term.label }}</option>
        </select>
        <NotificationPanel />
        <span class="top-divider"></span>
        <div class="top-user">
          <div class="meta">
            <div class="name">{{ isStudent ? studentName : teacherName }}</div>
            <div class="role">{{ isStudent ? `学生 · ${studentNo}` : '教师 · 计算机学院' }}</div>
          </div>
          <span class="avatar" :class="{ blue: isStudent }">{{ (isStudent ? studentName : teacherName).slice(0, 1) }}</span>
        </div>
        <button v-if="isStudent" class="btn btn-ghost btn-sm top-logout" type="button" @click="logout">
          <Icon name="logout" :size="16" />退出登录
        </button>
      </div>
    </header>

    <aside v-if="!isStudent" class="sidebar">
      <div class="nav-label">工作区</div>
      <a
        v-for="item in NAV"
        :key="item.id"
        class="nav-item"
        :class="{ active: nav === item.id || (nav === 'workspace' && item.id === 'courses') }"
        href="#"
        @click.prevent="navigate(item.page)"
      >
        <Icon :name="item.icon" :size="18" />
        <span>{{ item.label }}</span>
        <span v-if="item.id === 'courses'" class="count">{{ courses().length }}</span>
      </a>

      <div class="nav-label">课程工作台</div>
      <a
        v-for="c in courses()"
        :key="c.code"
        class="nav-course"
        :class="{ active: nav === 'workspace' && course === c.code }"
        href="#"
        @click.prevent="navigate('workspace', { course: c.code })"
      >
        <span class="swatch" :style="{ background: `var(--${c.tone})` }" />{{ c.code }} · {{ c.name.replace(/（.*）/, '') }}
      </a>

      <div class="sidebar-foot">
        <h4>草稿不会公布</h4>
        <p>阶段性保存只存草稿，学生看不到；按「课程 × 班级」最终确认后才公布。</p>
      </div>
      <a class="nav-logout" href="#" @click.prevent="logout"><Icon name="logout" :size="18" />退出登录</a>
    </aside>

    <main class="main">
      <div class="main-inner">
        <slot />
      </div>
    </main>
  </div>
</template>

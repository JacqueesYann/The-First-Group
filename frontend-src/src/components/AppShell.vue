<script setup>
import BusinessCenter from './BusinessCenter.vue'
import BrandMark from './BrandMark.vue'
import { computed } from 'vue'
import Icon from './Icon.vue'
import NotificationPanel from './NotificationPanel.vue'
import QuickFind from './QuickFind.vue'
import { selectTeacherSemester } from '../services/remote.js'
import { go } from '../services/router.js'
import { logoutSession, courses, store } from '../services/store.js'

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
  { id: 'home', page: 'teacher-home', label: '首页', icon: 'grid' },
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
  go('login', {}, { replace: true })
}

</script>

<template>
  <div class="app shell" :class="{ 'no-side': isStudent, 'student-shell': isStudent, 'workspace-shell': nav === 'workspace' }">
    <header class="topbar">
      <a
        class="brand" aria-label="学绩台"
        href="#"
        @click.prevent="navigate(isStudent ? 'my-grades' : 'teacher-home')"
      >
        <BrandMark /><span class="brand-name">学绩台</span>
      </a>

      <nav class="location" aria-label="面包屑">
        <a v-if="nav === 'workspace'" href="#" @click.prevent="navigate('courses')">我的课程</a>
        <span v-else>{{ isStudent ? '学生端' : '教师端' }}</span>
        <span aria-hidden="true">/</span>
        <strong aria-current="page">{{ isStudent ? '我的成绩' : nav === 'workspace' ? course : NAV.find(item => item.id === nav)?.label }}</strong>
      </nav>

      <QuickFind v-if="!isStudent" @choose="navigate" />

      <div class="top-actions">
        <BusinessCenter v-if="store.mode==='api' && store.session" />
        <select v-if="!isStudent && store.mode === 'api'" aria-label="教学学期"
          :value="store.teacherSemester" @change="changeSemester" class="semester-select">
          <option v-for="term in store.teacherSemesters" :key="term.id" :value="term.id">{{ term.label }}</option>
        </select>
        <NotificationPanel :before-navigate="beforeNavigate" />
        <span class="top-divider"></span>
        <div class="top-user" :title="isStudent ? studentName + ' · ' + studentNo : teacherName + ' · ' + store.session?.username">
          <div class="meta">
            <div class="name">{{ isStudent ? studentName : teacherName }}</div>
            <div class="role">{{ isStudent ? `学生 · ${studentNo}` : (store.session?.role === 'admin' ? '学籍管理员 · ' : '教师 · ') + store.session?.username }}</div>
          </div>
          <span class="avatar blue" aria-hidden="true">{{ (isStudent ? studentName : teacherName).slice(0, 1) }}</span>
        </div>
        <button v-if="isStudent" class="btn btn-ghost btn-sm top-logout" type="button" @click="logout">
          <Icon name="logout" :size="16" />退出登录
        </button>
      </div>
    </header>

    <nav v-if="!isStudent" class="sidebar" aria-label="教师工作区">
      <div class="nav-label">工作区</div>
      <a
        v-for="item in NAV"
        :key="item.id"
        class="nav-item"
        :aria-current="nav === item.id ? 'page' : undefined"
        :class="{ active: nav === item.id, parent: nav === 'workspace' && item.id === 'courses' }"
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
        class="nav-course" :title="c.code + ' · ' + c.name"
        :aria-current="nav === 'workspace' && course === c.code ? 'page' : undefined"
        :class="{ active: nav === 'workspace' && course === c.code }"
        href="#"
        @click.prevent="navigate('workspace', { course: c.code })"
      >
        <span class="swatch" />
        <span class="course-code">{{ c.code }}</span>
        <span class="course-label">{{ c.name.replace(/（.*）/, '') }}</span>
      </a>

      <div class="sidebar-foot">
        <h4>草稿不会公布</h4>
        <p>阶段性保存只存草稿，学生看不到；按「课程 × 班级」最终确认后才公布。</p>
      </div>
      <a class="nav-logout" href="#" @click.prevent="logout"><Icon name="logout" :size="18" />退出登录</a>
    </nav>

    <main class="main">
      <div class="main-inner">
        <slot />
      </div>
    </main>
  </div>
</template>

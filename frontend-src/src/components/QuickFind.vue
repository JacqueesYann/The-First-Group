<script setup>
import { vFocusLoop } from './modal.js'
import { computed, onMounted, onUnmounted, ref, watch } from 'vue'
import { classes, courses } from '../services/store.js'
import Icon from './Icon.vue'

const emit = defineEmits(['choose'])
const modal = ref(null)
const query = ref('')
const active = ref(0)
const results = computed(() => {
  const key = query.value.trim().toLowerCase()
  const items = []
  function add(type, title, page, params) {
    if (title.toLowerCase().includes(key)) items.push({ type, title, page, params })
  }
  for (const c of courses()) {
    add('课程', c.code + ' · ' + c.name, 'workspace', { course: c.code })
  }
  for (const c of classes()) {
    add('班级', c.name, 'classes', { klass: c.name })
    if (key) for (const s of c.students) {
      if ((s.no + ' ' + s.name).toLowerCase().includes(key)) {
        add('学生', s.no + ' ' + s.name + ' · ' + c.name, 'classes', { klass: c.name, no: s.no })
      }
    }
  }
  return items
})
watch(query, () => { active.value = 0 })
function show() {
  if (document.querySelector('.dialog-backdrop')) return
  query.value = ''
  active.value = 0
  modal.value.showModal()
  modal.value.querySelector('input').focus()
}
function choose(item) {
  if (!item) return
  modal.value.close()
  emit('choose', item.page, item.params)
}
function move(event, step) {
  const n = results.value.length
  if (!n) return
  active.value = (active.value + step + n) % n
  modal.value.querySelectorAll('.find-item')[active.value]?.scrollIntoView({ block: 'nearest' })
}
function shortcut(event) {
  if ((event.metaKey || event.ctrlKey) && event.key.toLowerCase() === 'k') {
    event.preventDefault()
    show()
  }
}
onMounted(() => window.addEventListener('keydown', shortcut))
onUnmounted(() => window.removeEventListener('keydown', shortcut))
</script>

<template>
  <button class="quick-open" type="button" aria-label="搜索课程、班级或学生" @click="show">
    <Icon name="search" :size="17" /><span>搜索课程、班级或学生</span><kbd>Ctrl K</kbd>
  </button>
  <dialog v-focus-loop ref="modal" class="quick-find" aria-label="快速查找" @click.self="modal.close()">
    <div class="find-field">
      <Icon name="search" :size="20" />
      <input v-model="query" type="search" aria-label="快速查找" placeholder="课程代码、班级、姓名或学号"
        @keydown.down.prevent="move($event, 1)" @keydown.up.prevent="move($event, -1)"
        @keydown.enter.prevent="!$event.isComposing && choose(results[active])">
      <button type="button" class="link-btn" @click="modal.close()">取消</button>
    </div>
    <div class="find-results">
      <p role="status">{{ results.length ? '找到 ' + results.length + ' 项' : '没有找到匹配项，请换个关键词' }}</p>
      <button v-for="(item,i) in results" :key="item.type + item.title" type="button"
        class="find-item" :class="{ current: i === active }" @click="choose(item)">
        <small>{{ item.type }}</small>{{ item.title }}<Icon name="arrowRight" :size="15" />
      </button>
    </div>
  </dialog>
</template>

<script setup>
import { computed, onMounted, onUnmounted, ref } from 'vue'
import Icon from './Icon.vue'
import {desk, refreshDesk, seen} from '../services/desk.js'
import { go } from '../services/router.js'
import { listNotifications, markAllRead, markRead, unreadCount } from '../services/notifications.js'
import { store } from '../services/store.js'

const trigger = ref(null)
const open = ref(false)
const props = defineProps({ beforeNavigate: Function })
/** 触发重新计算已读状态（localStorage 变更后） */
const tick = ref(0)

const items = computed(() => {
  tick.value
  return desk.value?.items ?? listNotifications()
})
const unread = computed(() => {
  tick.value
  return desk.value ? items.value.filter(x => !x.read).length : unreadCount()
})

function refresh() {
  tick.value += 1
}

function toggle() {
  open.value = !open.value
  if (open.value) refreshDesk()
}

function close() {
  open.value = false
}

function onMarkAll() {
  if (desk.value) return seen(items.value)
  markAllRead()
  refresh()
}

function openItem(item) {
  if (props.beforeNavigate && !props.beforeNavigate()) return
  if (desk.value) seen([item])
  else markRead(item.id)
  refresh()
  close()
  if (item.params?.klass) {
    store.selected.klass = item.params.klass
  }
  if (item.params?.course) {
    store.selected.course = item.params.course
  }
  go(item.page, item.params || {})
}

function onDocClick(event) {
  const root = event.target.closest?.('.notif-anchor')
  if (!root) close()
}

function onKey(event) {
  if (open.value && event.key === 'Escape') {
    close()
    trigger.value?.focus()
  }
}

onMounted(() => {
  refreshDesk()
  document.addEventListener('click', onDocClick)
  document.addEventListener('keydown', onKey)
})
onUnmounted(() => {
  document.removeEventListener('click', onDocClick)
  document.removeEventListener('keydown', onKey)
})
</script>

<template>
  <div class="notif-anchor">
    <button
      class="icon-btn"
      type="button"
      ref="trigger"
      aria-haspopup="dialog"
      aria-label="通知"
      :aria-expanded="open ? 'true' : 'false'"
      @click.stop="toggle"
    >
      <Icon name="bell" :size="18" />
      <span v-if="unread" class="dot">{{ unread > 99 ? '99+' : unread }}</span>
    </button>

    <div v-if="open" class="notif-panel" role="dialog" aria-label="通知列表" @click.stop>
      <div class="notif-head">
        <strong>通知</strong>
        <button
          class="link-btn"
          type="button"
          :disabled="!unread"
          @click="onMarkAll"
        >
          全部已读
        </button>
      </div>

      <div v-if="items.length" class="notif-list">
        <button
          v-for="item in items"
          :key="item.id"
          class="notif-item"
          :class="{ read: item.read }"
          type="button"
          @click="openItem(item)"
        >
          <span class="notif-dot" aria-hidden="true" />
          <span class="notif-body">
            <span class="notif-title">{{ item.title }}</span>
            <span class="notif-text">{{ item.text }}</span>
          </span>
          <Icon name="arrowRight" :size="14" />
        </button>
      </div>

      <div v-else class="notif-empty">
        <Icon name="bell" :size="28" />
        <p>暂无通知</p>
      </div>
    </div>
  </div>
</template>

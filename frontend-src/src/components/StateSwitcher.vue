<script setup>
import { computed, onMounted, onUnmounted, ref } from 'vue'
import Icon from './Icon.vue'
import { go } from '../services/router.js'
import { store } from '../services/store.js'
import { PAGES, STATES, forPage } from '../state/registry.js'

const props = defineProps({
  page: { type: String, required: true },
  state: { type: Object, default: null },
})
const emit = defineEmits(['pick'])

const open = ref(false)

const items = computed(() => forPage(props.page))
const groups = computed(() => {
  const out = []
  items.value.forEach((s) => {
    let group = out.find((g) => g.code === s.code)
    if (!group) out.push((group = { code: s.code, items: [] }))
    group.items.push(s)
  })
  return out
})

function pick(s) {
  open.value = false
  go(s.page, { state: s.id })
}

function closeOnEsc(event) {
  if (event.key === 'Escape') open.value = false
}
onMounted(() => document.addEventListener('keydown', closeOnEsc))
onUnmounted(() => document.removeEventListener('keydown', closeOnEsc))
</script>

<template>
  <div class="proto-switcher">
    <div class="proto-panel" v-show="open">
      <div class="proto-panel-head">
        <h4>{{ PAGES[page].no }} {{ PAGES[page].title }} · {{ items.length }} 个状态</h4>
        <button class="link-btn" type="button" style="font-size: 12px" @click="open = false; go('directory')">原型目录</button>
      </div>

      <div v-for="group in groups" :key="group.code">
        <div class="proto-group">{{ group.code }}</div>
        <button
          v-for="s in group.items"
          :key="s.id"
          class="proto-item done"
          :class="{ active: state && state.id === s.id }"
          type="button"
          :title="s.note"
          @click="pick(s)"
        >
          <Icon :name="state && state.id === s.id ? 'checkCircle' : 'chevronRight'" :size="16" />
          {{ s.title }}
          <span v-if="state && state.id === s.id" class="flag">当前</span>
        </button>
      </div>

      <div class="proto-foot">
        <label style="display: flex; align-items: center; gap: 8px; cursor: pointer">
          <input v-model="store.simulateFailure" type="checkbox">
          登录模拟请求失败
        </label>
        <span class="proto-count">{{ STATES.length }} 个状态</span>
      </div>
    </div>

    <button class="proto-toggle" type="button" @click="open = !open">
      <Icon name="layers" :size="18" />
      <span class="code">{{ state ? state.code : PAGES[page].no }}</span>
      {{ state ? state.title : '默认 · ' + PAGES[page].title }}
    </button>
  </div>
</template>

<script setup>
import Icon from './Icon.vue'
import { dismissToast, store } from '../services/store.js'
import { plainText } from '../services/text.js'

const TONES = {
  ok: { cls: 'tone-mint', icon: 'checkCircle' },
  error: { cls: 'tone-rose', icon: 'alert' },
  info: { cls: 'tone-primary', icon: 'info' },
}
</script>

<template>
  <div class="toast-host" aria-live="polite" aria-atomic="false">
    <div v-for="t in store.toasts" :key="t.id" class="toast" role="status">
      <span class="ic-wrap" :class="(TONES[t.tone] || TONES.info).cls">
        <Icon :name="(TONES[t.tone] || TONES.info).icon" :size="16" />
      </span>
      <span>{{ plainText(t.message) }}</span>
      <button class="close" type="button" aria-label="关闭提示" @click="dismissToast(t.id)"><Icon name="x" :size="16" /></button>
    </div>
  </div>
</template>

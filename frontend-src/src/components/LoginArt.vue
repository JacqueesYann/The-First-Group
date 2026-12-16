<script setup>
import { onMounted, onUnmounted, ref } from 'vue'

const canvas = ref(null)
const reducedMotion = window.matchMedia('(prefers-reduced-motion: reduce)')
const motion = ref(!reducedMotion.matches)
const aim = { x: 0, y: 0 }
const position = { x: 0, y: 0 }
let context
let observer
let frame = 0
let previousTime = 0
let phase = 0
let width = 0
let height = 0

function draw() {
  if (!width || !height || !context) return
  const ctx = context
  ctx.clearRect(0, 0, width, height)
  // Three folded sheets share the angles and colors of the brand mark.
  const size = Math.min(width / 410, height / 340)
  ctx.save()
  ctx.translate(width * .5 + position.x * 12, height * .47 + position.y * 10)
  ctx.scale(size, size)
  ctx.transform(1, position.y * .045, position.x * .055, 1, 0, 0)
  const sheet = new Path2D('M-146 -18L-22 40L146 -44L146 38L-22 122L-146 64Z')
  const fold = new Path2D('M-146 -18L-22 40V122L-146 64Z')
  const colors = ['#7F8279', '#FFFEFA', '#FA652F']
  for (let i = 0; i < colors.length; i++) {
    ctx.save()
    ctx.translate(0, 21 - i * 60 + Math.sin(phase * .9 + i * .8) * 6)
    ctx.fillStyle = colors[i]
    ctx.fill(sheet)
    ctx.fillStyle = 'rgb(36 38 33 / 21%)'
    ctx.fill(fold)
    ctx.strokeStyle = '#242621'
    ctx.lineWidth = 3
    ctx.stroke(sheet)
    ctx.clip(fold)
    ctx.lineWidth = 1
    for (let x = -240; x < 0; x += 6) {
      ctx.beginPath()
      ctx.moveTo(x, 128)
      ctx.lineTo(x + 96, -24)
      ctx.stroke()
    }
    ctx.restore()
  }
  ctx.restore()
}

function tick(time) {
  frame = 0
  phase += previousTime ? Math.min(time - previousTime, 32) / 1000 : 0
  previousTime = time
  position.x += (aim.x - position.x) * 0.075
  position.y += (aim.y - position.y) * 0.075
  draw()
  schedule()
}

function schedule() {
  if (motion.value && !document.hidden && !frame) frame = requestAnimationFrame(tick)
}

function pause() {
  if (frame) cancelAnimationFrame(frame)
  frame = 0
  previousTime = 0
}

function measure() {
  if (!canvas.value || !context) return
  const box = canvas.value.getBoundingClientRect()
  width = box.width
  height = box.height
  const scale = Math.min(window.devicePixelRatio || 1, 2)
  canvas.value.width = Math.round(width * scale)
  canvas.value.height = Math.round(height * scale)
  context.setTransform(scale, 0, 0, scale, 0, 0)
  draw()
}

function track(event) {
  if (!motion.value) return
  const box = canvas.value.getBoundingClientRect()
  aim.x = ((event.clientX - box.left) / box.width) * 2 - 1
  aim.y = ((event.clientY - box.top) / box.height) * 2 - 1
}

function center() {
  aim.x = 0
  aim.y = 0
}

function setMotion(enabled) {
  motion.value = enabled
  if (enabled) schedule()
  else pause()
}

function onPreference(event) {
  setMotion(!event.matches)
}

function onVisibility() {
  if (document.hidden) pause()
  else schedule()
}

onMounted(() => {
  context = canvas.value.getContext('2d')
  observer = new ResizeObserver(measure)
  observer.observe(canvas.value)
  reducedMotion.addEventListener('change', onPreference)
  document.addEventListener('visibilitychange', onVisibility)
  measure()
  schedule()
})

onUnmounted(() => {
  pause()
  observer?.disconnect()
  reducedMotion.removeEventListener('change', onPreference)
  document.removeEventListener('visibilitychange', onVisibility)
})
</script>

<template>
  <div class="login-art" @pointermove="track" @pointerleave="center">
    <canvas ref="canvas" class="login-pages" aria-hidden="true" />
    <button
      type="button"
      class="login-motion"
      :aria-pressed="motion"
      @click="setMotion(!motion)"
    >
      <span :class="{ paused: !motion }" aria-hidden="true" />
      {{ motion ? '暂停动效' : '播放动效' }}
    </button>
  </div>
</template>

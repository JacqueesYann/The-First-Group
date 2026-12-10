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
  const cx = width * 0.50
  const cy = height * 0.47
  const radius = Math.min(width * 0.30, height * 0.38)
  const band = radius * 0.47
  const tilt = -0.44 + position.x * 0.21
  const skew = position.y * 0.19
  const bend = Math.sin(phase * 0.65) * 0.23
  const cos = Math.cos(tilt)
  const sin = Math.sin(tilt)
  const tau = 2 * Math.PI
  const light = ctx.createLinearGradient(cx - radius, cy - radius, cx + radius, cy + radius)
  light.addColorStop(0, '#567c78')
  light.addColorStop(0.30, '#aae1c4')
  light.addColorStop(0.55, '#fff2ce')
  light.addColorStop(0.76, '#f5af82')
  light.addColorStop(1, '#bd655b')

  ctx.lineWidth = 0.75
  ctx.strokeStyle = light
  for (let i = 0; i < 49; i += 1) {
    const offset = (i / 48) * 2 - 1
    ctx.globalAlpha = 0.38 + 0.37 * (1 - Math.abs(offset))
    ctx.beginPath()
    for (let step = 0; step <= 190; step += 1) {
      const t = step / 190 * tau
      const twist = 2 * t + phase * 0.24 + 0.33
      const distance = radius * (1 + 0.09 * Math.cos(3 * t + bend)) + band * offset * Math.cos(twist)
      const x = distance * Math.cos(t)
      const y = 0.57 * distance * Math.sin(t) + 0.86 * band * offset * Math.sin(twist)
      const px = cx + x * cos - y * sin + radius * 0.11 * position.x
      const py = cy + x * sin + y * cos + skew * x + radius * 0.10 * position.y
      if (step === 0) ctx.moveTo(px, py)
      else ctx.lineTo(px, py)
    }
    ctx.stroke()
  }
  ctx.globalAlpha = 1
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
    <canvas ref="canvas" class="login-ribbon" aria-hidden="true" />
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

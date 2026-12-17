<script setup>
import { computed, onMounted, onBeforeUnmount, ref, watch } from 'vue'
import { init, use } from 'echarts/core'
import { BarChart, PieChart, ScatterChart } from 'echarts/charts'
import { GridComponent, MarkLineComponent, TooltipComponent } from 'echarts/components'
import { SVGRenderer } from 'echarts/renderers'
import { PASS_LINE } from '../data/mock.js'

use([BarChart, PieChart, ScatterChart, GridComponent, MarkLineComponent, TooltipComponent, SVGRenderer])

const props = defineProps({ courses: Array, passed: Number, pending: Number })
const emit = defineEmits(['select', 'filter'])
const plot = ref(null)
const donut = ref(null)
const hover = ref(null)
const total = computed(() => props.courses.length + props.pending)
const groups = computed(() => [
  { key: 'pass', name: '及格', value: props.passed, color: 'success' },
  { key: 'fail', name: '不及格', value: props.courses.length - props.passed, color: 'error' },
  { key: 'pending', name: '待公布', value: props.pending, color: 'comparison' },
])
const active = computed(() => groups.value[hover.value])
let bars, ring, observer

function draw() {
  hover.value = null
  const css = getComputedStyle(plot.value)
  const color = key => css.getPropertyValue('--' + key).trim()
  const shared = {
    animationDuration: matchMedia('(prefers-reduced-motion: reduce)').matches ? 0 : 450,
    textStyle: { fontFamily: css.fontFamily, color: color('muted') }
  }
  const courses = props.courses
  const label = { show: true, position: 'top', fontSize: 14, fontWeight: 600, distance: 4,
    backgroundColor: color('surface'), padding: [1, 4] }
  bars.setOption({
    ...shared,
    grid: { top: 28, bottom: 42, left: 36, right: 8 },
    tooltip: {
      renderMode: 'richText', confine: true, backgroundColor: color('surface'),
      borderColor: color('line'), textStyle: { color: color('ink'), fontSize: 13 },
      formatter({ dataIndex }) {
        const g = courses[dataIndex]
        const gap = g.score < PASS_LINE ? '\n距及格还差 ' + (PASS_LINE - g.score) + ' 分' : ''
        return g.name + '\n' + g.code + ' · ' + g.teacher + '\n' + g.score + ' 分 · ' + g.grade + gap
      }
    },
    xAxis: {
      type: 'category', data: courses.map(g => g.name),
      axisTick: { show: false }, axisLine: { lineStyle: { color: color('line') } },
      axisLabel: {
        interval: 0, margin: 10, lineHeight: 15, color: color('muted'),
        formatter(name) {
          const width = (plot.value.clientWidth - 44) / courses.length
          const n = Math.floor((width - 4) / 12)
          if (name.length <= n) return name
          const split = name.indexOf('（') > 0 && name.indexOf('（') <= n ? name.indexOf('（') : n
          const rest = name.slice(split)
          return name.slice(0, split) + '\n' + (rest.length > n ? rest.slice(0, n - 1) + '…' : rest)
        }
      }
    },
    yAxis: {
      type: 'value', min: 0, max: 100, interval: 20,
      splitLine: { lineStyle: { type: 'dashed', color: color('line') } }
    },
    series: [{
      type: 'bar', z: 8, barMaxWidth: 44, itemStyle: { borderRadius: [5, 5, 0, 0] }, label,
      data: courses.map(g => {
        const ink = color(g.score < PASS_LINE ? 'error' : 'graphite')
        return { value: g.score || null, itemStyle: { color: ink }, label: { color: ink } }
      }),
      markLine: {
        silent: true, symbol: 'none', label: { show: false },
        lineStyle: { type: 'dashed', color: color('signal'), width: 1.5 },
        data: [{ yAxis: PASS_LINE }]
      }
    }, {
      type: 'scatter', z: 8, symbolSize: 10, clip: false,
      itemStyle: { color: color('error'), opacity: 1 },
      label: { ...label, color: color('error'), formatter: '0' },
      data: courses.map(g => g.score === 0 ? 0 : null)
    }]
  }, true)
  ring.setOption({
    ...shared,
    series: [{
      type: 'pie', radius: ['67%', '92%'], label: { show: false },
      emphasis: { scaleSize: 4 }, stillShowZeroSum: false,
      data: groups.value.map(group => ({
        name: group.name, value: group.value,
        itemStyle: { color: color(group.color), borderColor: color('surface'), borderWidth: 3, borderRadius: 5 }
      }))
    }]
  }, true)
}

onMounted(() => {
  bars = init(plot.value, null, { renderer: 'svg' })
  ring = init(donut.value, null, { renderer: 'svg' })
  bars.on('click', ({ dataIndex }) => emit('select', props.courses[dataIndex]))
  ring.on('mouseover', ({ dataIndex }) => { hover.value = dataIndex })
  ring.on('mouseout', () => { hover.value = null })
  ring.on('click', ({ dataIndex }) => emit('filter', groups.value[dataIndex].key))
  draw()
  observer = new ResizeObserver(() => { bars.resize(); ring.resize() })
  observer.observe(plot.value)
  observer.observe(donut.value)
})
watch(() => [props.courses, props.pending, props.passed], draw, { flush: 'post' })
onBeforeUnmount(() => {
  observer?.disconnect()
  bars?.dispose()
  ring?.dispose()
})
</script>

<template>
  <div class="charts">
    <section class="card chart">
      <header>
        <h2 class="panel-title">课程成绩对比</h2>
        <span class="threshold">及格线 {{ PASS_LINE }} 分</span>
      </header>
      <div class="scroll" tabindex="0" aria-label="已公布课程成绩，点击查看详情">
        <div ref="plot" class="plot" aria-hidden="true" :style="{ '--count': courses.length }" />
      </div>
    </section>
    <section class="card chart">
      <h2 class="panel-title">成绩分布</h2>
      <div class="distribution">
        <div class="ring" aria-hidden="true">
          <div ref="donut" class="donut" />
          <div class="center">
            <b>{{ active ? active.value : total }}<small> 门</small></b>
            <small>{{ active ? active.name + ' ' + Math.round(active.value * 100 / total) + '%' : '全部课程' }}</small>
          </div>
        </div>
        <div class="grade-legend">
          <button v-for="g in groups" :key="g.key" @click="emit('filter', g.key)">
            <i :style="{ background: 'var(--' + g.color + ')' }" />{{ g.name }}<b>{{ g.value }} 门</b>
          </button>
        </div>
      </div>
    </section>
  </div>
</template>

<style scoped>
.charts { display: grid; grid-template-columns: 1.85fr 1fr; gap: 18px }
.chart { min-width: 0; padding: 20px 24px }
header { display: flex; align-items: center; justify-content: space-between; gap: 6px; flex-wrap: wrap }
.threshold,.center small { font-size: 12px; font-weight: 400; color: var(--muted) }
.threshold::before { content: ''; display: inline-block; vertical-align: middle; width: 22px; border-top: 2px dashed var(--signal); margin-right: 6px }
.scroll { overflow-x: auto; margin-top: 10px }
.plot { height: 244px; min-width: calc(44px + 96px * var(--count)) }
.ring { position: relative; width: 164px; height: 164px; margin: 0 auto 6px }
.donut,.center { position: absolute; inset: 0 }
.center { display: grid; place-content: center; text-align: center; pointer-events: none }
.center b { font-size: 26px; line-height: 1.2 }
.grade-legend button { display: flex; width: 100%; align-items: center; gap: 9px; padding: 5px 8px; border: 0; border-radius: var(--radius); background: transparent; color: inherit; font: inherit; font-size: 13px; cursor: pointer }
.grade-legend button:hover { background: var(--surface-2) }
.grade-legend i { width: 9px; height: 9px; border-radius: 50% }
.grade-legend b { margin-left: auto; font-weight: 600 }
@media(max-width:800px) {
  .charts { grid-template-columns: minmax(0,1fr); gap: 16px }
  .chart { padding: 16px }
  .plot { height: 222px; min-width: calc(44px + 66px * var(--count)) }
  .distribution { display: flex; align-items: center; flex-wrap: wrap; gap: 10px; margin-top: 8px }
  .ring { width: 144px; height: 144px; margin-block: 0 }
  .grade-legend { flex: 1 0 118px }
}
</style>

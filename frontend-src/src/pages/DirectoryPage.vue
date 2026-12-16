<script setup>
import BrandMark from '../components/BrandMark.vue'
import { computed, ref } from 'vue'
import Icon from '../components/Icon.vue'
import { go } from '../services/router.js'
import { PAGES, STATES, countByPage, forPage } from '../state/registry.js'

const query = ref('')
const counts = countByPage()

const pages = computed(() => Object.entries(PAGES).map(([key, meta]) => ({
  key,
  meta,
  states: forPage(key),
})))

const filtered = computed(() => {
  const q = query.value.trim().toLowerCase()
  if (!q) return pages.value
  return pages.value
    .map((p) => ({ ...p, states: p.states.filter((s) => `${s.id} ${s.title} ${s.note}`.toLowerCase().includes(q)) }))
    .filter((p) => p.states.length)
})

const total = computed(() => STATES.length)
const businessTotal = computed(() => STATES.filter((s) => s.page !== 'denied').length)

function open(s) {
  go(s.page, { state: s.id })
}
</script>

<template>
  <main class="dir-page">
    <section class="dir-hero">
      <div>
        <div class="brand"><BrandMark />学绩台</div>
        <h1>原型状态目录</h1>
        <p>六个页面 + P0 统一拒绝；数量由注册表自动统计，不是手写数字。教师/学生页的状态需先以对应身份登录。</p>
      </div>
      <div class="dir-stats">
        <div class="dir-stat"><b>{{ total }}</b><span>注册状态</span></div>
        <div class="dir-stat"><b>{{ businessTotal }}</b><span>六页合计</span></div>
        <div class="dir-stat"><b>{{ counts.denied }}</b><span>P0 拒绝</span></div>
      </div>
    </section>

    <div class="dir-tools">
      <label class="input">
        <Icon name="search" :size="16" />
        <input aria-label="搜索演示状态" v-model="query" placeholder="按状态编号、名称或说明搜索">
      </label>
      <button class="btn btn-ghost" type="button" @click="go('login')"><Icon name="arrowLeft" :size="16" />回到登录</button>
      <span class="panel-hint">每页主状态：{{ pages.map((p) => `${p.meta.no} ${p.states.length}`).join(' · ') }}</span>
    </div>

    <section v-for="p in filtered" :key="p.key" class="card dir-group">
      <div class="dir-group-head">
        <span class="code-chip" :class="`tone-${p.meta.tone}`">{{ p.meta.no }}</span>
        <b>{{ p.meta.title }}</b>
        <span class="panel-hint">{{ p.meta.role }}</span>
        <span class="panel-hint">{{ p.states.length }} 个状态</span>
      </div>
      <div class="dir-list">
        <button v-for="s in p.states" :key="s.id" class="dir-link" type="button" :title="s.note" @click="open(s)">
          <span class="code">{{ s.code }}</span>
          <span class="label">{{ s.title }}</span>
          <Icon name="chevronRight" :size="14" />
        </button>
      </div>
    </section>

    <section v-if="!filtered.length" class="card panel">
      <div class="empty-block">
        <span class="kpi-icon tone-sky"><Icon name="search" :size="24" /></span>
        <b>没有匹配的状态</b>
        <p>换个关键词试试，例如「草稿」「只读」「加载」。</p>
        <button class="btn btn-ghost btn-sm" type="button" @click="query = ''">清除搜索</button>
      </div>
    </section>
  </main>
</template>

<script setup>
import { ref, onMounted } from 'vue'
import { vModal } from './modal.js'
import { gradeHistory, restoreGrades } from '../services/remote.js'

const props = defineProps({ code: String, klass: String, version: Number, locked: Boolean })
const emit = defineEmits(['close', 'restored', 'conflict'])
const versions = ref([])
const selected = ref(null)
const comparison = ref(null)
const busy = ref(false)
const error = ref('')
const confirming = ref(false)

async function load(revision) {
  busy.value = true
  error.value = ''
  confirming.value = false
  comparison.value = null
  try {
    const result = await gradeHistory(props.code, props.klass, revision)
    if (result.status !== 200) throw new Error(result.message || '无法读取历史版本')
    if (revision == null) versions.value = result.data
    else comparison.value = result.data
  } catch (e) {
    error.value = e.message
  } finally {
    busy.value = false
  }
}
onMounted(() => load(null))

async function restore() {
  if (busy.value || props.locked || comparison.value?.version !== props.version) return
  busy.value = true
  try {
    const result = await restoreGrades(props.code, props.klass, selected.value, props.version)
    if (result.status === 200) emit('restored', result.data)
    else if (result.code === 'VERSION_CONFLICT') emit('conflict', result)
    else error.value = result.message || '恢复失败，请刷新后重试'
  } catch (e) {
    error.value = e.message
  } finally {
    busy.value = false
    confirming.value = false
  }
}
</script>

<template>
  <dialog v-modal class="dialog-backdrop" aria-labelledby="history-title" @cancel.prevent="!busy && emit('close')">
    <section class="dialog-card history">
      <h2 id="history-title">成绩版本对比</h2>
      <p class="dialog-sub">{{code}} · {{klass}} · 当前 v{{version}}</p>
      <label v-if="versions.length">历史版本
        <select v-model="selected" :disabled="busy" @change="load(selected)">
          <option disabled :value="null">选择要对比的版本</option>
          <option v-for="v in versions" :key="v.revision" :value="v.revision">
            v{{v.revision}} · {{new Date(v.saved_on).toLocaleString()}} · {{v.saved_by}}
          </option>
        </select>
      </label>
      <p v-if="busy" role="status">处理中…</p>
      <p v-else-if="error" role="alert">{{error}}</p>
      <p v-else-if="!versions.length">暂无历史记录。下次保存改动时将保留当前版本。</p>
      <template v-else-if="comparison">
        <p v-if="comparison.version !== version" role="alert">当前版本已变化，请刷新工作台。</p>
        <p v-else-if="!comparison.compatible" role="alert">学生名单已变化，仅展示匹配的学生，无法整批恢复。</p>
        <p v-else-if="!comparison.changes.length">两版成绩和备注一致。</p>
        <p v-else-if="locked">已公布成绩仅可对比。</p>
        <div v-if="comparison.changes.length" class="diff">
          <table>
            <thead><tr><th>学生</th><th>当前 v{{version}}</th><th>历史 v{{selected}}</th></tr></thead>
            <tbody><tr v-for="row in comparison.changes" :key="row.no">
              <td>{{row.name}} · {{row.no}}</td>
              <td>{{row.current ?? '未录入'}}<br>{{row.remark || '无备注'}}</td>
              <td>{{row.previous ?? '未录入'}}<br>{{row.previousRemark || '无备注'}}</td>
            </tr></tbody>
          </table>
        </div>
      </template>
      <p v-if="confirming" role="alert">将恢复 {{comparison.changes.length}} 人的成绩或备注，生成新草稿并保留当前版本。</p>
      <div class="dialog-actions">
        <button class="btn btn-ghost" :disabled="busy" @click="emit('close')">取消</button>
        <button v-if="!locked && comparison?.compatible && comparison.version === version && comparison.changes.length && !error"
          class="btn btn-primary" :disabled="busy" @click="confirming ? restore() : confirming = true">
          {{confirming ? '确认生成新草稿' : '恢复为草稿'}}
        </button>
      </div>
    </section>
  </dialog>
</template>

<style scoped>
.history { width:min(720px,94vw); max-height:90vh; overflow:auto }
select { max-width:100%; margin:12px 0; padding:8px }
.diff { max-height:45vh; overflow:auto; margin:16px 0 }
table { width:100%; text-align:left; table-layout:fixed }
td, th { padding:8px; overflow-wrap:anywhere; vertical-align:top }
</style>

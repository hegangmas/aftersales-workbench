<template>
  <section class="panel">
    <div class="fig2-card-head">
      <div>
        <h2>通话中心</h2>
        <p class="muted">话机离线时先在工作手机补录。这里只展示已同步的通话，不启用中间号。</p>
      </div>
      <button class="btn secondary btn-sm" type="button" @click="exportCsv">导出</button>
    </div>
    <CallBridgePhoneStatus :snapshot="phone" :failed="phoneUnavailable" />
    <div class="stat-row">
      <article class="stat-card"><p>呼入</p><strong>{{ body.incoming || 0 }}</strong></article>
      <article class="stat-card"><p>呼出</p><strong>{{ body.outgoing || 0 }}</strong></article>
      <article class="stat-card"><p>未接</p><strong>{{ body.missed || 0 }}</strong></article>
      <article class="stat-card"><p>平均时长</p><strong>{{ body.averageSeconds || 0 }}<small> 秒</small></strong></article>
    </div>
    <div class="page-split">
      <div>
        <form class="filters" @submit.prevent>
          <input v-model="q" class="text-input" placeholder="搜索号码或工单">
          <select v-model="directionFilter" class="text-input" aria-label="方向">
            <option value="">全部方向</option>
            <option value="incoming">呼入</option>
            <option value="outgoing">呼出</option>
            <option value="missed">未接</option>
          </select>
        </form>
        <p v-if="error" class="error">{{ error }}</p>
        <table v-else class="call-table">
          <thead>
            <tr><th>方向</th><th>号码</th><th>通话时间</th><th>时长</th><th>关联工单</th><th>录音</th></tr>
          </thead>
          <tbody>
            <tr v-for="row in filtered" :key="row.id">
              <td>{{ direction(row.callType) }}</td>
              <td>{{ row.phone || '—' }}</td>
              <td>{{ callStart(row) }}</td>
              <td>{{ row.durationSec || 0 }} 秒</td>
              <td>
                <button v-if="row.problemId" class="btn btn--link" type="button" @click="$emit('open', row.problemId)">{{ row.ticketNo || row.problemId }}</button>
                <span v-else>—</span>
              </td>
              <td>
                <template v-if="row.hasRecording">
                  <button class="btn btn--link" type="button" :aria-expanded="playingId === row.id"
                    @click="toggleRecording(row.id)">{{ playingId === row.id ? '收起' : '播放' }}</button>
                  <template v-if="playingId === row.id">
                    <audio :src="callBridgeAudioUrl(row.id)" controls autoplay controlslist="nodownload"
                      aria-label="通话录音" @error="playbackError = true"></audio>
                    <p v-if="playbackError" class="error" role="status">录音加载失败，请收起后重试。</p>
                  </template>
                </template>
                <span v-else>无录音</span>
              </td>
            </tr>
            <tr v-if="!filtered.length">
              <td colspan="6">还没有同步到的通话。话机连上后，新的来电会出现在这里。</td>
            </tr>
          </tbody>
        </table>
      </div>
      <aside>
        <section class="panel">
          <h3>来电弹屏</h3>
          <p v-if="!latest">暂无来电。接通后显示号码、客户和最近工单。</p>
          <template v-else>
            <p class="mono">{{ latest.phone || '未知号码' }}</p>
            <p>{{ direction(latest.callType) }} · {{ latest.durationSec || 0 }} 秒</p>
            <button v-if="latest.problemId" class="btn secondary btn-sm" type="button" @click="$emit('open', latest.problemId)">打开 {{ latest.ticketNo || '关联工单' }}</button>
          </template>
        </section>
        <section class="panel">
          <h3>异常与降级</h3>
          <ul>
            <li>话机未连接时，来电记在工作手机，不在这里生成中间号。</li>
            <li>录音只保留已同步文件，坐席不能直接下载。</li>
            <li v-if="body.scope === 'all'">当前账号可查看全部通话记录。</li>
            <li v-else>这里只列出本人当前绑定期间的通话，以及已归属本人的历史通话。</li>
          </ul>
        </section>
      </aside>
    </div>
  </section>
</template>

<script setup>
import { computed, onMounted, onUnmounted, ref } from 'vue'
import { callBridgeAudioUrl, callBridgeLive, fetchCallCenter, openCallBridgeEvents } from '../api/workbench'
import CallBridgePhoneStatus from '../components/callbridge/CallBridgePhoneStatus.vue'

defineEmits(['open'])
const body = ref({})
const error = ref('')
const playingId = ref(null)
const playbackError = ref(false)
function toggleRecording(id) {
  playbackError.value = false
  playingId.value = playingId.value === id ? null : id
}
const phone = ref(null)
const phoneUnavailable = ref(false)
let phoneTimer
let loadingPhone = false
async function refreshPhone() {
  if (loadingPhone || document.visibilityState === 'hidden') return
  loadingPhone = true
  try {
    phone.value = await callBridgeLive()
    phoneUnavailable.value = false
  } catch {
    phoneUnavailable.value = true
  } finally {
    loadingPhone = false
  }
}
const q = ref('')
const directionFilter = ref('')
const filtered = computed(() => (body.value.items || []).filter(row => {
  if (directionFilter.value && row.callType !== directionFilter.value && !(directionFilter.value === 'incoming' && !row.callType)) return false
  const hay = [row.phone, row.ticketNo, row.problemId].filter(Boolean).join(' ')
  return !q.value || hay.includes(q.value.trim())
}))
const latest = computed(() => filtered.value[0] || null)
function direction(value) {
  if (value === 'outgoing') return '呼出'
  if (value === 'missed') return '未接'
  return '呼入'
}
function callStart(row) {
  return row.callStartedAt ? String(row.callStartedAt).replace('T', ' ') : '未知'
}
function exportCsv() {
  const lines = ['方向,号码,通话时间,时长,工单'].concat(filtered.value.map(row => [direction(row.callType), row.phone || '', callStart(row), row.durationSec || 0, row.ticketNo || ''].join(',')))
  const blob = new Blob([lines.join('\n')], { type: 'text/csv;charset=utf-8' })
  const url = URL.createObjectURL(blob)
  const link = document.createElement('a')
  link.href = url
  link.download = 'call-center.csv'
  link.click()
  URL.revokeObjectURL(url)
}
let stopRecordEvents
async function refreshRecords() {
  try {
    body.value = await fetchCallCenter()
    error.value = ''
  } catch (err) {
    error.value = err.message || '通话记录暂不可用'
  }
}
onMounted(() => {
  refreshPhone()
  refreshRecords()
  phoneTimer = window.setInterval(refreshPhone, 5000)
  stopRecordEvents = openCallBridgeEvents(event => {
    if (event === 'new_record') refreshRecords()
  })
})
onUnmounted(() => {
  window.clearInterval(phoneTimer)
  if (stopRecordEvents) stopRecordEvents()
})
</script>

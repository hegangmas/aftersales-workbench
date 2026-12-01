<template>
  <section class="panel">
    <h2>通话中心</h2>
    <p class="stage-note">话机离线时，来电仍可在工作手机补录；这里只展示已同步的通话，不启用中间号。</p>
    <CallBridgePhoneStatus :snapshot="phone" :failed="phoneUnavailable" />
    <p v-if="error" class="error">{{ error }}</p>
    <div v-else class="kpi-grid">
      <article class="panel"><p class="muted">呼入</p><strong>{{ body.incoming || 0 }}</strong></article>
      <article class="panel"><p class="muted">呼出</p><strong>{{ body.outgoing || 0 }}</strong></article>
      <article class="panel"><p class="muted">未接</p><strong>{{ body.missed || 0 }}</strong></article>
      <article class="panel"><p class="muted">平均时长</p><strong>{{ body.averageSeconds || 0 }} 秒</strong></article>
    </div>
    <table class="data-table">
      <thead>
        <tr><th>方向</th><th>号码</th><th>时长</th><th>关联工单</th><th>录音</th></tr>
      </thead>
      <tbody>
        <tr v-for="row in body.items || []" :key="row.id">
          <td>{{ direction(row.callType) }}</td>
          <td>{{ row.phone || '—' }}</td>
          <td>{{ row.durationSec || 0 }} 秒</td>
          <td>
            <button v-if="row.problemId" class="btn soft btn-sm" type="button" @click="$emit('open', row.problemId)">{{ row.ticketNo || row.problemId }}</button>
            <span v-else>—</span>
          </td>
          <td>
            <a v-if="row.hasRecording" :href="'/api/callbridge/recordings/' + row.id + '/audio'">录音</a>
            <span v-else>无录音</span>
          </td>
        </tr>
        <tr v-if="!(body.items || []).length"><td colspan="5" class="muted">还没有同步到的通话。</td></tr>
      </tbody>
    </table>
  </section>
</template>

<script setup>
import { onMounted, onUnmounted, ref } from 'vue'
import { callBridgeLive, fetchCallCenter } from '../api/workbench'
import CallBridgePhoneStatus from '../components/callbridge/CallBridgePhoneStatus.vue'

defineEmits(['open'])
const body = ref({})
const error = ref('')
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
function direction(value) {
  if (value === 'outgoing') return '呼出'
  if (value === 'missed') return '未接'
  return '呼入'
}
onMounted(async () => {
  refreshPhone()
  phoneTimer = window.setInterval(refreshPhone, 5000)
  try { body.value = await fetchCallCenter() }
  catch (err) { error.value = err.message || '通话记录暂不可用' }
})
onUnmounted(() => window.clearInterval(phoneTimer))
</script>

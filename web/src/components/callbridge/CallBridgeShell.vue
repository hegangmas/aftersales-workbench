<template>
  <Teleport v-if="docked" to="#callbridge-status-slot">
    <div class="cb-status-wrap">
      <button type="button" class="cb-status" :class="online ? 'is-on' : 'is-off'" popovertarget="cb-bind-panel">
        我的手机 · {{ label }}
      </button>
      <button v-if="supervisor" type="button" class="cb-draft-btn" @click="openTeam">工作手机管理</button>
      <button type="button" class="btn btn--soft btn-sm cb-guide-btn" @click="guideOpen = true">手机配置</button>
      <button type="button" class="cb-draft-btn" @click="openDrafts">
        预建单<span v-if="pendingCount"> {{ pendingCount }}</span>
      </button>
    </div>
  </Teleport>

  <div id="cb-bind-panel" popover="auto" class="cb-popover">
    <h2 class="cb-title">我的手机</h2>
    <CallBridgePhoneStatus :snapshot="snapshot" :failed="Boolean(snapshotError)" />
    <button type="button" class="btn btn--soft btn-sm cb-guide-btn" @click="openGuideFromPanel">查看手机配置</button>
    <template v-if="online && !snapshotError">
      <label class="cb-field">
        <span>拨打号码</span>
        <input v-model="dialPhone" type="tel" inputmode="tel" maxlength="20" autocomplete="off" placeholder="外呼号码" />
      </label>
      <button type="button" class="btn btn--soft btn-sm" :disabled="busy" @click="send('dial', dialPhone)">下发回拨</button>
    </template>
    <p v-if="hint" class="cb-hint" role="status">{{ hint }}</p>
  </div>

  <dialog ref="callDialog" class="cb-dialog" aria-labelledby="cb-call-title">
    <form method="dialog">
      <header class="cb-dialog-head">
        <h2 id="cb-call-title">{{ callHeading }}</h2>
        <button type="submit" class="btn btn--soft btn-sm" value="close">关闭</button>
      </header>
      <div class="cb-dialog-body">
        <p class="cb-phone">{{ callPhone || '未知号码' }}</p>
        <p class="cb-meta">{{ customerLine }}</p>
        <p v-if="chargerSn" class="cb-meta">桩编码 {{ chargerSn }}</p>
        <p class="cb-meta">工作机 {{ snapshot.deviceId || '未绑定' }}</p>
        <ul v-if="recent.length" class="cb-list">
          <li v-for="item in recent" :key="item.id" class="inset cb-row">
            {{ callTypeLabel(item.call_type) }} · {{ item.duration_sec || 0 }} 秒
          </li>
        </ul>
        <div v-if="online && snapshot.remoteCallControl && ['ringing', 'offhook'].includes(call?.phase)" class="cb-actions">
          <button v-if="call.phase === 'ringing'" type="button" class="btn primary btn-sm"
            :disabled="busy || Boolean(controlTask)" @click="send('answer')">接听</button>
          <button v-if="call.phase === 'offhook'" type="button" class="btn btn--soft btn-sm"
            :disabled="busy || Boolean(controlTask)" @click="send('hangup')">挂断</button>
        </div>
        <p v-else-if="call" class="cb-meta">如需网页控制，请更新 App 并在手机设置中授予电话权限，或直接在手机上操作。</p>
        <p v-if="hint" class="cb-hint">{{ hint }}</p>
      </div>
    </form>
  </dialog>

  <dialog ref="draftDialog" class="cb-dialog cb-dialog--wide" aria-labelledby="cb-draft-title">
    <form method="dialog">
      <header class="cb-dialog-head">
        <h2 id="cb-draft-title">通话预建单</h2>
        <button type="submit" class="btn btn--soft btn-sm" value="close">关闭</button>
      </header>
      <div class="cb-dialog-body">
        <p class="cb-meta">小样只保存待确认预建单或挂到已有在途工单，不会自动创建正式工单，也没有语音转写。</p>
        <p v-if="!drafts.length" class="cb-meta">当前没有待处理的通话草稿。</p>
        <article v-for="item in drafts" :key="item.id" class="inset cb-draft">
          <h3>{{ item.title }}</h3>
          <p>{{ item.description }}</p>
          <p class="cb-meta">{{ callTypeLabel(item.callType) }} {{ item.phone || '未知号码' }}<span v-if="item.customerName"> · {{ item.customerName }}</span></p>
          <p v-if="item.chargerSn" class="cb-meta">桩编码 {{ item.chargerSn }}</p>
          <p v-if="item.status === 'attached'" class="cb-meta">已挂到在途工单 {{ item.ticketNo || item.problemId }}，未新开正式工单。</p>
          <p v-else class="cb-meta">待人工确认后才会建单。</p>
          <audio v-if="item.callRecordId" controls preload="none" :src="callBridgeAudioUrl(item.callRecordId)"></audio>
          <div class="cb-actions">
            <button v-if="item.problemId" type="button" class="btn btn--soft btn-sm" @click="openTicket(item.problemId)">查看工单</button>
            <button type="button" class="btn btn-sm" disabled title="本切片未接通正式建单">确认建单（尚未接通）</button>
          </div>
        </article>
        <h3 v-if="recordings.length" class="cb-subtitle">最近录音</h3>
        <article v-for="item in recordings" :key="'rec-' + item.id" class="inset cb-draft">
          <p>{{ callTypeLabel(item.callType) }} {{ item.phone || '未知号码' }} · {{ item.durationSec || 0 }} 秒</p>
          <audio controls preload="none" :src="callBridgeAudioUrl(item.id)"></audio>
          <button v-if="!item.draftId" type="button" class="btn btn--soft btn-sm" :disabled="busy" @click="makeDraft(item.id)">生成预建单</button>
        </article>
      </div>
    </form>
  </dialog>
  <CallBridgeTeamDialog v-if="teamOpen && supervisor" :role="role" @close="teamOpen = false" />
  <CallBridgeSetupGuide
    v-if="guideOpen"
    :address="connectionAddress"
    :device-id="snapshot.deviceId"
    :apk-available="snapshot.apkAvailable ?? cloudApkAvailable"
    :credentials-required="snapshot.phoneCredentialsRequired"
    :api-key="snapshot.phoneApiKey || ''"
    @close="guideOpen = false"
  />
</template>

<script setup>
import { computed, onMounted, onUnmounted, ref, watch } from 'vue'
import {
  callBridgeAudioUrl, callBridgeCommand, callBridgeDrafts, callBridgeLive,
  createCallBridgeDraft, openCallBridgeEvents
} from '../../api/workbench'
import CallBridgeTeamDialog from './CallBridgeTeamDialog.vue'
import { phoneTelemetry } from '../../callbridge/phoneTelemetry'
import CallBridgePhoneStatus from './CallBridgePhoneStatus.vue'
import CallBridgeSetupGuide from './CallBridgeSetupGuide.vue'
import { callTypeLabel, connectionLabel, ringingKey, shouldOpenRinging } from '../../callbridge/live'
import { canSee } from '../../nav/menuConfig'

const props = defineProps({
  role: { type: String, default: '' }
})
const emit = defineEmits(['open-problem'])

const snapshot = ref({ bound: false, device: null, live: null })
const drafts = ref([])
const recordings = ref([])
const teamOpen = ref(false)
const snapshotError = ref('')
const dialPhone = ref('')
const hint = ref('')
const controlTask = ref('')
let controlTimer
const busy = ref(false)
const shownRing = ref('')
const callDialog = ref(null)
const draftDialog = ref(null)
const docked = ref(false)
const guideOpen = ref(false)
const cloudApkAvailable = Boolean(process.env.VUE_APP_CALLBRIDGE_ADDRESS)
const connectionAddress = computed(() => snapshot.value.connectionAddress || process.env.VUE_APP_CALLBRIDGE_ADDRESS || '')

function openGuideFromPanel() {
  document.getElementById('cb-bind-panel')?.hidePopover()
  guideOpen.value = true
}
let stopEvents = null
let timer = null

const supervisor = computed(() => canSee(props.role, 'dispatch'))
const online = computed(() => phoneTelemetry(snapshot.value).online)
const label = computed(() => connectionLabel(snapshot.value))
const pendingCount = computed(() => drafts.value.filter(item => item.status === 'pending').length)
const call = computed(() => snapshot.value.live || null)
const callPhone = computed(() => (call.value && call.value.phone) || '')
const callHeading = computed(() => {
  if (!call.value) return '通话已结束'
  if (call.value.phase === 'offhook') return '通话中'
  if (call.value.phase === 'idle') return '已挂断'
  return '来电'
})
const customerLine = computed(() => {
  const customer = call.value && call.value.customer
  if (!customer || !customer.name) return '未登记客户'
  return customer.name
})
const chargerSn = computed(() => (call.value && call.value.customer && call.value.customer.device_sn) || '')
const recent = computed(() => (call.value && call.value.recent_records) || [])
watch([controlTask, () => snapshot.value.controlResult], ([taskId, result]) => {
  if (!taskId || result?.taskId !== taskId) return
  controlTask.value = ''
  window.clearTimeout(controlTimer)
  hint.value = result.accepted ? '手机已接受请求，通话状态以实际回传为准' : '手机未执行，请直接在手机上操作'
})

watch(snapshot, value => {
  if (!shouldOpenRinging(shownRing.value, value)) return
  shownRing.value = ringingKey(value)
  const dialog = callDialog.value
  if (dialog && !dialog.open && typeof dialog.showModal === 'function') dialog.showModal()
})

async function refresh() {
  try {
    const live = await callBridgeLive()
    snapshot.value = live || { bound: false, device: null, live: null }
    snapshotError.value = ''
  } catch (error) {
    snapshotError.value = '暂时无法读取手机状态'
    throw error
  }
  const board = await callBridgeDrafts()
  drafts.value = (board && board.drafts) || []
  recordings.value = (board && board.recordings) || []
}

async function run(action) {
  if (busy.value) return
  busy.value = true
  hint.value = ''
  try {
    await action()
    await refresh()
  } catch (error) {
    hint.value = error && error.message ? error.message : '操作失败'
  } finally {
    busy.value = false
  }
}

function openTeam() {
  teamOpen.value = true
}

function send(action, phone) {
  return run(async () => {
    const result = await callBridgeCommand({
      action, phone: phone || '', deviceId: snapshot.value.deviceId || '', startedAt: call.value?.startedAt,
    })
    if (action === 'dial') return
    controlTask.value = result.taskId
    hint.value = '已发给手机，等待回执…'
    controlTimer = window.setTimeout(() => {
      controlTask.value = ''
      hint.value = '暂未收到手机回执，请在手机上确认通话状态'
    }, 8000)
  })
}
function makeDraft(id) {
  return run(async () => {
    await createCallBridgeDraft(id)
    if (draftDialog.value && !draftDialog.value.open) draftDialog.value.showModal()
  })
}
function openTicket(id) {
  if (draftDialog.value && draftDialog.value.open) draftDialog.value.close()
  emit('open-problem', id)
}
async function openDrafts() {
  try {
    await refresh()
  } catch (error) {
    hint.value = error && error.message ? error.message : '暂时无法读取预建单'
  }
  const dialog = draftDialog.value
  if (dialog && !dialog.open && typeof dialog.showModal === 'function') dialog.showModal()
}

onMounted(() => {
  let tries = 0
  const attach = () => {
    if (document.getElementById('callbridge-status-slot')) {
      docked.value = true
      return
    }
    if (tries < 12) {
      tries += 1
      window.requestAnimationFrame(attach)
    }
  }
  attach()
  refresh().catch(error => { hint.value = error && error.message ? error.message : '' })
  stopEvents = openCallBridgeEvents(() => {
    refresh().catch(error => { hint.value = error && error.message ? error.message : '' })
  })
  timer = window.setInterval(() => {
    if (document.visibilityState === 'visible') {
      refresh().catch(error => { hint.value = error && error.message ? error.message : '' })
    }
  }, 2000)
})

onUnmounted(() => {
  window.clearTimeout(controlTimer)
  if (stopEvents) stopEvents()
  if (timer) window.clearInterval(timer)
})
</script>

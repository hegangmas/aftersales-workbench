<template>
  <Teleport v-if="docked" to="#callbridge-status-slot">
    <div class="cb-status-wrap">
      <button type="button" class="cb-status" :class="online ? 'is-on' : 'is-off'" popovertarget="cb-bind-panel">
        {{ label }}
      </button>
      <button type="button" class="cb-draft-btn" @click="openDrafts">
        预建单<span v-if="pendingCount"> {{ pendingCount }}</span>
      </button>
    </div>
  </Teleport>

  <div id="cb-bind-panel" popover="auto" class="cb-popover">
    <h2 class="cb-title">工作机</h2>
    <p class="cb-meta">{{ batteryText(device) }} · {{ heartbeatText(device) }}</p>
    <p v-if="phaseText" class="cb-meta">{{ phaseText }}</p>
    <label class="cb-field">
      <span>工作机编号</span>
      <input v-model="deviceInput" type="text" maxlength="64" autocomplete="off" placeholder="例如 agent_01" />
    </label>
    <div class="cb-actions">
      <button type="button" class="btn primary btn-sm" :disabled="busy" @click="bindPhone">绑定</button>
      <button type="button" class="btn btn--soft btn-sm" :disabled="busy || !snapshot.bound" @click="unbindPhone">解除绑定</button>
    </div>
    <label class="cb-field">
      <span>拨打号码</span>
      <input v-model="dialPhone" type="tel" inputmode="tel" maxlength="20" autocomplete="off" placeholder="外呼号码" />
    </label>
    <button type="button" class="btn btn--soft btn-sm" :disabled="busy" @click="send('dial', dialPhone)">拨打</button>
    <p v-if="hint" class="cb-hint">{{ hint }}</p>
    <p class="cb-meta">把现有安卓工作机的服务地址指到本机 8000 端口，编号与这里一致。这是小样，没有语音转写。</p>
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
        <div class="cb-actions">
          <button type="button" class="btn primary btn-sm" @click="send('answer')">接听</button>
          <button type="button" class="btn btn--soft btn-sm" @click="send('hangup')">挂断</button>
        </div>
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
        <template v-if="supervisor">
          <h3 class="cb-subtitle">团队工作机</h3>
          <p v-if="!team.length" class="cb-meta">当前没有工作机在线记录。</p>
          <p v-for="item in team" :key="item.deviceId" class="cb-meta">
            {{ item.deviceId }} · {{ item.online ? '已连接' : '未连接' }} · {{ batteryText(item) }} · {{ heartbeatText(item) }}
            <span v-if="item.accountUsername"> · {{ item.accountUsername }}</span>
          </p>
        </template>
      </div>
    </form>
  </dialog>
</template>

<script setup>
import { computed, onMounted, onUnmounted, ref, watch } from 'vue'
import {
  bindCallBridge, callBridgeAudioUrl, callBridgeCommand, callBridgeDrafts, callBridgeLive, callBridgeTeam,
  createCallBridgeDraft, openCallBridgeEvents, unbindCallBridge
} from '../../api/workbench'
import { batteryText, callTypeLabel, connectionLabel, heartbeatText, ringingKey, shouldOpenRinging } from '../../callbridge/live'

const props = defineProps({
  role: { type: String, default: '' }
})
const emit = defineEmits(['open-problem'])

const snapshot = ref({ bound: false, device: null, live: null })
const drafts = ref([])
const recordings = ref([])
const team = ref([])
const deviceInput = ref('agent_01')
const dialPhone = ref('')
const hint = ref('')
const busy = ref(false)
const shownRing = ref('')
const callDialog = ref(null)
const draftDialog = ref(null)
const docked = ref(false)
let stopEvents = null
let timer = null

const supervisor = computed(() => props.role === 'admin' || props.role === 'dispatcher')
const device = computed(() => snapshot.value.device || null)
const online = computed(() => Boolean(device.value && device.value.online))
const label = computed(() => connectionLabel(snapshot.value))
const pendingCount = computed(() => drafts.value.filter(item => item.status === 'pending').length)
const call = computed(() => snapshot.value.live || null)
const callPhone = computed(() => (call.value && call.value.phone) || '')
const callHeading = computed(() => {
  if (!call.value) return '来电'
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
const phaseText = computed(() => {
  const phase = call.value && call.value.phase
  if (phase === 'ringing') return '来电振铃'
  if (phase === 'offhook') return '通话中'
  if (phase === 'dial_ack') return '外呼'
  return ''
})

watch(snapshot, value => {
  if (!shouldOpenRinging(shownRing.value, value)) return
  shownRing.value = ringingKey(value)
  const dialog = callDialog.value
  if (dialog && !dialog.open && typeof dialog.showModal === 'function') dialog.showModal()
})

async function refresh() {
  const [live, board] = await Promise.all([callBridgeLive(), callBridgeDrafts()])
  snapshot.value = live || { bound: false, device: null, live: null }
  drafts.value = (board && board.drafts) || []
  recordings.value = (board && board.recordings) || []
  if (snapshot.value.deviceId) deviceInput.value = snapshot.value.deviceId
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

function bindPhone() {
  return run(() => bindCallBridge(deviceInput.value.trim()))
}
function unbindPhone() {
  return run(() => unbindCallBridge())
}
function send(action, phone) {
  return run(() => callBridgeCommand({ action, phone: phone || '', deviceId: snapshot.value.deviceId || '' }))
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
    if (supervisor.value) {
      const result = await callBridgeTeam()
      team.value = (result && result.devices) || []
    }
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
  if (stopEvents) stopEvents()
  if (timer) window.clearInterval(timer)
})
</script>

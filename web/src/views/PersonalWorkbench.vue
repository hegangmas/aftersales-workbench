<template>
  <FieldDispatchPanel
    v-if="dispatchMode"
    :problem="problem"
    :device="device"
    :busy="busy"
    :can-process="canProcess"
    @link="$emit('link', $event)"
    @field-result="$emit('field-result', $event)"
    @dispatch-v11="$emit('dispatch-v11', $event)"
    @dispatch-panel="$emit('dispatch-panel', $event)"
    @lz-callback="$emit('lz-callback', $event)"
    @back="dispatchMode = false"
  />

  <article v-else class="wb-page">
    <div v-if="problem.devicePending" class="dup-alert" style="margin-bottom:12px;">
      <strong>设备信息待补（未补齐前禁止派单、禁止换装）</strong>
      <form v-if="!isTerminal && (canProcess || (!isEngineer && !['provider', 'oem'].includes(role)))" class="inline-bind" @submit.prevent="submitBind">
        <input v-model="bindSn" class="text-input" placeholder="输入已核实的桩SN（如 SIM-AC-001）" required>
        <button class="btn primary btn-sm" type="submit" :disabled="busy || !bindSn.trim()">补齐设备档案</button>
      </form>
    </div>

    <div v-if="deviceLoading && !device" class="skel" aria-busy="true"></div>
    <p v-if="refreshNote" role="status" class="stage-note">{{ refreshNote }}</p>
    <p v-if="handlingDenied" role="status" class="permission-note">{{ handlingDenied }}</p>
    <p v-if="inlineNotice" role="status" class="stage-note">{{ inlineNotice }}</p>

    <header class="ws-head">
      <h2>受理工作台</h2>
      <span class="tk-no mono">{{ number }}</span>
      <span class="mini-tag info handle-capsule" :title="handleTitle">第 {{ handleCount }} 次</span>
      <span v-if="problem.grade" class="mini-tag">判定 {{ problem.grade }} 级</span>
      <button type="button" class="btn secondary btn-sm" @click="$emit('go-device', problem.device)">同桩历史 {{ problem.samePileCount || 0 }}</button>
      <button type="button" class="btn secondary btn-sm">通话记录 {{ problem.callRecordCount || 0 }}</button>
      <span class="status" :class="currentStatus.tone"><i></i>{{ currentStatus.label }}</span>
      <span class="mini-tag" :class="mark.tone">{{ mark.label }}</span>
      <button
        v-if="problem.originTicketNo"
        type="button"
        class="link"
        @click="$emit('open', problem.originTicketNo)"
      >原单 {{ problem.originTicketNo }}</button>
      <span v-if="progressModel.anomaly && progressModel.anomaly !== '已取消'" class="mini-tag danger">{{ progressModel.anomaly }}</span>
      <span style="flex:1;"></span>
      <span v-if="problem.lastRepairSummary" class="ws-last-repair muted">
        上次报修：{{ dateLabel(problem.lastRepairSummary.createdAt).slice(5, 16) }} ·
        {{ problem.lastRepairSummary.owner || '未知' }} ·
        {{ problem.lastRepairSummary.lastConclusion || problem.lastRepairSummary.title }}
      </span>
      <button type="button" class="btn secondary btn-sm" @click="$emit('back')">← 返回</button>
    </header>

    <WorkbenchProgressBar :problem="problem" />
    <WorkbenchOthersSummary :problem="problem" @open="$emit('open', $event)" />
    <WorkbenchTimeBar :problem="problem" @open="$emit('open', $event)" />

    <div class="ws-cols">
      <!-- 左栏：桩信息 + 通话跟进 + 证据录音折叠 -->
      <div class="ws-col">
        <section class="panel">
          <div class="ws-card-hd">
            <h3>桩信息</h3>
            <button
              type="button"
              class="btn btn--soft btn-xs nowrap"
              :disabled="busy || !problem.device || refreshingDevice"
              @click="refreshDeviceTelemetry"
            >{{ refreshingDevice ? '查询中...' : '⟳ 一键查询' }}</button>
          </div>
          <div class="ws-sub-tags">
            <span class="mini-tag info mono">{{ problem.device || '待补SN' }}</span>
            <span class="muted">{{ device?.model || '—' }}</span>
          </div>
          <p v-if="(problem.openRelatedTickets || []).length" class="stage-note">同桩还有 {{ problem.openRelatedTickets.length }} 张未闭环工单。</p>

          <dl class="ws-kv">
            <dt>安装日期</dt><dd>{{ device?.installedAt || '—' }}</dd>
            <dt>品牌</dt><dd>{{ device?.pileBrand || '—' }}</dd>
            <dt>型号</dt><dd>{{ device?.model || '—' }}</dd>
            <dt>项目令号</dt><dd>{{ device?.projectCode || problem.projectCode || '—' }}</dd>
            <dt>整装料号</dt><dd>{{ device?.assemblyPartNo || '—' }}</dd>
            <dt>SIM</dt><dd>{{ device?.simNo || '—' }}<span v-if="device?.simExpiresAt" class="muted"> · 至 {{ device.simExpiresAt }}</span></dd>
            <dt>质保状态</dt>
            <dd>
              {{ device?.warrantyStatus || '—' }}
              <span v-if="device?.warrantyUntil" class="muted">· 至 {{ device.warrantyUntil }}</span>
            </dd>
            <dt>安装地址</dt>
            <dd>
              <template v-if="editingProfile === 'siteAddress'">
                <div class="inline-edit-box">
                  <input v-model="editProfileVal" class="text-input input-xs" maxlength="200">
                  <button type="button" class="btn primary btn-xs" @click="saveProfileEdit('siteAddress')">保存</button>
                  <button type="button" class="btn secondary btn-xs" @click="editingProfile = ''">取消</button>
                </div>
              </template>
              <template v-else>
                <span>{{ device?.siteAddress || '—' }}</span>
                <button v-if="canEditDevice" type="button" class="pencil-btn" title="修改安装地址" @click="startProfileEdit('siteAddress', device?.siteAddress)">✎</button>
              </template>
            </dd>
            <dt>程序版本</dt>
            <dd :class="{ muted: deviceLoading || !device?.firmwareVersion }">
              {{ deviceLoading ? '加载中…' : (device?.firmwareVersion || ('上次同步失败 · ' + (device?.observedAt || '待查询'))) }}
            </dd>
            <dt>SIM 到期</dt>
            <dd :class="{ muted: deviceLoading || !device?.simExpiresAt }">{{ deviceLoading ? '加载中…' : (device?.simExpiresAt || '自动获取失败 · 待查询') }}</dd>
            <dt>在线状态</dt>
            <dd :class="{ muted: deviceLoading || !device?.onlineStatus }">
              {{ deviceLoading ? '加载中…' : (device?.onlineStatus || '待查询') }}
              <span v-if="!deviceLoading && device?.realtimeTelemetry" class="muted">· {{ device.realtimeTelemetry }}</span>
            </dd>
          </dl>
          <p v-if="deviceLoading && !device" class="skel" aria-hidden="true"></p>
          <p class="muted">
            <button v-if="device?.deepLinks?.mesBatch" type="button" class="btn secondary btn-sm" @click="openLink(device.deepLinks.mesBatch)">MES</button>
            <button v-if="device?.deepLinks?.installOrder" type="button" class="btn secondary btn-sm" @click="openLink(device.deepLinks.installOrder)">智享乐装</button>
          </p>
          <p v-if="deviceError" class="muted" style="margin-top:8px;">{{ deviceError }}</p>
        </section>

        <WorkbenchEvidenceFold
          :problem="problem"
          :call-recordings="callRecordings"
          :busy="busy"
          :can-process="canProcess"
          :is-engineer="isEngineer"
          @add-evidence="$emit('add-evidence', $event)"
          @assess="$emit('assess', $event)"
        />
      </div>

      <!-- 中栏：工单信息 + 吸底动作面板 -->
      <div class="ws-col">
        <section class="panel">
          <div class="ws-card-hd">
            <h3>工单信息</h3>
            <span class="muted">修改会记入审计</span>
          </div>
          <dl class="ws-kv">
            <dt>工单号</dt><dd class="mono">{{ number }}</dd>
            <dt>故障大类</dt>
            <dd>
              <template v-if="editingField === 'category'">
                <div class="inline-edit-box">
                  <select v-model="editCategory" class="text-input input-xs">
                    <option v-for="cat in SOP_CATEGORIES" :key="cat" :value="cat">{{ cat }}</option>
                  </select>
                  <button type="button" class="btn primary btn-xs" :disabled="busy" @click="saveTicketField('category')">保存</button>
                  <button type="button" class="btn secondary btn-xs" @click="editingField = ''">取消</button>
                </div>
              </template>
              <template v-else>
                <span>{{ problem.category || '无法充电·桩体' }}</span>
                <button v-if="canProcess" type="button" class="pencil-btn" title="修改故障大类（联动右侧SOP）" @click="startTicketEdit('category')">✎</button>
                <span v-if="lastFieldEdit" class="mod-by">{{ lastFieldEdit }}</span>
              </template>
            </dd>
            <dt>故障节点</dt><dd>{{ problem.symptomTags || problem.category || '—' }}</dd>
            <dt>紧急度</dt>
            <dd>
              <template v-if="editingField === 'urgency'">
                <div class="inline-edit-box">
                  <select v-model="editUrgency" class="text-input input-xs">
                    <option v-for="u in URGENCY_OPTIONS" :key="u.value" :value="u.value">{{ u.label }}</option>
                  </select>
                  <button type="button" class="btn primary btn-xs" :disabled="busy" @click="saveTicketField('urgency')">保存</button>
                  <button type="button" class="btn secondary btn-xs" @click="editingField = ''">取消</button>
                </div>
              </template>
              <template v-else>
                <span class="mini-tag" :class="urgencyMeta.tone">{{ urgencyMeta.label }}</span>
                <button v-if="canProcess" type="button" class="pencil-btn" title="修改紧急度" @click="startTicketEdit('urgency')">✎</button>
              </template>
            </dd>
            <dt>SLA</dt>
            <dd>
              <span class="mini-tag info">{{ customerTypeText }}</span>
              <span>{{ device?.slaMinutes || problem.slaMinutes || '—' }} 分钟</span>
              <span v-if="sla" class="sla-chip" :class="sla.overdue ? 'is-over' : 'is-ok'">{{ sla.text }}</span>
              <span v-else class="sla-chip is-done">已完结</span>
            </dd>
            <dt>处理人</dt>
            <dd class="ws-handler-cell">
              <span class="avatar mini teal">{{ initial(ownerText) }}</span>
              <span>{{ ownerText }}</span>
              <span v-if="problem.acceptedAt" class="muted">{{ dateLabel(problem.acceptedAt).slice(5, 16) }} 接单</span>
              <button v-if="unowned && !isTerminal" type="button" class="btn primary btn-xs" :disabled="busy" @click="$emit('assign-v11', '')">承接处理</button>
            </dd>
            <dt class="archive-skip">客户档案</dt>
            <dd class="archive-line">
              <span>客户档案：{{ customerShortName }} · {{ customerTypeText }} · </span>
              <button
                type="button"
                class="btn btn--link"
                :disabled="!problem.device"
                @click="problem.device && $emit('go-device', problem.device)"
              >查档 ›</button>
            </dd>
            <dt>描述</dt>
            <dd>
              <template v-if="editingField === 'description'">
                <div class="stack-form" style="gap:6px;">
                  <textarea v-model="editDesc" class="text-area" rows="2" maxlength="1000"></textarea>
                  <div style="display:flex;gap:6px;">
                    <button type="button" class="btn primary btn-xs" :disabled="busy" @click="saveTicketField('description')">保存</button>
                    <button type="button" class="btn secondary btn-xs" @click="editingField = ''">取消</button>
                  </div>
                </div>
              </template>
              <template v-else>
                <span>{{ problem.description }}</span>
                <button v-if="canProcess" type="button" class="pencil-btn" title="修改描述" @click="startTicketEdit('description')">✎</button>
              </template>
            </dd>
          </dl>
        </section>

        <WorkbenchActionPanel
          v-model:active-tool="activeTool"
          :problem="problem"
          :draft="draft"
          :assignees="assignees"
          :evidence-labels="evidenceLabels"
          :missing-required-labels="missingRequiredLabels"
          :busy="busy"
          :can-process="canProcess"
          :field-in-progress="fieldInProgress"
          :can-dispatch="canDispatch"
          :can-assign-others="canAssignOthers"
          :can-exempt="canExempt"
          :device="device"
          :can-accept="canAccept"
          :unowned="unowned"
          :is-terminal="isTerminal"
          @open-dispatch="dispatchMode = true"
          @save-note="$emit('save-note')"
          @handoff="$emit('handoff')"
          @suspend="$emit('suspend', $event)"
          @quick-close="$emit('quick-close', $event)"
          @escalate="$emit('escalate', $event)"
          @accept-v11="$emit('accept-v11', $event)"
          @reopen-v11="$emit('reopen-v11', $event)"
          @cancel-v11="$emit('cancel-v11', $event)"
        />
        <section class="panel">
          <div class="ws-card-hd">
            <h3>最近跟进与流转</h3>
            <button v-if="canProcess" type="button" class="btn btn--soft btn-xs" @click="activeTool = 'note'">写跟进</button>
          </div>
          <ul v-if="followupList.length" class="ws-timeline">
            <li v-for="(act, idx) in followupList" :key="idx">
              <span class="mono muted">{{ dateLabel(act.createdAt).slice(5, 16) }}</span>
              <span>{{ act.note || act.action }}</span>
              <span class="muted">· {{ act.actor }}</span>
            </li>
          </ul>
          <p v-else class="muted">暂无跟进记录。</p>
        </section>
      </div>

      <WorkbenchSopSidebar
        :problem="problem"
        :history="history"
        :missing-required-labels="missingRequiredLabels"
        :can-see-device="canSeeDevice"
        @open="$emit('open', $event)"
        @go-device="$emit('go-device', $event)"
        @go-knowledge="$emit('go-knowledge')"
      />
    </div>
  </article>
</template>

<script setup>
import { computed, ref, watch } from 'vue'
import FieldDispatchPanel from '../components/FieldDispatchPanel.vue'
import WorkbenchActionPanel from '../components/workbench/WorkbenchActionPanel.vue'
import WorkbenchEvidenceFold from '../components/workbench/WorkbenchEvidenceFold.vue'
import WorkbenchOthersSummary from '../components/workbench/WorkbenchOthersSummary.vue'
import WorkbenchProgressBar from '../components/workbench/WorkbenchProgressBar.vue'
import WorkbenchSopSidebar from '../components/workbench/WorkbenchSopSidebar.vue'
import WorkbenchTimeBar from '../components/workbench/WorkbenchTimeBar.vue'
import { findProblems, lookupDevice, updateProfileField } from '../api/workbench'
import {
  SOP_CATEGORIES, URGENCY_OPTIONS, buildEightStepProgress, dateLabel,
  customerTypeLabel, displayStatus, evidenceTypeLabel, handleCountTitle, initial, isUnowned,
  orderNumber, slaPresentation, summarizeHandleCount, ticketMark, urgencyPresentation
} from '../status'

const props = defineProps({
  problem: { type: Object, required: true },
  draft: { type: Object, required: true },
  account: { type: Object, default: null },
  busy: Boolean,
  canProcess: Boolean,
  canHandoff: Boolean,
  fieldInProgress: Boolean,
  handlingDenied: { type: String, default: '' },
  nextAction: { type: String, default: '' },
  refreshNote: { type: String, default: '' },
  assignees: { type: Array, default: () => [] },
  evidenceLabels: { type: Object, required: true }
})

const emit = defineEmits([
  'back', 'open', 'claim', 'save-note', 'save-schedule', 'begin-callback', 'save-outcome',
  'handoff', 'withdraw', 'link', 'field-result', 'suspend', 'quick-close', 'escalate',
  'add-evidence', 'assess', 'go-device', 'go-knowledge', 'update-fields',
  'bind-device', 'assign-v11', 'dispatch-v11', 'dispatch-panel', 'lz-callback', 'accept-v11', 'reopen-v11', 'cancel-v11'
])

const dispatchMode = ref(false)
const activeTool = ref('')
const bindSn = ref('')
const refreshingDevice = ref(false)
const inlineNotice = ref('')
const editingField = ref('')
const editCategory = ref('')
const editUrgency = ref('none')
const editDesc = ref('')
const editingProfile = ref('')
const editProfileVal = ref('')

const perms = computed(() => props.account?.permissions || [])
const role = computed(() => props.account?.role || '')
const isEngineer = computed(() => role.value === 'engineer')
const canEditDevice = computed(() => perms.value.includes('action.device-edit'))
const canDispatch = computed(() => perms.value.includes('action.dispatch'))
const canAssignOthers = computed(() => perms.value.includes('action.assign-others'))
const canExempt = computed(() => perms.value.includes('action.evidence-exempt'))
const canAccept = computed(() => ['admin', 'dispatcher', 'quality'].includes(role.value))
const canSeeDevice = computed(() => !['engineer', 'provider', 'oem'].includes(role.value))

const number = computed(() => orderNumber(props.problem))
const currentStatus = computed(() => displayStatus(props.problem))
const progressModel = computed(() => buildEightStepProgress(props.problem))
const unowned = computed(() => isUnowned(props.problem))
const ownerText = computed(() => unowned.value ? '待分配' : props.problem.owner)
const isTerminal = computed(() => ['closed', 'cancelled', 'resolved'].includes(props.problem.state))
const sla = computed(() => slaPresentation(props.problem.slaDueAt, props.problem.state, props.problem.acceptedAt))
const urgencyMeta = computed(() => urgencyPresentation(props.problem.urgency))
const mark = computed(() => ticketMark(props.problem))
const handleSummary = computed(() => {
  if (Array.isArray(props.problem.handleBreakdown) || Number.isFinite(Number(props.problem.handleCount))) {
    return {
      handleCount: Number(props.problem.handleCount || 0),
      handleBreakdown: props.problem.handleBreakdown || []
    }
  }
  return summarizeHandleCount(props.problem.activities)
})
const handleCount = computed(() => handleSummary.value.handleCount)
const handleTitle = computed(() => handleCountTitle(handleSummary.value.handleBreakdown))
const customerShortName = computed(() => device.value?.customerName || '—')
const customerTypeText = computed(() => customerTypeLabel(device.value?.customerType))

const lastFieldEdit = computed(() => {
  const acts = (props.problem.activities || []).filter(a => a.action === 'edit_field')
  if (!acts.length) return ''
  const last = acts[acts.length - 1]
  return `${last.actor} ${dateLabel(last.createdAt).slice(11, 16)} 改`
})
const followupList = computed(() => (props.problem.activities || []).filter(a => ['followup', 'create', 'assign'].includes(a.action)).slice(-5).reverse())
const missingRequiredLabels = computed(() => {
  const req = props.problem.sop?.requiredEvidence || []
  const have = new Set((props.problem.evidences || []).map(e => e.evidenceType))
  return req.filter(code => !have.has(code)).map(code => evidenceTypeLabel(code) || code)
})

const device = ref(null)
const deviceLoading = ref(false)
const history = ref([])
const deviceError = ref('')
const callRecordings = computed(() => (Array.isArray(device.value?.callRecordings) ? device.value.callRecordings : []))

let reqSeq = 0
async function loadRelated() {
  const id = props.problem.id
  const code = props.problem.device
  const cur = ++reqSeq
  if (!code) {
    device.value = null
    history.value = []
    deviceError.value = ''
    deviceLoading.value = false
    return
  }
  deviceLoading.value = true
  deviceError.value = ''
  await Promise.all([
    lookupDevice(code)
      .then(data => { if (cur === reqSeq) device.value = data })
      .catch(err => {
        if (cur !== reqSeq) return
        deviceError.value = err?.status === 404 ? '未找到该设备记录' : '设备档案暂不可用'
      })
      .finally(() => { if (cur === reqSeq) deviceLoading.value = false }),
    findProblems(code)
      .then(data => { if (cur === reqSeq) history.value = (Array.isArray(data) ? data : []).filter(item => item.id !== id).slice(0, 5) })
      .catch(() => {})
  ])
}

async function refreshDeviceTelemetry() {
  if (!props.problem.device) return
  refreshingDevice.value = true
  try {
    device.value = await lookupDevice(props.problem.device)
    inlineNotice.value = '设备实时状态已向平台刷新。'
  } finally {
    refreshingDevice.value = false
  }
}

watch(() => [props.problem.id, props.problem.device], () => {
  dispatchMode.value = false
  activeTool.value = ''
  editingField.value = ''
  editingProfile.value = ''
  loadRelated()
}, { immediate: true })

function startTicketEdit(field) {
  editingField.value = field
  editCategory.value = props.problem.category || SOP_CATEGORIES[0]
  editUrgency.value = props.problem.urgency === 'normal' ? 'medium' : (props.problem.urgency || 'none')
  editDesc.value = props.problem.description || ''
}

function saveTicketField(field) {
  const payload = {}
  if (field === 'category') payload.category = editCategory.value
  if (field === 'urgency') payload.urgency = editUrgency.value
  if (field === 'description') payload.description = editDesc.value
  editingField.value = ''
  emit('update-fields', payload)
}

function startProfileEdit(field, curVal) {
  editingProfile.value = field
  editProfileVal.value = curVal || ''
}

async function saveProfileEdit(field) {
  if (!props.problem.device) return
  inlineNotice.value = ''
  try {
    await updateProfileField(props.problem.device, field, editProfileVal.value)
    editingProfile.value = ''
    await loadRelated()
    inlineNotice.value = '档案字段已保存并写入审计记录。'
  } catch (err) {
    inlineNotice.value = err?.message || '档案保存失败'
  }
}

function openLink(url) {
  if (url) window.open(url, '_blank', 'noopener')
}
function submitBind() {
  emit('bind-device', bindSn.value.trim())
  bindSn.value = ''
}
</script>

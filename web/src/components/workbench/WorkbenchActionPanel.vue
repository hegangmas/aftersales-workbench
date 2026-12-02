<template>
  <!-- 紧凑吸底动作条 -->
  <section v-if="!isTerminal" class="panel ws-sticky-actions">
    <div class="ws-action-row">
      <button v-if="canDispatch" type="button" class="btn primary" :disabled="busy || problem.devicePending" @click="toggleTool('dispatch')">派单至智享乐装 · 需补 {{ evidenceGap.length }} 项凭证</button>
      <button type="button" class="btn btn--soft" :disabled="busy || !canProcess" @click="toggleTool('note')">写跟进</button>
      <button v-if="canAssignOthers" type="button" class="btn btn--soft" :disabled="busy || (!canProcess && !unowned)" @click="toggleTool('assign')">转派</button>
      <button type="button" class="btn secondary" :disabled="busy || !canProcess" @click="toggleTool('suspend')">挂起</button>
      <button type="button" class="btn secondary" :disabled="busy || !canProcess" @click="toggleTool('quick')">快通道结案</button>
      <button v-if="canAssignOthers" type="button" class="btn secondary" :disabled="busy || !canProcess" @click="toggleTool('escalate')">SLA升级/妥协</button>
      <button v-if="canCancel" type="button" class="btn secondary" :disabled="busy" @click="toggleTool('cancel')">取消工单</button>
    </div>

    <div v-if="activeTool && activeTool !== 'dispatch' && activeTool !== 'quick'" class="ws-tool-drawer">
      <form v-if="activeTool === 'note'" class="stack-form" @submit.prevent="$emit('save-note')">
        <label class="field-label" for="note">保存跟进记录</label>
        <textarea id="note" :value="draft.note" class="text-area" maxlength="1500" placeholder="记录通话确认情况、排查动作与下一步计划" @input="updateDraft('note', $event.target.value)"></textarea>
        <button class="btn primary btn-sm" type="submit" :disabled="busy || !String(draft.note || '').trim()">提交保存</button>
      </form>

      <form v-else-if="activeTool === 'assign'" class="stack-form" @submit.prevent="$emit('handoff')">
        <label class="field-label" for="handoff-target">转派给</label>
        <select id="handoff-target" :value="draft.handoffTarget" class="text-input" required @change="updateDraft('handoffTarget', $event.target.value)">
          <option value="" disabled>请选择在岗人员</option>
          <option v-for="item in assignees" :key="item.username" :value="item.username">{{ item.username }} · {{ roleLabel(item.role) }}</option>
        </select>
        <label class="field-label" for="handoff-reason">转派说明</label>
        <textarea id="handoff-reason" :value="draft.handoffReason" class="text-area" maxlength="500" @input="updateDraft('handoffReason', $event.target.value)"></textarea>
        <button class="btn primary btn-sm" type="submit" :disabled="busy || !draft.handoffTarget || (!unowned && !String(draft.handoffReason || '').trim())">确认转派</button>
      </form>

      <form v-else-if="activeTool === 'cancel'" class="stack-form" @submit.prevent="submitCancel">
        <label class="field-label" for="cancel-reason">取消原因</label>
        <textarea id="cancel-reason" v-model="cancelReason" class="text-area" maxlength="500" placeholder="请填写取消原因（必填）" required></textarea>
        <button class="btn primary btn-sm" type="submit" :disabled="busy || !cancelReason.trim()">确认取消</button>
      </form>

    </div>

    <DispatchCredentialPanel
        v-if="activeTool === 'dispatch'"
        :problem="problem"
        :device="device"
        :busy="busy"
        :gap="evidenceGap"
        :can-exempt="canExempt"
        @close="emit('update:activeTool', '')"
        @add-evidence="$emit('add-evidence', $event)"
        @submit="$emit('dispatch-panel', $event)"
      />

    <dialog v-if="activeTool === 'quick'" ref="quickDlg" class="modal-card narrow" aria-labelledby="quick-title" closedby="any" @close="emit('update:activeTool', '')">
          <form @submit.prevent="submitQuickPanel">
            <div class="modal-head">
              <h1 id="quick-title">快通道结案 · {{ problem.ticketNo || problem.id }}</h1>
              <button class="btn secondary btn-sm" type="button" @click="quickDlg.close()">关闭</button>
            </div>
            <p class="amber-hint">快通道结案不校验证据，只记录处理结果。适用于电话或远程即可解决的简单工单。</p>
            <label class="field-label req" for="quick-record">问题处理记录</label>
            <textarea id="quick-record" v-model="quickRecord" class="text-area" maxlength="1000" required placeholder="例如：电话指导客户断电后恢复充电" autofocus></textarea>
            <p class="field-label">是否闭环</p>
            <div class="yesno">
              <button type="button" class="btn secondary" :aria-pressed="quickClosed" @click="quickClosed = true">是，闭环</button>
              <button type="button" class="btn secondary" :aria-pressed="!quickClosed" @click="quickClosed = false">否，转跟进</button>
            </div>
            <div class="modal-foot">
              <button class="btn secondary" type="button" @click="quickDlg.close()">取消</button>
              <button class="btn primary" type="submit" :disabled="busy || !quickRecord.trim()">提交</button>
            </div>
          </form>
    </dialog>

      <WorkflowExtras
        v-if="activeTool === 'suspend' || activeTool === 'escalate'"
        :mode="activeTool"
        :problem="problem"
        :busy="busy"
        :can-process="canProcess"
        :field-in-progress="fieldInProgress"
        :evidence-labels="evidenceLabels"
        :close-blocked="false"
        @suspend="$emit('suspend', $event)"
        @quick-close="onQuickClose"
        @escalate="$emit('escalate', $event)"
      />
  </section>

  <!-- 待验收状态专属验收闭环卡 -->
  <section v-if="problem.state === 'pending_accept' && canAccept" class="panel accept-card">
    <h3>待验收闭环</h3>
    <p class="muted">换装/换件工单须完成旧件编号登记后方可闭环。</p>
    <div v-if="missingRequiredLabels.length && !exemptChecked" class="gap-note" style="margin-bottom:8px;">
      ⚠ 必传证据缺「{{ missingRequiredLabels.join('、') }}」，验收闭环已拦截。
    </div>
    <div v-if="missingRequiredLabels.length && canExempt" class="inset" style="margin-bottom:8px;">
      <label class="sop-check">
        <input v-model="exemptChecked" type="checkbox">
        <span>特殊豁免必传证据（管理员/调度专属）</span>
      </label>
      <input
        v-if="exemptChecked"
        v-model="exemptReason"
        class="text-input input-xs"
        style="margin-top:6px;"
        maxlength="500"
        placeholder="请填写特殊豁免原因（必填）"
      >
    </div>
    <form class="stack-form" @submit.prevent="submitAccept(true)">
      <label class="field-label" for="old-part-no">旧件编号（换装/换件必填）</label>
      <input id="old-part-no" v-model="oldPartNo" class="text-input" placeholder="如 OP-20261125-01">
      <label class="field-label" for="accept-note">验收意见</label>
      <input id="accept-note" v-model="acceptNote" class="text-input" placeholder="核对完工回传与旧件后确认闭环" required>
      <div class="quick-bar" style="margin-top:6px;padding-top:0;border:0;">
        <button class="btn primary" type="submit" :disabled="busy || closeBlocked">验收通过并闭环</button>
        <button class="btn secondary" type="button" :disabled="busy || !acceptNote.trim()" @click="submitAccept(false)">驳回至处理中</button>
      </div>
    </form>
  </section>

  <section v-if="['closed', 'resolved'].includes(problem.state)" class="panel">
    <form class="inline-bind" @submit.prevent="submitReopen">
      <input v-model="reopenReason" class="text-input" placeholder="已闭环终态 · 如复发请填写重开原因生成二次来电单" required>
      <button class="btn secondary" type="submit" :disabled="busy || !reopenReason.trim()">重开新单</button>
    </form>
  </section>
</template>

<script setup>
import { computed, nextTick, ref, watch } from 'vue'
import WorkflowExtras from '../WorkflowExtras.vue'
import DispatchCredentialPanel from './DispatchCredentialPanel.vue'
import { dispatchEvidenceGap } from '../../status'
import { roleLabel } from '../../status'

const props = defineProps({
  problem: { type: Object, required: true },
  device: { type: Object, default: null },
  draft: { type: Object, required: true },
  assignees: { type: Array, default: () => [] },
  evidenceLabels: { type: Object, required: true },
  missingRequiredLabels: { type: Array, default: () => [] },
  activeTool: { type: String, default: '' },
  busy: Boolean,
  canProcess: Boolean,
  fieldInProgress: Boolean,
  canDispatch: Boolean,
  canAssignOthers: Boolean,
  canExempt: Boolean,
  canAccept: Boolean,
  unowned: Boolean,
  isTerminal: Boolean
})

const emit = defineEmits([
  'update:activeTool', 'open-dispatch', 'save-note', 'handoff', 'add-evidence', 'dispatch-panel',
  'suspend', 'quick-close', 'escalate', 'accept-v11', 'reopen-v11', 'cancel-v11'
])

function prefillOldPartNo() {
  return props.problem?.oldPartNo || (props.problem?.fieldOrders && props.problem.fieldOrders[0]?.oldPartNo) || ''
}

const quickDlg = ref(null)
watch(() => props.activeTool, async (tool) => {
  if (tool !== 'quick') return
  await nextTick()
  if (quickDlg.value && !quickDlg.value.open) quickDlg.value.showModal()
})
const exemptChecked = ref(false)
const exemptReason = ref('')
const oldPartNo = ref(prefillOldPartNo())
const acceptNote = ref('')
const reopenReason = ref('')
const cancelReason = ref('')
const quickRecord = ref('')
const quickClosed = ref(true)
const evidenceGap = computed(() => dispatchEvidenceGap(props.problem))

const canCancel = computed(() => ['pending_assign', 'suspended'].includes(props.problem.state) && (props.canAssignOthers || props.canProcess))

const closeBlocked = computed(() => {
  if (!props.missingRequiredLabels.length) return false
  if (props.canExempt && exemptChecked.value && exemptReason.value.trim().length > 0) return false
  return true
})

watch(() => [props.problem.id, props.problem.state], () => {
  exemptChecked.value = false
  exemptReason.value = ''
  acceptNote.value = ''
  oldPartNo.value = prefillOldPartNo()
  cancelReason.value = ''
})

watch(() => [props.problem.oldPartNo, props.problem.fieldOrders?.[0]?.oldPartNo], () => {
  if (!oldPartNo.value) {
    oldPartNo.value = prefillOldPartNo()
  }
})

function toggleTool(tool) {
  emit('update:activeTool', props.activeTool === tool ? '' : tool)
}

function updateDraft(key, value) {
  Object.assign(props.draft, { [key]: value })
}

function onQuickClose(form) {
  emit('quick-close', {
    ...form,
    exemptReason: exemptChecked.value ? exemptReason.value.trim() : ''
  })
}

function submitAccept(approved) {
  emit('accept-v11', {
    approved,
    note: acceptNote.value.trim() || (approved ? '验收通过' : '验收驳回'),
    oldPartNo: oldPartNo.value.trim(),
    exemptReason: approved && exemptChecked.value ? exemptReason.value.trim() : ''
  })
}

function submitReopen() {
  emit('reopen-v11', reopenReason.value.trim())
  reopenReason.value = ''
}

function submitQuickPanel() {
  if (quickClosed.value) {
    emit('quick-close', {
      note: quickRecord.value.trim(),
      evidenceSource: 'platform',
      evidence: quickRecord.value.trim(),
      exemptReason: ''
    })
    return
  }
  updateDraft('note', quickRecord.value.trim())
  emit('save-note')
}

function submitCancel() {
  emit('cancel-v11', cancelReason.value.trim())
  cancelReason.value = ''
}
</script>

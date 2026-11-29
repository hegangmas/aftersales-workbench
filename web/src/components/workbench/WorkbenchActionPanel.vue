<template>
  <!-- 紧凑吸底动作条 -->
  <section v-if="!isTerminal" class="panel ws-sticky-actions">
    <div class="ws-action-row">
      <button type="button" class="btn primary" :disabled="busy || !canProcess" @click="toggleTool('note')">保存跟进</button>
      <button v-if="canAssignOthers" type="button" class="btn soft" :disabled="busy || !canProcess" @click="toggleTool('assign')">转派处理</button>
      <button v-if="canDispatch" type="button" class="btn soft" :disabled="busy || problem.devicePending" @click="$emit('open-dispatch')">去派单（乐装）</button>
      <button type="button" class="btn secondary" :disabled="busy || !canProcess" @click="toggleTool('remote')">挂起 / 快通道</button>
    </div>

    <div v-if="activeTool" class="ws-tool-drawer">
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
        <button class="btn primary btn-sm" type="submit" :disabled="busy || !draft.handoffTarget || !String(draft.handoffReason || '').trim()">确认转派</button>
      </form>

      <div v-else-if="activeTool === 'remote'">
        <div v-if="missingRequiredLabels.length && !exemptChecked" class="gap-note" style="margin-bottom:10px;">
          ⚠ 必传证据缺「{{ missingRequiredLabels.join('、') }}」，快通道结案已拦截。
        </div>
        <div v-if="missingRequiredLabels.length && canExempt" class="inset" style="margin-bottom:10px;">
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
            placeholder="请填写特殊豁免原因（必填，写入工单审计）"
          >
        </div>
        <WorkflowExtras
          :problem="problem"
          :busy="busy"
          :can-process="canProcess"
          :field-in-progress="fieldInProgress"
          :evidence-labels="evidenceLabels"
          :close-blocked="closeBlocked"
          @suspend="$emit('suspend', $event)"
          @quick-close="onQuickClose"
          @escalate="$emit('escalate', $event)"
        />
      </div>
    </div>
  </section>

  <!-- 待验收状态专属验收闭环卡 -->
  <section v-if="problem.state === 'pending_accept' && canProcess" class="panel accept-card">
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
        <button class="btn secondary" type="button" :disabled="busy" @click="submitAccept(false)">驳回至处理中</button>
      </div>
    </form>
  </section>

  <section v-if="isTerminal" class="panel">
    <form class="inline-bind" @submit.prevent="submitReopen">
      <input v-model="reopenReason" class="text-input" placeholder="已闭环终态 · 如复发请填写重开原因生成二次来电单" required>
      <button class="btn secondary" type="submit" :disabled="busy || !reopenReason.trim()">重开新单</button>
    </form>
  </section>
</template>

<script setup>
import { computed, ref, watch } from 'vue'
import WorkflowExtras from '../WorkflowExtras.vue'
import { roleLabel } from '../../status'

const props = defineProps({
  problem: { type: Object, required: true },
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
  isTerminal: Boolean
})

const emit = defineEmits([
  'update:activeTool', 'open-dispatch', 'save-note', 'handoff',
  'suspend', 'quick-close', 'escalate', 'accept-v11', 'reopen-v11'
])

const exemptChecked = ref(false)
const exemptReason = ref('')
const oldPartNo = ref('')
const acceptNote = ref('')
const reopenReason = ref('')

const closeBlocked = computed(() => {
  if (!props.missingRequiredLabels.length) return false
  if (props.canExempt && exemptChecked.value && exemptReason.value.trim().length > 0) return false
  return true
})

watch(() => props.problem.id, () => {
  exemptChecked.value = false
  exemptReason.value = ''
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
</script>

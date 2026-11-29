<template>
  <section class="panel device-audit-bar" aria-label="档案维护与变更申请">
    <div class="audit-bar-head">
      <div>
        <h3>档案直改与变更申请</h3>
        <p class="muted">客户名称、联系人、电话、安装地址支持授权直改并留痕；SN 换绑与质保异议走申请留痕。</p>
      </div>
      <div class="audit-bar-actions">
        <button v-if="canEditDevice" type="button" class="btn btn--soft btn-sm" @click="editOpen = !editOpen">
          {{ editOpen ? '收起直改' : '✎ 修改客户4项档案' }}
        </button>
        <button type="button" class="btn btn--secondary btn-sm" @click="reqOpen = !reqOpen">
          {{ reqOpen ? '收起申请' : '🔒 换绑 SN / 质保异议申请' }}
        </button>
        <button type="button" class="btn btn--secondary btn-sm" @click="toggleAudit">
          {{ auditOpen ? '收起留痕' : '查看留痕与申请记录' }}
        </button>
      </div>
    </div>

    <p v-if="notice" class="stage-note" style="margin-top:10px;">{{ notice }}</p>
    <p v-if="err" class="permission-note" style="margin-top:10px;">{{ err }}</p>

    <!-- B1 4 字段直改 -->
    <div v-if="editOpen && canEditDevice" class="inset audit-panel-box">
      <div class="audit-field-grid">
        <div v-for="f in editableFields" :key="f.key" class="audit-field-row">
          <label :for="'dev-edit-' + f.key">{{ f.label }}</label>
          <input :id="'dev-edit-' + f.key" v-model="drafts[f.key]" class="text-input input-xs" maxlength="200">
          <button type="button" class="btn primary btn-xs" :disabled="saving" @click="saveField(f.key)">保存</button>
        </div>
      </div>
    </div>

    <!-- B1 换绑 / 质保异议轻量申请 -->
    <form v-if="reqOpen" class="inset audit-panel-box stack-form" @submit.prevent="submitRequest">
      <div class="audit-req-row">
        <select v-model="reqForm.requestType" class="text-input input-xs">
          <option value="rebind_sn">SN 换绑申请</option>
          <option value="warranty_dispute">质保期异议申请</option>
        </select>
        <input
          v-model="reqForm.proposedValue"
          class="text-input input-xs"
          maxlength="120"
          :placeholder="reqForm.requestType === 'rebind_sn' ? '输入新桩 SN' : '输入建议质保到期日或说明'"
          required
        >
      </div>
      <textarea
        v-model="reqForm.reason"
        class="text-area"
        rows="2"
        maxlength="500"
        placeholder="填写换绑或质保异议依据（一期落申请单留痕）"
        required
      ></textarea>
      <div>
        <button type="submit" class="btn primary btn-sm" :disabled="saving || !reqForm.proposedValue.trim() || !reqForm.reason.trim()">
          提交申请单
        </button>
      </div>
    </form>

    <!-- 审计与申请留痕 -->
    <div v-if="auditOpen" class="inset audit-panel-box">
      <div class="audit-split">
        <div>
          <strong>档案修改审计（{{ audits.length }}）</strong>
          <ul v-if="audits.length" class="audit-list">
            <li v-for="a in audits" :key="a.id">
              <span class="mono muted">{{ shortStamp(a.changedAt) }}</span>
              <span>{{ a.actor }} 改 {{ fieldLabel(a.fieldName) }}：{{ a.oldValue || '空' }} → <strong>{{ a.newValue }}</strong></span>
            </li>
          </ul>
          <p v-else class="muted">暂无档案修改审计记录。</p>
        </div>
        <div>
          <strong>换绑 / 质保申请单（{{ requests.length }}）</strong>
          <ul v-if="requests.length" class="audit-list">
            <li v-for="r in requests" :key="r.id">
              <span class="mono muted">{{ shortStamp(r.createdAt) }}</span>
              <span>{{ r.requestType === 'rebind_sn' ? 'SN换绑' : '质保异议' }} → <strong>{{ r.proposedValue }}</strong>（{{ r.applicant }} · {{ r.status }}）</span>
            </li>
          </ul>
          <p v-else class="muted">暂无变更申请记录。</p>
        </div>
      </div>
    </div>
  </section>
</template>

<script setup>
import { reactive, ref, watch } from 'vue'
import {
  fetchProfileAudit,
  listDeviceChangeRequests,
  submitDeviceChangeRequest,
  updateProfileField
} from '../../api/workbench'

const props = defineProps({
  device: { type: Object, required: true },
  deviceSn: { type: String, required: true },
  canEditDevice: Boolean
})

const emit = defineEmits(['updated'])

const editableFields = [
  { key: 'customerName', label: '客户名称' },
  { key: 'contactName', label: '联系人' },
  { key: 'customerPhone', label: '联系电话' },
  { key: 'siteAddress', label: '安装地址' }
]

const editOpen = ref(false)
const reqOpen = ref(false)
const auditOpen = ref(false)
const saving = ref(false)
const notice = ref('')
const err = ref('')
const audits = ref([])
const requests = ref([])

const drafts = reactive({
  customerName: '',
  contactName: '',
  customerPhone: '',
  siteAddress: ''
})

const reqForm = reactive({
  requestType: 'rebind_sn',
  proposedValue: '',
  reason: ''
})

watch(() => props.device, (dev) => {
  drafts.customerName = dev?.customerName || ''
  drafts.contactName = dev?.contactName || ''
  drafts.customerPhone = dev?.customerPhone || ''
  drafts.siteAddress = dev?.siteAddress || ''
  notice.value = ''
  err.value = ''
  if (auditOpen.value) loadLogs()
}, { immediate: true })

function fieldLabel(key) {
  return editableFields.find(f => f.key === key)?.label || key
}

function shortStamp(val) {
  return val ? String(val).replace('T', ' ').slice(5, 16) : '—'
}

async function loadLogs() {
  if (!props.device?.customerId && !props.deviceSn) return
  const [a, r] = await Promise.all([
    props.device?.customerId ? fetchProfileAudit(props.device.customerId).catch(() => []) : [],
    props.deviceSn ? listDeviceChangeRequests(props.deviceSn).catch(() => []) : []
  ])
  audits.value = Array.isArray(a) ? a : []
  requests.value = Array.isArray(r) ? r : []
}

async function toggleAudit() {
  auditOpen.value = !auditOpen.value
  if (auditOpen.value) await loadLogs()
}

async function saveField(key) {
  saving.value = true
  notice.value = ''
  err.value = ''
  try {
    await updateProfileField(props.deviceSn, key, drafts[key])
    notice.value = `已保存「${fieldLabel(key)}」并写入审计日志。`
    emit('updated')
    if (auditOpen.value) await loadLogs()
  } catch (e) {
    err.value = e?.message || '保存失败'
  } finally {
    saving.value = false
  }
}

async function submitRequest() {
  saving.value = true
  notice.value = ''
  err.value = ''
  try {
    await submitDeviceChangeRequest({
      sn: props.deviceSn,
      requestType: reqForm.requestType,
      proposedValue: reqForm.proposedValue.trim(),
      reason: reqForm.reason.trim()
    })
    reqForm.proposedValue = ''
    reqForm.reason = ''
    reqOpen.value = false
    notice.value = '变更申请单已提交留痕（一期暂不审批，可在留痕区查看）。'
    if (auditOpen.value) await loadLogs()
  } catch (e) {
    err.value = e?.message || '提交申请失败'
  } finally {
    saving.value = false
  }
}
</script>

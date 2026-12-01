<template>
  <dialog ref="dlg" class="modal-card" aria-labelledby="dispatch-title" closedby="any" @close="$emit('close')">
      <form @submit.prevent="submit">
        <div class="modal-head">
          <h1 id="dispatch-title">派单至智享乐装 · {{ problem.ticketNo || problem.id }}</h1>
          <button class="btn secondary btn-sm" type="button" @click="dlg.close()">关闭</button>
        </div>
        <div class="modal-grid">
          <div>
            <p class="field-label">① 自动带入（只读）</p>
            <div class="auto-block">
              <p>客户 {{ problem.customerName || device?.customerName || '—' }} · 联系人 {{ device?.contactName || '—' }}</p>
              <p>电话 {{ device?.customerPhone || '—' }} · {{ device?.siteAddress || '地址待补' }}</p>
              <p>桩号 {{ problem.device || '—' }} · 项目 {{ form.projectCode || '—' }} · {{ device?.model || '' }}</p>
            </div>
            <p class="progress-line">② 派单前必填 {{ filled }}/11</p>
            <div class="field-grid">
              <label class="req">工单类型
                <select v-model="form.orderType" class="text-input" required>
                  <option value="after_sales">售后维修</option>
                  <option value="install_repair">安装返修</option>
                </select>
              </label>
              <label class="req">来源
                <select v-model="form.orderSource" class="text-input" required>
                  <option value="phone">电话</option>
                  <option value="miniprogram">小程序</option>
                  <option value="provider">服务商</option>
                  <option value="oem">车企</option>
                  <option value="wecom">企微</option>
                </select>
              </label>
              <label class="req">指派网点
                <input v-model="form.netId" class="text-input" maxlength="64" required>
              </label>
              <label class="req">服务类别
                <select v-model="form.serviceCategory" class="text-input" required>
                  <option value="regular">常规</option>
                  <option value="special">特殊</option>
                </select>
              </label>
              <label class="req">服务内容
                <select v-model="form.serviceContent" class="text-input" required>
                  <option value="no_remove">不拆桩</option>
                  <option value="remove_pile">拆桩</option>
                </select>
              </label>
              <label class="req">处理方式
                <select v-model="form.handleMethod" class="text-input" required>
                  <option value="onsite">上门</option>
                  <option value="remote">远程</option>
                  <option value="replace">更换</option>
                  <option value="return_factory">返厂</option>
                </select>
              </label>
              <label class="req">重点工单
                <select v-model="form.keyOrder" class="text-input">
                  <option value="0">否</option>
                  <option value="1">是</option>
                </select>
              </label>
              <label class="req">是否索赔
                <select v-model="form.claimFlag" class="text-input">
                  <option value="0">否</option>
                  <option value="1">是</option>
                </select>
              </label>
              <label v-if="form.claimFlag === '1'" class="req">索赔单号
                <input v-model="form.claimNo" class="text-input" maxlength="64" required>
              </label>
              <label class="req">是否延保
                <select v-model="form.extWarranty" class="text-input">
                  <option value="0">否</option>
                  <option value="1">是</option>
                </select>
              </label>
              <label class="req">旧件退回
                <select v-model="form.oldReturn" class="text-input" :disabled="forcedReturn">
                  <option value="0">否</option>
                  <option value="1">是</option>
                </select>
              </label>
              <label class="req">发运方式
                <select v-model="form.shipMethod" class="text-input" required>
                  <option value="none">无需发运</option>
                  <option value="express">快递</option>
                  <option value="vehicle">专车</option>
                  <option value="pickup">自提</option>
                </select>
              </label>
              <label class="req">项目编号
                <input v-model="form.projectCode" class="text-input" maxlength="64" required>
              </label>
              <label class="req">预约上门
                <input v-model="form.appointmentAt" class="text-input" type="datetime-local" required>
              </label>
            </div>
            <label v-if="canExempt">豁免原因（管理员/调度，凭证未齐时可填）
              <input v-model="form.exemptReason" class="text-input" maxlength="500">
            </label>
          </div>
          <aside>
            <p class="field-label">③ 派单凭证 {{ evidenceDone }}/2</p>
            <div class="slot-list">
              <div class="slot-card" :class="{ done: has('photo') }">
                <strong>现场照片</strong>
                <input type="file" accept="image/*" @change="upload('photo', $event)">
              </div>
              <div class="slot-card" :class="{ done: has('nameplate') }">
                <strong>桩体铭牌</strong>
                <input type="file" accept="image/*" @change="upload('nameplate', $event)">
              </div>
            </div>
            <p v-if="gap.length" class="gap-note">还缺 {{ gap.join('、') }}</p>
          </aside>
        </div>
        <div class="modal-foot">
          <button class="btn secondary" type="button" @click="dlg.close()">取消</button>
          <button class="btn secondary" type="button" @click="stash">暂存</button>
          <button class="btn primary" type="submit" :disabled="busy || !canSubmit" autofocus>提交派单</button>
        </div>
      </form>
  </dialog>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'

const props = defineProps({
  problem: { type: Object, required: true },
  device: { type: Object, default: null },
  busy: { type: Boolean, default: false },
  gap: { type: Array, default: () => [] },
  canExempt: { type: Boolean, default: false }
})
const emit = defineEmits(['submit', 'close', 'add-evidence'])
const dlg = ref(null)
const form = reactive({
  orderType: 'after_sales',
  orderSource: 'phone',
  netId: 'unassigned',
  serviceCategory: 'regular',
  serviceContent: 'no_remove',
  handleMethod: 'onsite',
  keyOrder: '0',
  claimFlag: '0',
  claimNo: '',
  extWarranty: '0',
  oldReturn: '0',
  shipMethod: 'none',
  projectCode: props.problem.projectCode || '',
  appointmentAt: '',
  exemptReason: ''
})
const forcedReturn = computed(() => form.serviceContent === 'remove_pile' || form.handleMethod === 'replace' || form.handleMethod === 'return_factory')
const filled = computed(() => {
  const checks = [form.orderType, form.orderSource, form.netId, form.serviceCategory, form.serviceContent, form.handleMethod, form.keyOrder, form.claimFlag, form.extWarranty, forcedReturn.value ? '1' : form.oldReturn, form.shipMethod]
  if (form.claimFlag === '1' && !form.claimNo.trim()) return checks.filter(Boolean).length - 1
  return checks.filter(value => String(value).trim()).length
})
const evidenceDone = computed(() => 2 - props.gap.length)
const canSubmit = computed(() => filled.value >= 11 && form.projectCode.trim() && form.appointmentAt && (props.gap.length === 0 || (props.canExempt && form.exemptReason.trim())))

function has(type) {
  const rows = props.problem.evidences || []
  return rows.some(item => item.evidenceType === type || (type === 'nameplate' && item.evidenceType === 'site_compare'))
}
function upload(type, event) {
  const file = event.target.files && event.target.files[0]
  if (!file) return
  emit('add-evidence', { evidenceType: type, source: 'agent', fileName: file.name, note: type === 'photo' ? '现场照片' : '桩体铭牌' })
}
function stash() {
  localStorage.setItem('dispatch-draft:' + props.problem.id, JSON.stringify(form))
}
function submit() {
  emit('submit', {
    ...form,
    keyOrder: Number(form.keyOrder),
    claimFlag: Number(form.claimFlag),
    extWarranty: Number(form.extWarranty),
    oldReturn: forcedReturn.value ? 1 : Number(form.oldReturn),
    projectCode: form.projectCode.trim(),
    syncRecording: true
  })
}
onMounted(() => {
  const saved = localStorage.getItem('dispatch-draft:' + props.problem.id)
  if (saved) {
    try { Object.assign(form, JSON.parse(saved)) } catch (ignore) { /* keep defaults */ }
  }
  if (dlg.value && !dlg.value.open) dlg.value.showModal()
})
</script>

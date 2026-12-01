<template>
  <form class="stack-form" @submit.prevent="submit">
    <p class="stage-note">自动带出的字段只读。提交前必须补齐 11 项派单字段，并上传现场照片和桩体铭牌。</p>
    <div class="inset">
      <p>工单号 {{ problem.ticketNo || problem.id }}</p>
      <p>客户 {{ problem.customerName || '—' }} · {{ problem.customerType || '—' }}</p>
      <p>桩号 {{ problem.device || '—' }} · 项目令号 {{ problem.projectCode || '—' }}</p>
    </div>
    <label class="field-label">工单类型</label>
    <select v-model="form.orderType" class="text-input" required>
      <option value="after_sales">售后维修</option>
      <option value="install_repair">安装返修</option>
    </select>
    <label class="field-label">来源</label>
    <select v-model="form.orderSource" class="text-input" required>
      <option value="phone">电话</option>
      <option value="miniprogram">小程序</option>
      <option value="provider">服务商</option>
      <option value="oem">车企</option>
      <option value="wecom">企微</option>
    </select>
    <label class="field-label">网点</label>
    <input v-model="form.netId" class="text-input" maxlength="64" required>
    <label class="field-label">服务类别</label>
    <select v-model="form.serviceCategory" class="text-input" required>
      <option value="" disabled>请选择，与故障分类分开</option>
      <option value="regular">常规</option>
      <option value="special">特殊</option>
    </select>
    <label class="field-label">服务内容</label>
    <select v-model="form.serviceContent" class="text-input" required>
      <option value="no_remove">不拆桩</option>
      <option value="remove_pile">拆桩</option>
    </select>
    <label class="field-label">处理方式</label>
    <select v-model="form.handleMethod" class="text-input" required>
      <option value="onsite">上门</option>
      <option value="remote">远程</option>
      <option value="replace">更换</option>
      <option value="return_factory">返厂</option>
    </select>
    <label class="sop-check"><input v-model="form.keyOrder" type="checkbox"> <span>重点工单</span></label>
    <label class="sop-check"><input v-model="form.claimFlag" type="checkbox"> <span>索赔</span></label>
    <input v-if="form.claimFlag" v-model="form.claimNo" class="text-input" maxlength="64" placeholder="索赔单号" required>
    <label class="sop-check"><input v-model="form.extWarranty" type="checkbox"> <span>延保</span></label>
    <label class="sop-check"><input v-model="form.oldReturn" type="checkbox" :disabled="forcedReturn"> <span>旧件退回{{ forcedReturn ? '（拆桩或更换/返厂时必填）' : '' }}</span></label>
    <label class="field-label">项目编号</label>
    <input v-model="form.projectCode" class="text-input" maxlength="64" required>
    <label class="field-label">预约上门</label>
    <input v-model="form.appointmentAt" class="text-input" type="datetime-local" required>
    <label class="field-label">发运方式</label>
    <select v-model="form.shipMethod" class="text-input" required>
      <option value="none">无需发运</option>
      <option value="express">快递</option>
      <option value="vehicle">专车</option>
      <option value="pickup">自提</option>
    </select>
    <p v-if="gap.length" class="gap-note">派单凭证未齐：{{ gap.join('、') }}</p>
    <label v-if="canExempt" class="field-label">豁免原因（管理员/调度可填，填写后允许凭证未齐）</label>
    <input v-if="canExempt" v-model="form.exemptReason" class="text-input" maxlength="500">
    <button class="btn primary btn-sm" type="submit" :disabled="busy || (!canExempt && gap.length > 0) || (canExempt && gap.length > 0 && !form.exemptReason.trim())">提交派单</button>
  </form>
</template>

<script setup>
import { computed, reactive } from 'vue'

const props = defineProps({
  problem: { type: Object, required: true },
  busy: { type: Boolean, default: false },
  gap: { type: Array, default: () => [] },
  canExempt: { type: Boolean, default: false }
})
const emit = defineEmits(['submit'])
const form = reactive({
  orderType: 'after_sales',
  orderSource: 'phone',
  netId: 'unassigned',
  serviceCategory: 'regular',
  serviceContent: 'no_remove',
  handleMethod: 'onsite',
  keyOrder: false,
  claimFlag: false,
  claimNo: '',
  extWarranty: false,
  oldReturn: false,
  shipMethod: 'none',
  projectCode: props.problem.projectCode || '',
  appointmentAt: '',
  exemptReason: ''
})
const forcedReturn = computed(() => form.serviceContent === 'remove_pile' || form.handleMethod === 'replace' || form.handleMethod === 'return_factory')

function submit() {
  emit('submit', {
    ...form,
    keyOrder: form.keyOrder ? 1 : 0,
    claimFlag: form.claimFlag ? 1 : 0,
    extWarranty: form.extWarranty ? 1 : 0,
    oldReturn: forcedReturn.value || form.oldReturn ? 1 : 0,
    projectCode: form.projectCode.trim(),
    appointmentAt: form.appointmentAt,
    syncRecording: true
  })
}
</script>

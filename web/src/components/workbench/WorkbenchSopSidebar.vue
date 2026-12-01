<template>
  <aside class="ws-col">
    <section class="panel">
      <div class="ws-card-hd">
        <h3>SOP · {{ problem.category || '无法充电·桩体' }}</h3>
        <button type="button" class="btn btn--link" @click="$emit('go-knowledge')">完整 SOP</button>
        <span class="mini-tag info">{{ problem.sop?.version || 'V3.0' }}</span>
      </div>
      <div class="kb-group-title">客户自助段（电话里直接念）</div>
      <ul class="sop-list">
        <li
          v-for="(step, idx) in customerSteps"
          :key="'c-' + idx"
          :class="{ 'sop-done': checkedCustomer.includes(idx) }"
          @click="toggleCustomerStep(idx)"
        >
          <span class="sop-num">{{ idx + 1 }}</span>
          <span>{{ step }}</span>
        </li>
      </ul>
      <details class="sop-onsite-fold">
        <summary>上门处置段（{{ onsiteSteps.length }} 步）</summary>
        <ul class="sop-list" style="margin-top:6px;">
          <li v-for="(step, idx) in onsiteSteps" :key="'o-' + idx">
            <span class="sop-num">{{ idx + 1 }}</span>
            <span>{{ step }}</span>
          </li>
        </ul>
      </details>
      <div class="stage-note" style="margin-top:10px;">
        派单凭证 {{ 2 - dispatchGap.length }}/2
        <template v-if="dispatchGap.length">，还缺 {{ dispatchGap.join('、') }}</template>
      </div>
    </section>

    <section class="panel">
      <h3>通话录音</h3>
      <p class="muted">已关联 {{ problem.callRecordCount || 0 }} 条。话机离线时先在工作手机补录，不同步中间号。</p>
    </section>

    <section class="panel">
      <div class="ws-card-hd">
        <h3>同桩历史报修 <span class="count-accent">{{ history.length }}条</span></h3>
        <button v-if="canSeeDevice" type="button" class="btn btn--ghost btn-xs" @click="$emit('go-device', problem.device)">完整档案 ›</button>
      </div>
      <ul v-if="history.length" class="fig2-mini-list">
        <li v-for="item in history" :key="item.id">
          <button class="link" type="button" @click="$emit('open', item.id)">{{ orderNumber(item) }} · {{ item.title }}</button>
          <span class="muted">{{ displayStatus(item).label }}</span>
        </li>
      </ul>
      <p v-else class="muted">该桩 SN 暂无其他报修记录。</p>
    </section>
  </aside>
</template>

<script setup>
import { computed, ref, watch } from 'vue'
import { dispatchEvidenceGap, displayStatus, orderNumber } from '../../status'

const props = defineProps({
  problem: { type: Object, required: true },
  history: { type: Array, default: () => [] },
  missingRequiredLabels: { type: Array, default: () => [] },
  canSeeDevice: Boolean
})

defineEmits(['open', 'go-device', 'go-knowledge'])

const checkedCustomer = ref([])
const customerSteps = computed(() => (props.problem.sop?.customerSteps || []).slice(0, 3))
const onsiteSteps = computed(() => props.problem.sop?.onsiteSteps || [])
const dispatchGap = computed(() => dispatchEvidenceGap(props.problem))

watch(() => props.problem.id, () => {
  checkedCustomer.value = []
})

function toggleCustomerStep(idx) {
  if (checkedCustomer.value.includes(idx)) {
    checkedCustomer.value = checkedCustomer.value.filter(i => i !== idx)
  } else {
    checkedCustomer.value = [...checkedCustomer.value, idx]
  }
}
</script>

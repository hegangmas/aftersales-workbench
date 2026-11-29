<template>
  <div v-if="summary" class="others-progress">
    <div class="others-progress-bar">
      <span>前序流转记录 · 上一处理人 <strong>{{ summary.previousOwner }}</strong></span>
      <span class="d-sep"></span>
      <span>最后节点 <strong>{{ nodeLabel(summary.lastNode) }}</strong></span>
      <template v-if="summary.conclusion">
        <span class="d-sep"></span>
        <span>结论 <strong>{{ summary.conclusion }}</strong></span>
      </template>
      <span style="flex:1;"></span>
      <button
        v-if="summary.originTicketNo"
        type="button"
        class="link"
        @click="$emit('open', summary.originTicketNo)"
      >查看原单 {{ summary.originTicketNo }}</button>
      <details class="others-details">
        <summary>展开流转记录 ›</summary>
        <div class="others-details-body">
          <ul v-if="ownershipEvents.length" class="others-events-list">
            <li v-for="(ev, idx) in ownershipEvents" :key="idx">
              <span class="mono">{{ shortStamp(ev.createdAt) }}</span>
              <strong>{{ ev.fromOwner || '待分配' }} → {{ ev.toOwner }}</strong>
              <span class="muted">{{ ev.reason || ev.action }}</span>
            </li>
          </ul>
          <p v-else class="muted">由原工单 {{ summary.originTicketNo }} 流转/重开关联。</p>
        </div>
      </details>
    </div>
  </div>
</template>

<script setup>
import { computed } from 'vue'

const props = defineProps({
  problem: { type: Object, required: true }
})

defineEmits(['open'])

const summary = computed(() => props.problem?.handoffSummary || null)
const ownershipEvents = computed(() => props.problem?.ownershipEvents || [])

function nodeLabel(action) {
  return {
    handoff: '转派交接',
    lezhuang_callback: '上门回传',
    assessment: '分级判定',
    followup: '电话跟进'
  }[action] || action || '流转交接'
}

function shortStamp(val) {
  return val ? String(val).replace('T', ' ').slice(5, 16) : '—'
}
</script>

<template>
  <div class="time-summary-bar">
    <span class="ts-item">
      <span class="ts-label">建单</span>
      <span class="ts-value mono">{{ summaryStamp(problem.createdAt) }}</span>
    </span>
    <span class="ts-item">
      <span class="ts-label">派单</span>
      <span class="ts-value mono">{{ dispatchTimeText }}</span>
    </span>
    <span class="ts-item">
      <span class="ts-label">接单</span>
      <span class="ts-value mono" :class="{ alert: !problem.acceptedAt }">{{ acceptTimeText }}</span>
    </span>
    <span class="ts-item">
      <span class="ts-label">上次动作</span>
      <span class="ts-value mono">{{ lastActionText }}</span>
    </span>
    <span class="ts-item">
      <span class="ts-label">来电</span>
      <span class="ts-value" title="同一客户/同桩历史报修序号">第 {{ callCount }} 次</span>
      <button
        v-if="firstOpenRelated"
        type="button"
        class="ts-dot-link"
        :title="`同设备存在未闭环工单 ${firstOpenRelated.ticketNo || firstOpenRelated.id}，点击跳转`"
        :aria-label="`查看同设备未闭环工单 ${firstOpenRelated.ticketNo || firstOpenRelated.id}`"
        @click="$emit('open', firstOpenRelated.id)"
      ></button>
    </span>
  </div>
</template>

<script setup>
import { computed, onMounted, onUnmounted, ref } from 'vue'
import { formatElapsedSeconds, poolAssignAt, summaryStamp } from '../../status'

const props = defineProps({
  problem: { type: Object, required: true }
})

defineEmits(['open'])

const nowTick = ref(Date.now())
let ticker = null

onMounted(() => {
  ticker = window.setInterval(() => {
    nowTick.value = Date.now()
  }, 15000)
})

onUnmounted(() => {
  if (ticker) window.clearInterval(ticker)
})

const activities = computed(() => props.problem.activities || [])

const dispatchTimeText = computed(() => {
  const at = poolAssignAt(props.problem)
  return at ? summaryStamp(at) : '待派单'
})

const acceptTimeText = computed(() => {
  if (props.problem.acceptedAt) {
    const sec = Number(props.problem.dispatchToAcceptSeconds || 0)
    const stamp = summaryStamp(props.problem.acceptedAt)
    if (sec > 0) return `${stamp}（耗时 ${formatElapsedSeconds(sec)}）`
    return stamp
  }
  const createdMs = props.problem.createdAt ? Date.parse(String(props.problem.createdAt).replace(' ', 'T')) : nowTick.value
  const diffMin = Math.max(0, Math.floor((nowTick.value - createdMs) / 60000))
  return `自 ${summaryStamp(props.problem.createdAt)} 起 ${diffMin} 分未接`
})

const lastActionText = computed(() => {
  if (!activities.value.length) return '暂无'
  const last = activities.value[activities.value.length - 1]
  const label = {
    create: '建单',
    assign: '接单分配',
    followup: '电话跟进',
    evidence: '上传证据',
    dispatch: '派单',
    lezhuang_callback: '乐装回传',
    suspend: '挂起',
    escalate: '升级',
    edit_field: '改单字段',
    quick_close: '快通道提交',
    close: '验收闭环'
  }[last.action] || last.action
  return `${label} ${summaryStamp(last.createdAt)}`
})

const openRelated = computed(() => props.problem.openRelatedTickets || [])
const firstOpenRelated = computed(() => openRelated.value[0] || null)

const callCount = computed(() => {
  const base = props.problem.ticketKind === 'second_call' ? 2 : 1
  return base + openRelated.value.length
})
</script>

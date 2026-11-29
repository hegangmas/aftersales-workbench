<template>
  <div class="time-summary-bar">
    <span class="ts-item">
      <span class="ts-label">建单</span>
      <span class="ts-value mono">{{ fullTimeSec(problem.createdAt) }}</span>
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
      <span class="ts-value">第 {{ callCount }} 次</span>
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
import { fullTimeSec } from '../../status'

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

const latestFieldOrder = computed(() => (props.problem.fieldOrders || [])[0] || null)
const activities = computed(() => props.problem.activities || [])

const dispatchTimeText = computed(() => {
  const act = activities.value.find(a => a.action === 'dispatch' || a.action === 'assign' || a.action === 'force_distribute')
  return act ? fullTimeSec(act.createdAt) : (latestFieldOrder.value ? '已派单' : '待派单')
})

const acceptTimeText = computed(() => {
  if (props.problem.acceptedAt) {
    const sec = Number(props.problem.dispatchToAcceptSeconds || 0)
    if (sec > 0) {
      const m = Math.floor(sec / 60)
      const s = sec % 60
      return `${fullTimeSec(props.problem.acceptedAt)}（耗时 ${m}分${s}秒）`
    }
    return fullTimeSec(props.problem.acceptedAt)
  }
  const createdMs = props.problem.createdAt ? Date.parse(String(props.problem.createdAt).replace(' ', 'T')) : nowTick.value
  const diffMin = Math.max(0, Math.floor((nowTick.value - createdMs) / 60000))
  return `派单后 ${diffMin} 分未接`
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
  return `${label} ${fullTimeSec(last.createdAt)}`
})

const openRelated = computed(() => props.problem.openRelatedTickets || [])
const firstOpenRelated = computed(() => openRelated.value[0] || null)

const callCount = computed(() => {
  const base = props.problem.ticketKind === 'second_call' ? 2 : 1
  return base + openRelated.value.length
})
</script>

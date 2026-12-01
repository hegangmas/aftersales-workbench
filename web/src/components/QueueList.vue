<template>
  <section class="panel">
    <div class="fig2-card-head">
      <h2>我的待办 {{ total }} 单</h2>
      <span class="muted">按 SLA 剩余升序</span>
    </div>
    <p v-if="!items.length" class="lede">{{ empty }}</p>
    <table v-else class="call-table">
      <thead>
        <tr><th>工单号</th><th>客户</th><th>故障 / 下一步</th><th>SLA</th><th>来电</th><th>操作</th></tr>
      </thead>
      <tbody>
        <tr v-for="item in items" :key="item.problemId || item.id">
          <td><button type="button" class="btn btn--link" @click="$emit('open', item.problemId || item.id)">{{ number(item) }}</button></td>
          <td>{{ item.customerName || item.customerType || '—' }}</td>
          <td>
            <div>{{ item.title }}</div>
            <div class="muted">下一步：{{ nextOf(item) }}</div>
          </td>
          <td><span v-if="slaOf(item)" class="sla-chip" :class="slaOf(item).overdue ? 'is-over' : 'is-ok'">{{ slaOf(item).text }}</span></td>
          <td>{{ callLabel(item) }}</td>
          <td>
            <button class="btn secondary btn-sm" type="button" @click="$emit('open', item.problemId || item.id)">写跟进</button>
            <button class="btn secondary btn-sm" type="button" @click="$emit('open', item.problemId || item.id)">通话</button>
            <button class="btn secondary btn-sm" type="button" @click="$emit('open', item.problemId || item.id)">挂起</button>
            <button class="btn secondary btn-sm" type="button" @click="$emit('open', item.problemId || item.id)">转派</button>
          </td>
        </tr>
      </tbody>
    </table>
    <p class="hint">共 {{ total }} 条<span v-if="items.length < total">，已显示前 {{ items.length }} 条</span></p>
    <button v-if="hasMore" class="btn secondary" type="button" :disabled="busy" @click="$emit('more')">加载更多</button>
  </section>
</template>

<script setup>
import { displayStatus, orderNumber, slaPresentation } from '../status'

defineProps({
  items: { type: Array, default: () => [] },
  total: { type: Number, default: 0 },
  empty: { type: String, default: '' },
  busy: Boolean,
  hasMore: Boolean
})
defineEmits(['open', 'more'])

function number(item) { return orderNumber(item) }
function callLabel(item) {
  return '来电 ' + (item.ticketKind === 'second_call' ? '第 2 次' : '第 1 次')
}
function slaOf(item) { return slaPresentation(item.slaDueAt, item.state, item.acceptedAt) }
function nextOf(item) {
  if (item.nextStep) return item.nextStep
  const status = displayStatus(item)
  if (status.id === 'unclaimed') return '待派单'
  if (item.devicePending) return '补齐设备档案后再派单'
  if (item.state === 'suspended' || item.state === 'waiting') return '解除挂起并继续处理'
  if (item.state === 'pending_callback') return '等待现场回传'
  if (item.state === 'pending_accept') return '验收闭环'
  if (slaOf(item) && slaOf(item).overdue) return '优先处理已超时工单'
  return '写跟进并确认下一步'
}
</script>

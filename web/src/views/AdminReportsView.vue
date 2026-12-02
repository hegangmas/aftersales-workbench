<template>
  <section class="panel">
    <div class="fig2-card-head">
      <div>
        <h2>指标与报表</h2>
        <p class="muted">超时口径：{{ report.overdueDefinition || '未闭环且 SLA 已到期' }}</p>
      </div>
      <button class="btn secondary btn-sm" type="button" @click="exportCsv">导出 csv</button>
    </div>
    <div class="segments" role="tablist">
      <button v-for="item in ranges" :key="item.days" type="button" class="segment" :aria-pressed="days === item.days" @click="select(item.days)">{{ item.label }}</button>
    </div>
    <div class="stat-row cols-6">
      <article class="stat-card"><p>工单</p><strong>{{ report.totalTickets || 0 }}</strong></article>
      <article class="stat-card"><p>已闭环</p><strong>{{ report.closedTickets || 0 }}</strong></article>
      <article class="stat-card"><p>SLA 达成</p><strong>{{ report.slaPassRate || '—' }}</strong></article>
      <article class="stat-card"><p>超时</p><strong>{{ report.slaOverdueCount || 0 }}</strong></article>
      <article class="stat-card"><p>妥协</p><strong>{{ report.compromiseRate || '—' }}</strong></article>
      <article class="stat-card"><p>设备待补</p><strong>{{ report.devicePendingCount || 0 }}</strong></article>
    </div>
    <h3>工单量与超时趋势</h3>
    <svg viewBox="0 0 640 180" width="100%" height="180" role="img" aria-label="工单趋势">
      <line x1="36" y1="12" x2="36" y2="150" stroke="#D6DEDE" />
      <line x1="36" y1="150" x2="630" y2="150" stroke="#D6DEDE" />
      <polyline fill="none" stroke="#0F766E" stroke-width="2" :points="line" />
      <circle v-for="(row, index) in report.trend || []" :key="'p-' + row.day" :cx="point(index).x" :cy="point(index).y" r="4" fill="#0F766E" />
      <text v-for="(row, index) in report.trend || []" :key="row.day" :x="labelX(index)" y="168" font-size="12" fill="#5F6B6B">{{ row.day }}</text>
    </svg>
    <p v-if="!(report.trend || []).length" class="muted">这个区间没有新建工单。</p>
    <p class="muted">近 {{ report.rangeDays || days }} 天</p>
    <h3>按客户类型</h3>
    <table class="call-table">
      <thead><tr><th>客户类型</th><th>工单</th><th>超时</th><th>SLA 达成</th></tr></thead>
      <tbody>
        <tr v-for="row in report.byCustomerType || []" :key="row.customerType">
          <td>{{ row.customerType }}</td>
          <td>{{ row.tickets }}</td>
          <td>{{ row.overdue }}</td>
          <td>{{ rate(row) }}</td>
        </tr>
      </tbody>
    </table>
  </section>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
import { fetchMonthlyReport } from '../api/workbench'

const ranges = [
  { label: '今日', days: 1 },
  { label: '近 7 天', days: 7 },
  { label: '本月', days: 30 }
]
const days = ref(7)
const report = ref({})
const line = computed(() => (report.value.trend || []).map((_, index) => {
  const spot = point(index)
  return spot.x + ',' + spot.y
}).join(' '))
function point(index) {
  const rows = report.value.trend || []
  const max = Math.max(1, ...rows.map(row => Number(row.tickets || 0)))
  const x = 36 + (rows.length <= 1 ? 290 : Math.round(index * 580 / (rows.length - 1)))
  const y = Math.round(150 - Number(rows[index] && rows[index].tickets || 0) * 130 / max)
  return { x, y }
}
function labelX(index) {
  return point(index).x - 12
}
function rate(row) {
  const tickets = Number(row.tickets || 0)
  if (!tickets) return '—'
  return Math.round((tickets - Number(row.overdue || 0)) * 100 / tickets) + '%'
}
async function select(next) {
  days.value = next
  report.value = await fetchMonthlyReport(next)
}
function exportCsv() {
  const lines = ['客户类型,工单,超时,SLA达成'].concat((report.value.byCustomerType || []).map(row => [row.customerType, row.tickets, row.overdue, rate(row)].join(',')))
  const blob = new Blob([lines.join('\n')], { type: 'text/csv;charset=utf-8' })
  const url = URL.createObjectURL(blob)
  const link = document.createElement('a')
  link.href = url
  link.download = 'reports.csv'
  link.click()
  URL.revokeObjectURL(url)
}
onMounted(() => select(7))
</script>

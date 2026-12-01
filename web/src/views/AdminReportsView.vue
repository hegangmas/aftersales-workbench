<template>
  <section class="panel">
    <div class="fig2-card-head">
      <h2>指标与报表</h2>
      <button class="btn secondary" type="button" @click="$emit('refresh')">刷新指标</button>
    </div>
    <div class="segments" role="toolbar" aria-label="报表维度" style="margin-top:12px;">
      <button type="button" class="segment" :aria-pressed="dimension === 'overview'" @click="dimension = 'overview'">总览</button>
      <button type="button" class="segment" :aria-pressed="dimension === 'customer'" @click="dimension = 'customer'">客户类型</button>
    </div>
    <p v-if="!monthlyReport" class="empty-row">正在加载月度指标…</p>
    <template v-else>
      <p class="stage-note">已超时口径：{{ monthlyReport.overdueDefinition || '未闭环且 SLA 已到期' }}。与调度大屏使用同一计数。</p>
      <div class="kpi-grid">
        <article class="panel"><p class="muted">工单总量</p><strong>{{ monthlyReport.totalTickets || 0 }}</strong></article>
        <article class="panel"><p class="muted">已超时</p><strong>{{ monthlyReport.slaOverdueCount || 0 }}</strong></article>
        <article class="panel"><p class="muted">SLA 达成率</p><strong>{{ monthlyReport.slaPassRate || '—' }}</strong></article>
        <article class="panel"><p class="muted">妥协占比</p><strong>{{ monthlyReport.compromiseRate || '—' }}</strong></article>
      </div>
      <div v-if="dimension === 'overview'" class="inset" style="margin-top:12px;">
        <div class="field-label">近 7 日趋势</div>
        <p v-if="!(monthlyReport.trend || []).length" class="muted">暂无趋势数据。</p>
        <p v-for="row in monthlyReport.trend || []" :key="row.day">{{ row.day }} · {{ row.tickets }} 单 · 超时 {{ row.overdue }}</p>
      </div>
      <div v-else class="table-scroll" style="margin-top:12px;">
        <table class="tickets">
          <thead><tr><th>客户类型</th><th>工单</th><th>已超时</th></tr></thead>
          <tbody>
            <tr v-for="row in monthlyReport.byCustomerType || []" :key="row.customerType">
              <td>{{ row.customerType }}</td>
              <td>{{ row.tickets }}</td>
              <td>{{ row.overdue }}</td>
            </tr>
          </tbody>
        </table>
      </div>
    </template>
  </section>
</template>

<script setup>
import { ref } from 'vue'

defineProps({
  monthlyReport: { type: Object, default: null }
})
defineEmits(['refresh'])
const dimension = ref('overview')
</script>

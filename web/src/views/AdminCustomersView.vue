<template>
  <section class="panel">
    <div class="fig2-card-head">
      <h2>客户与项目档案</h2>
      <button class="btn secondary" type="button" @click="$emit('refresh')">刷新</button>
    </div>
    <p class="muted">客户名单与项目台账。台账按项目令号汇总现有客户和桩，不改动历史工单。</p>
    <div class="kpi-grid">
      <article class="panel"><p class="muted">客户</p><strong>{{ customers.length }}</strong></article>
      <article class="panel"><p class="muted">项目</p><strong>{{ projects.length }}</strong></article>
    </div>
    <h3>项目台账</h3>
    <p v-if="!projects.length" class="muted">还没有项目令号。</p>
    <div v-else class="table-scroll">
      <table class="tickets">
        <thead><tr><th>项目令号</th><th>项目名称</th><th>客户</th><th>类型</th><th>桩数</th></tr></thead>
        <tbody>
          <tr v-for="item in projects" :key="item.projectCode">
            <td class="mono">{{ item.projectCode }}</td>
            <td>{{ item.projectName || '—' }}</td>
            <td>{{ item.customerName || '—' }}</td>
            <td>{{ typeLabel(item.customerType) }}</td>
            <td>{{ item.pileCount || 0 }}</td>
          </tr>
        </tbody>
      </table>
    </div>
    <h3>客户名单</h3>
    <div v-if="customers.length" class="table-scroll" style="margin-top:12px;">
      <table class="tickets">
      <thead>
        <tr><th>客户ID</th><th>客户名称</th><th>联系人</th><th>电话</th><th>项目编号</th><th>项目名称</th><th>类型/SLA</th></tr>
      </thead>
      <tbody>
        <tr v-for="c in customers" :key="c.id">
          <td class="mono">{{ c.id }}</td>
          <td>{{ c.name }}</td>
          <td>{{ c.contactName }}</td>
          <td class="mono">{{ c.phone }}</td>
          <td class="mono">{{ c.projectCode }}</td>
          <td>{{ c.projectName }}</td>
          <td>{{ typeLabel(c.customerType) }} · {{ c.slaMinutes }}分钟</td>
        </tr>
      </tbody>
    </table>
    </div>
    <p v-else class="empty-row">暂无客户与项目主档记录</p>
  </section>
</template>

<script setup>
import { onMounted, ref } from 'vue'
import { fetchProjects } from '../api/workbench'
import { customerTypeLabel } from '../status'

defineProps({
  customers: { type: Array, default: () => [] }
})
defineEmits(['refresh'])
const projects = ref([])
onMounted(async () => {
  try { projects.value = await fetchProjects() } catch (err) { projects.value = [] }
})

function typeLabel(type) {
  return customerTypeLabel(type)
}
</script>

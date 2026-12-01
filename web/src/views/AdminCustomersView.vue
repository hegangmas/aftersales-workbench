<template>
  <section class="panel">
    <div class="fig2-card-head">
      <div>
        <h2>客户与项目</h2>
        <p class="muted">客户名单与项目台账。台账按项目令号汇总，不改动历史工单。</p>
      </div>
      <button class="btn secondary btn-sm" type="button" @click="exportCsv">导出</button>
    </div>
    <div class="stat-row">
      <article v-for="row in typeCounts" :key="row.label" class="stat-card">
        <p>{{ row.label }}</p>
        <strong>{{ row.count }}</strong>
      </article>
    </div>
    <form class="filters" @submit.prevent>
      <input v-model="q" class="text-input" placeholder="搜索客户、项目或桩号">
      <select v-model="typeFilter" class="text-input" aria-label="客户类型">
        <option value="">全部类型</option>
        <option v-for="row in typeCounts" :key="'opt-' + row.label" :value="row.label">{{ row.label }}</option>
      </select>
    </form>
    <div class="page-split">
      <div class="table-scroll">
        <table class="call-table">
          <thead>
            <tr><th>客户</th><th>类型</th><th>桩数</th><th>未闭环</th><th>SLA</th></tr>
          </thead>
          <tbody>
            <tr v-for="item in filtered" :key="item.id" @click="selected = item">
              <td>{{ item.name }}</td>
              <td>{{ typeLabel(item.customerType) }}</td>
              <td>{{ item.pileCount || 0 }}</td>
              <td>{{ item.openCount || 0 }}</td>
              <td>{{ item.slaMinutes }} 分钟</td>
            </tr>
          </tbody>
        </table>
      </div>
      <aside class="panel">
        <h3>客户档案</h3>
        <p v-if="!selected" class="muted">点一行查看联系人、项目和地址。</p>
        <template v-else>
          <p>{{ selected.name }}</p>
          <p>联系人 {{ selected.contactName || '—' }} · {{ selected.phone || '—' }}</p>
          <p>项目 {{ selected.projectCode || '—' }} {{ selected.projectName || '' }}</p>
          <p>{{ selected.address || '—' }}</p>
          <p>桩 {{ selected.pileCount || 0 }} · 未闭环 {{ selected.openCount || 0 }}</p>
        </template>
      </aside>
    </div>
  </section>
</template>

<script setup>
import { computed, ref } from 'vue'
import { customerTypeLabel } from '../status'

const props = defineProps({
  customers: { type: Array, default: () => [] }
})
defineEmits(['refresh'])
const q = ref('')
const typeFilter = ref('')
const selected = ref(null)
const typeCounts = computed(() => {
  const labels = ['运营商', '个人车主', '车企客户', '渠道商']
  return labels.map(label => ({
    label,
    count: props.customers.filter(item => typeLabel(item.customerType) === label).length
  }))
})
const filtered = computed(() => props.customers.filter(item => {
  const label = typeLabel(item.customerType)
  if (typeFilter.value && label !== typeFilter.value) return false
  const hay = [item.name, item.projectCode, item.projectName, item.phone].filter(Boolean).join(' ')
  return !q.value || hay.includes(q.value.trim())
}))
function typeLabel(type) { return customerTypeLabel(type) }
function exportCsv() {
  const lines = ['客户,类型,桩数,未闭环,SLA'].concat(filtered.value.map(item => [item.name, typeLabel(item.customerType), item.pileCount || 0, item.openCount || 0, item.slaMinutes].join(',')))
  const blob = new Blob([lines.join('\n')], { type: 'text/csv;charset=utf-8' })
  const url = URL.createObjectURL(blob)
  const link = document.createElement('a')
  link.href = url
  link.download = 'customers.csv'
  link.click()
  URL.revokeObjectURL(url)
}
</script>

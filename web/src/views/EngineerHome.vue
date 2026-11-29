<template>
  <div class="engineer-home">
    <div class="engineer-counts">
      <button
        v-for="c in counts"
        :key="c.key"
        type="button"
        class="engineer-count"
        :class="{ active: activeFilter === c.bucket }"
        @click="toggleFilter(c.bucket)"
      >
        <div class="ec-num" :class="{ 'is-zero': c.value === 0, 'is-warning': c.value > 0 }">{{ c.value }}</div>
        <div class="ec-label">{{ c.label }}</div>
      </button>
    </div>

    <section class="panel card--flush">
      <div class="fig2-card-head">
        <h2>
          我的待办
          <span class="count" :class="{ 'is-zero': filteredItems.length === 0 }">{{ filteredItems.length }}</span>
          <button
            v-if="activeFilter"
            type="button"
            class="btn secondary btn-xs"
            style="margin-left:8px;"
            @click="activeFilter = ''"
          >显示全部</button>
        </h2>
        <span class="muted">按 SLA 剩余升序 · 超时单置顶标黄 · 点击单一步直达详情</span>
      </div>
      <div v-if="filteredItems.length" class="engineer-todo-list">
        <div
          v-for="item in filteredItems"
          :key="item.id"
          class="engineer-todo-row"
          :class="{ 'is-overdue': slaOf(item).overdue }"
          @click="$emit('open', item.id)"
        >
          <span class="et-sn mono">{{ item.device || '待补SN' }}</span>
          <div>
            <div class="et-main">{{ item.title }}</div>
            <div class="et-sub">{{ orderNumber(item) }} · {{ item.category || '未分类' }} · {{ statusLabel(item) }}</div>
          </div>
          <span class="et-sla" :class="{ overdue: slaOf(item).overdue, unaccepted: slaOf(item).unaccepted }">
            {{ slaOf(item).text }}
          </span>
          <span class="et-actions" @click.stop>
            <button
              v-if="item.state === 'pending_assign'"
              type="button"
              class="btn primary btn-xs"
              :disabled="busy"
              @click="$emit('accept', item)"
            >接单</button>
            <button type="button" class="btn secondary btn-xs" @click="$emit('open', item.id)">详情</button>
          </span>
        </div>
      </div>
      <p v-else class="muted" style="padding:20px;">当前筛选下没有待办工单。</p>
    </section>
  </div>
</template>

<script setup>
import { computed, ref } from 'vue'
import { displayStatus, orderNumber, slaPresentation } from '../status'

const props = defineProps({
  items: { type: Array, default: () => [] },
  busy: Boolean
})

defineEmits(['open', 'accept'])

const activeFilter = ref('')

const todoItems = computed(() => {
  const list = props.items.filter(item => !['closed', 'cancelled', 'resolved'].includes(item.state))
  return list.slice().sort((a, b) => {
    const ta = a.slaDueAt ? Date.parse(a.slaDueAt) : -1
    const tb = b.slaDueAt ? Date.parse(b.slaDueAt) : -1
    return ta - tb
  })
})

const counts = computed(() => [
  {
    key: 'accept',
    label: '待接单',
    bucket: 'pending_assign',
    value: todoItems.value.filter(i => i.state === 'pending_assign').length
  },
  {
    key: 'doing',
    label: '处理中',
    bucket: 'processing',
    value: todoItems.value.filter(i => i.state === 'processing').length
  },
  {
    key: 'back',
    label: '待回传',
    bucket: 'pending_callback',
    value: todoItems.value.filter(i => i.state === 'pending_callback').length
  }
])

const filteredItems = computed(() => {
  if (!activeFilter.value) return todoItems.value
  return todoItems.value.filter(item => item.state === activeFilter.value)
})

function toggleFilter(bucket) {
  activeFilter.value = activeFilter.value === bucket ? '' : bucket
}

function slaOf(item) {
  return slaPresentation(item.slaDueAt, item.state, item.acceptedAt) || { text: '—', overdue: false, unaccepted: false }
}

function statusLabel(item) {
  return displayStatus(item).label
}
</script>

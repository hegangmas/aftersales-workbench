<template>
  <section class="panel">
    <h2>受理工作台</h2>
    <p class="muted">先查桩或从最近工单进入。打开具体工单后才进入处理页。</p>
    <form class="quick-bar" style="border:0;padding-top:0;" @submit.prevent="search">
      <input v-model="sn" class="text-input" maxlength="64" placeholder="输入桩号查询">
      <button class="btn primary" type="submit" :disabled="!canSearchDevice || !sn.trim()">查桩</button>
    </form>
    <h3>最近工单</h3>
    <p v-if="!recent.length" class="muted">当前队列还没有工单。</p>
    <button v-for="item in recent.slice(0, 8)" :key="item.id" class="btn secondary" type="button" @click="$emit('open', item.id)">
      {{ item.ticketNo || item.id }} · {{ item.title || '未命名' }}
    </button>
  </section>
</template>

<script setup>
import { ref } from 'vue'

defineProps({
  recent: { type: Array, default: () => [] },
  canSearchDevice: { type: Boolean, default: false }
})
const emit = defineEmits(['open', 'search-device'])
const sn = ref('')
function search() { emit('search-device', sn.value.trim()) }
</script>

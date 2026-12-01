<template>
  <div v-if="present" class="sample-banner" role="status">
    <strong>当前环境含示例数据</strong>
    <span>客户档案 {{ customerCount }} 条，工单 {{ problemCount }} 条。清除后不可恢复。</span>
    <button
      v-if="role === 'admin'"
      type="button"
      class="btn primary btn-sm"
      :disabled="clearing"
      @click="confirmClear"
    >{{ clearing ? '正在清除…' : '清除示例数据' }}</button>
    <span v-else>请管理员执行清除。</span>
    <span v-if="note">{{ note }}</span>
  </div>
</template>

<script setup>
import { onMounted, ref } from 'vue'
import { clearSampleData, fetchSampleDataStatus } from '../api/workbench'

const props = defineProps({
  role: { type: String, default: '' }
})
const emit = defineEmits(['cleared'])

const present = ref(false)
const problemCount = ref(0)
const customerCount = ref(0)
const clearing = ref(false)
const note = ref('')

async function refresh() {
  try {
    const status = await fetchSampleDataStatus()
    present.value = Boolean(status && status.present)
    problemCount.value = Number((status && status.problemCount) || 0)
    customerCount.value = Number((status && status.customerCount) || 0)
  } catch (ignore) {
    present.value = false
  }
}

async function confirmClear() {
  if (props.role !== 'admin' || clearing.value) return
  if (!window.confirm('清除当前环境中的示例客户档案和示例工单？此操作不可恢复。')) return
  clearing.value = true
  note.value = ''
  try {
    await clearSampleData()
    await refresh()
    emit('cleared')
  } catch (err) {
    note.value = (err && err.message) || '清除失败'
  } finally {
    clearing.value = false
  }
}

onMounted(refresh)
</script>

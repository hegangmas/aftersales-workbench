<template>
  <dialog ref="dialog" class="cb-dialog cb-dialog--wide" aria-labelledby="cb-team-title" @close="$emit('close')">
    <header class="cb-dialog-head">
      <h2 id="cb-team-title">工作手机管理</h2>
      <button type="button" class="btn btn--soft btn-sm" @click="dialog.close()">关闭</button>
    </header>
    <div class="cb-dialog-body">
      <p class="cb-meta">公布给手机的地址：{{ address || '尚未配置' }}</p>
      <p v-if="!address && candidate" class="cb-meta">当前网页的主机是 {{ candidate }}。确认手机端口可达后，由部署人员设置接入地址。</p>
      <div v-if="role === 'admin'" class="cb-actions">
        <label class="cb-field">员工
          <select v-model="username">
            <option value="">请选择员工</option>
            <option v-for="employee in employees" :key="employee" :value="employee">{{ employee }}</option>
          </select>
        </label>
        <label class="cb-field">工作手机编号
          <input v-model.trim="deviceId" maxlength="64" placeholder="与 App 中的编号一致" />
        </label>
        <button type="button" class="btn primary btn-sm" :disabled="busy || !username || !deviceId" @click="assign">分配</button>
      </div>
      <label class="cb-field">查看状态
        <select v-model="filter">
          <option value="">全部</option>
          <option value="online">在线</option>
          <option value="offline">离线</option>
          <option value="unbound">员工未绑定</option>
          <option value="unassigned">设备未分配</option>
        </select>
      </label>
      <p v-if="error" class="cb-hint" role="alert">{{ error }}</p>
      <p v-else-if="loading" class="cb-meta">正在读取手机清单…</p>
      <p v-else-if="!rows.length" class="cb-meta">没有符合条件的记录。</p>
      <table v-else class="phone-table">
        <thead><tr><th>员工</th><th>设备编号</th><th>状态</th><th>最近心跳</th><th>电量</th><th>待传</th><th v-if="role === 'admin'">操作</th></tr></thead>
        <tbody>
          <tr v-for="row in rows" :key="row.key">
            <td>{{ row.accountUsername || '未分配' }}</td>
            <td>{{ row.deviceId || '—' }}</td>
            <td>{{ row.statusLabel }}</td>
            <td>{{ row.deviceId ? heartbeatText(row) : '—' }}</td>
            <td>{{ row.deviceId ? batteryText(row) : '—' }}</td>
            <td>{{ row.deviceId ? (row.pendingUploads ?? '—') : '—' }}</td>
            <td v-if="role === 'admin'">
              <template v-if="row.accountUsername && row.deviceId">
                <button v-if="confirmUser !== row.accountUsername" type="button" class="btn btn--soft btn-sm" :disabled="busy" @click="confirmUser = row.accountUsername">解绑</button>
                <button v-else type="button" class="btn btn--soft btn-sm" :disabled="busy" @click="unbind(row.accountUsername)">确认解绑</button>
              </template>
            </td>
          </tr>
        </tbody>
      </table>
    </div>
  </dialog>
</template>

<script setup>
import { computed, onMounted, onUnmounted, ref } from 'vue'
import { bindCallBridge, callBridgeTeam, unbindCallBridge } from '../../api/workbench'
import { batteryText, heartbeatText } from '../../callbridge/live'

defineProps({ role: { type: String, required: true } })
defineEmits(['close'])
const dialog = ref(null)
const devices = ref([])
const employees = ref([])
const address = ref('')
const phonePort = ref(null)
const candidate = computed(() => phonePort.value ? window.location.hostname + ":" + phonePort.value : "")
const username = ref('')
const deviceId = ref('')
const filter = ref('')
const loading = ref(true)
const busy = ref(false)
const error = ref('')
const confirmUser = ref('')
let timer
let refreshing = false

const rows = computed(() => {
  const bound = new Set(devices.value.map(device => device.accountUsername))
  const list = devices.value.map(device => ({
    ...device,
    key: 'device-' + device.deviceId,
    status: device.online ? 'online' : 'offline',
    statusLabel: device.online ? '在线' : '离线'
  }))
  for (const employee of employees.value) {
    if (!bound.has(employee)) {
      list.push({ key: 'employee-' + employee, accountUsername: employee, status: 'unbound', statusLabel: '未绑定' })
    }
  }
  return list.filter(row => !filter.value || (filter.value === 'unassigned'
    ? row.deviceId && !row.accountUsername
    : row.status === filter.value))
})

async function refresh() {
  if (refreshing) return
  refreshing = true
  try {
    const result = await callBridgeTeam()
    devices.value = result.devices || []
    employees.value = result.employees || []
    address.value = result.connectionAddress || ''
    phonePort.value = result.phonePort || null
    error.value = ''
  } catch (cause) {
    error.value = cause.message || '暂时无法读取手机清单'
  } finally {
    refreshing = false
    loading.value = false
  }
}
async function change(action) {
  busy.value = true
  try {
    await action()
    await refresh()
  } catch (cause) {
    error.value = cause.message || '操作失败'
  } finally {
    busy.value = false
  }
}
function assign() {
  return change(() => bindCallBridge(deviceId.value, username.value))
}
function unbind(employee) {
  confirmUser.value = ''
  return change(() => unbindCallBridge(employee))
}
onMounted(() => {
  dialog.value.showModal()
  refresh()
  timer = window.setInterval(() => { if (!busy.value) refresh() }, 4000)
})
onUnmounted(() => window.clearInterval(timer))
</script>

<style scoped>
.phone-table { width: 100%; border-collapse: collapse; text-align: left; }
.phone-table th, .phone-table td { padding: 8px; border-bottom: 1px solid var(--border, #dbe6e8); overflow-wrap: anywhere; }
</style>

<template>
  <header class="topbar">
    <div class="topbar-inner">
      <div class="topbar-brand">
        <button
          type="button"
          class="icon-btn icon-btn--ghost sidebar-toggle-btn"
          title="切换左侧导航"
          aria-label="切换左侧导航"
          @click="$emit('toggle-sidebar')"
        >☰</button>
        <BrandLogo variant="white" alt="松果" width="84px" />
        <span class="topbar-brand-product">售后工单中台</span>
      </div>

      <div class="topbar-right">
        <div id="callbridge-status-slot"></div>
        <button
          v-if="canSee(role, 'ticket-create')"
          type="button"
          class="btn primary btn-sm"
          @click="$emit('navigate', 'device')"
        >+ 新建工单</button>

        <button
          v-if="canSee(role, 'due')"
          type="button"
          class="bell-btn icon-btn"
          title="到期回访提醒"
          aria-label="到期回访提醒"
          @click="openDueTeam"
        >
          <svg viewBox="0 0 20 20" width="16" height="16" fill="none" stroke="currentColor" stroke-width="1.6" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
            <path d="M15 7a5 5 0 0 0-10 0c0 4.5-2 6-2 6h14s-2-1.5-2-6" />
            <path d="M8.5 16a1.7 1.7 0 0 0 3 0" />
          </svg>
          <span v-if="dueCount" class="icon-btn__dot" :title="`有 ${dueCount} 条到期回访`"></span>
        </button>

        <select
          v-if="viewOptions.length > 1"
          :value="viewRole"
          class="agent-status-select"
          aria-label="视角"
          @change="$emit('update:viewRole', $event.target.value)"
        >
          <option v-for="item in viewOptions" :key="item.value" :value="item.value">{{ item.label }}视角</option>
        </select>

        <select
          v-if="canSee(role, 'duty-status')"
          :value="agentStatus"
          class="agent-status-select"
          :class="agentStatus"
          aria-label="在岗状态"
          @change="onDutyChange"
        >
          <option value="ready">● 就绪</option>
          <option value="break">● 休息</option>
          <option value="away">● 离岗</option>
        </select>

        <div class="nav-dropdown" @click.stop>
          <button type="button" class="top-link" @click="toggleUserMenu">
            <span class="avatar mini teal">{{ initial(account.username) }}</span>
            <span>{{ account.username }}</span>
            <span class="role-pill">{{ roleLabel(account.role) }}</span>
            <span>▾</span>
          </button>
          <div v-if="userMenuOpen" class="dropdown-panel" style="right:0;left:auto;">
            <button type="button" class="dropdown-item" @click="navigateTo('security')">安全与改密</button>
            <button type="button" class="dropdown-item" @click="handleSignOut">退出登录</button>
          </div>
        </div>
      </div>
    </div>
  </header>
</template>

<script setup>
import { computed, ref } from 'vue'
import BrandLogo from '../BrandLogo.vue'
import { canSee } from '../../nav/menuConfig'
import { initial, roleLabel } from '../../status'

const props = defineProps({
  account: { type: Object, required: true },
  dueCount: { type: Number, default: 0 },
  agentStatus: { type: String, default: 'ready' },
  viewRole: { type: String, default: '' },
  viewOptions: { type: Array, default: () => [] }
})

const emit = defineEmits([
  'toggle-sidebar',
  'navigate',
  'open-due',
  'update:agentStatus',
  'save-duty',
  'sign-out',
  'update:viewRole'
])

const userMenuOpen = ref(false)
const role = computed(() => props.account?.role)

function closeMenus() {
  userMenuOpen.value = false
}

function toggleUserMenu() {
  userMenuOpen.value = !userMenuOpen.value
}

function navigateTo(nextView) {
  closeMenus()
  emit('navigate', nextView)
}

function openDueTeam() {
  closeMenus()
  emit('open-due', 'team')
}

function onDutyChange(event) {
  const next = event.target.value
  emit('update:agentStatus', next)
  emit('save-duty', next)
}

function handleSignOut() {
  closeMenus()
  emit('sign-out')
}

defineExpose({ closeMenus })
</script>

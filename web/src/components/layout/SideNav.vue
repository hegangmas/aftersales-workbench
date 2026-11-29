<template>
  <aside class="sidenav" :class="{ 'is-collapsed': collapsed }" aria-label="主导航">
    <div class="sidenav-group">
      <div v-if="!collapsed" class="sidenav-label">工作台</div>
      <button
        v-for="item in visibleWorkMenus"
        :key="item.key"
        type="button"
        class="sidenav-item"
        :class="{ active: isActive(item.key) }"
        :title="collapsed ? menuLabelForRole(item, role) : undefined"
        :aria-current="isActive(item.key) ? 'page' : undefined"
        @click="onSelect(item.key)"
      >
        <NavIcon :name="item.icon" class="sidenav-icon" />
        <span v-if="!collapsed" class="sidenav-text">{{ menuLabelForRole(item, role) }}</span>
      </button>
    </div>

    <div v-if="visibleAdminMenus.length" class="sidenav-group sidenav-group--admin">
      <div v-if="!collapsed" class="sidenav-label">管理</div>
      <button
        v-for="item in visibleAdminMenus"
        :key="item.key"
        type="button"
        class="sidenav-item"
        :class="{ active: view === item.key }"
        :title="collapsed ? item.label : undefined"
        :aria-current="view === item.key ? 'page' : undefined"
        @click="$emit('open-admin', item.key)"
      >
        <NavIcon :name="item.icon" class="sidenav-icon" />
        <span v-if="!collapsed" class="sidenav-text">{{ item.label }}</span>
      </button>
    </div>

    <div class="sidenav-footer">
      <button
        type="button"
        class="sidenav-collapse-btn"
        :title="collapsed ? '展开菜单' : '收起菜单'"
        @click="$emit('toggle-collapse')"
      >
        <span>{{ collapsed ? '»' : '« 收起侧栏' }}</span>
      </button>
    </div>
  </aside>
</template>

<script setup>
import { computed } from 'vue'
import NavIcon from '../NavIcon.vue'
import { ADMIN_SUBMENUS, WORK_MENUS, canSee, menuLabelForRole } from '../../nav/menuConfig'

const props = defineProps({
  role: { type: String, default: '' },
  view: { type: String, required: true },
  collapsed: Boolean
})

const emit = defineEmits(['select', 'open-workbench', 'open-admin', 'toggle-collapse'])

const visibleWorkMenus = computed(() => WORK_MENUS.filter(item => canSee(props.role, item.key)))
const visibleAdminMenus = computed(() => (
  canSee(props.role, 'admin')
    ? ADMIN_SUBMENUS.filter(item => canSee(props.role, item.key))
    : []
))

function isActive(key) {
  if (key === 'workbench') return props.view === 'detail'
  return props.view === key
}

function onSelect(key) {
  if (key === 'workbench') emit('open-workbench')
  else emit('select', key)
}
</script>

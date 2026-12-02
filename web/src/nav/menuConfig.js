export const ALL_ROLES = [
  'admin',
  'dispatcher',
  'operator',
  'engineer',
  'quality',
  'provider',
  'oem'
]

export const INTERNAL_ROLES = ['admin', 'dispatcher', 'operator', 'engineer', 'quality']
export const EXTERNAL_ROLES = ['provider', 'oem']
export const ADMIN_MENU_ROLES = ['admin', 'dispatcher', 'quality']

export function isExternalRole(role) {
  return EXTERNAL_ROLES.includes(role)
}

export function isInternalRole(role) {
  return INTERNAL_ROLES.includes(role)
}

export function isAdminMenuRole(role) {
  return ADMIN_MENU_ROLES.includes(role)
}

export const WORK_MENUS = [
  { key: 'dispatch', label: '调度大屏', icon: 'dashboard' },
  { key: 'pool', label: '统一工单池', operatorLabel: '全量工单查询', icon: 'pool' },
  { key: 'mine', label: '我的待办', icon: 'mine' },
  { key: 'workbench', label: '受理工作台', icon: 'workbench' },
  { key: 'calls', label: '通话中心', icon: 'calls' },
  { key: 'device', label: '设备档案', icon: 'device' },
  { key: 'knowledge', label: '知识库 SOP', icon: 'knowledge' }
]

export const ADMIN_SUBMENUS = [
  { key: 'admin-customers', label: '客户与项目', icon: 'customers' },
  { key: 'admin-sop', label: 'SOP 与规则', icon: 'sop' },
  { key: 'admin-reports', label: '指标与报表', icon: 'reports' },
  { key: 'admin-accounts', label: '权限与配置', icon: 'accounts' }
]

const COMMON_EXTERNAL_KEYS = ['pool', 'mine', 'knowledge', 'security']
const COMMON_FIELD_INTERNAL = ['internal', 'workbench', 'knowledge', 'due', 'duty-status', 'security']

export const ROLE_VISIBILITY = {
  admin: [
    ...COMMON_FIELD_INTERNAL,
    'dispatch',
    'pool',
    'mine',
    'device',
    'ticket-create',
    'calls',
    'admin',
    'admin-customers',
    'admin-sop',
    'admin-reports',
    'admin-accounts'
  ],
  dispatcher: [
    ...COMMON_FIELD_INTERNAL,
    'dispatch',
    'pool',
    'mine',
    'device',
    'ticket-create',
    'calls',
    'admin',
    'admin-customers',
    'admin-reports'
  ],
  operator: [
    ...COMMON_FIELD_INTERNAL,
    'pool',
    'mine',
    'device',
    'calls',
    'ticket-create'
  ],
  engineer: [
    ...COMMON_FIELD_INTERNAL,
    'mine'
  ],
  quality: [
    ...COMMON_FIELD_INTERNAL,
    'pool',
    'mine',
    'device',
    'calls',
    'admin',
    'admin-sop',
    'admin-reports'
  ],
  provider: [...COMMON_EXTERNAL_KEYS],
  oem: [...COMMON_EXTERNAL_KEYS]
}

export function canSee(role, key) {
  if (!role || !key) return false
  const allowed = ROLE_VISIBILITY[role]
  if (!allowed) return false
  return allowed.includes(key)
}

export function menuLabelForRole(item, role) {
  if (!item) return ''
  if (role === 'operator' && item.operatorLabel) {
    return item.operatorLabel
  }
  return item.label
}

export function defaultViewForRole(role) {
  if (role === 'admin' || role === 'dispatcher') return 'dispatch'
  if (role === 'engineer' || role === 'operator' || role === 'provider') return 'mine'
  return 'pool'
}

export function defaultTicketTabForRole(role) {
  if (role === 'dispatcher' || role === 'admin') return 'dispatch'
  if (role === 'engineer' || role === 'provider' || role === 'operator') return 'mine'
  return 'pool'
}

export function guardViewForRole(role, reqView) {
  if (!reqView) return defaultViewForRole(role)
  if (reqView === 'knowledge' || reqView === 'security') {
    return reqView
  }
  if (reqView === 'detail') {
    return canSee(role, 'workbench') ? 'detail' : 'denied'
  }
  if (canSee(role, reqView)) return reqView
  return 'denied'
}

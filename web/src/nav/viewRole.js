export const VIEW_ROLE_OPTIONS = [
  { value: 'admin', label: '管理员' },
  { value: 'dispatcher', label: '调度' },
  { value: 'operator', label: '坐席' },
  { value: 'engineer', label: '工程师' },
  { value: 'quality', label: '质量' },
  { value: 'provider', label: '服务商' },
  { value: 'oem', label: '车企客户' }
]

export function viewRoleChoices(accountRole) {
  if (accountRole === 'admin') return VIEW_ROLE_OPTIONS
  return VIEW_ROLE_OPTIONS.filter(item => item.value === accountRole)
}

let activeViewRole = ''

export function setActiveViewRole(role) {
  activeViewRole = role || ''
}

export function currentViewHeader() {
  return activeViewRole
}

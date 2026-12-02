import { ALL_ROLES } from './menuConfig'
import { roleLabel } from '../status'

export const VIEW_ROLE_OPTIONS = ALL_ROLES.map(value => ({
  value,
  label: roleLabel(value)
}))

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

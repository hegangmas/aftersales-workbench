import { describe, expect, it } from 'vitest'
import {
  ADMIN_MENU_ROLES,
  ADMIN_SUBMENUS,
  ALL_ROLES,
  EXTERNAL_ROLES,
  ROLE_VISIBILITY,
  WORK_MENUS,
  canSee,
  defaultViewForRole,
  guardViewForRole,
  menuLabelForRole
} from './menuConfig'

describe('menuConfig structure invariants (V1.2 left nav)', () => {
  it('declares flattened work menus, 4 admin submenus, and 7 roles', () => {
    expect(WORK_MENUS.map(item => item.key)).toEqual([
      'dispatch',
      'pool',
      'mine',
      'workbench',
      'calls',
      'device',
      'knowledge'
    ])
    expect(ADMIN_SUBMENUS.map(item => item.label)).toEqual([
      '客户与项目',
      'SOP 与规则',
      '指标与报表',
      '权限与配置'
    ])
    expect(ALL_ROLES).toEqual([
      'admin',
      'dispatcher',
      'operator',
      'engineer',
      'quality',
      'provider',
      'oem'
    ])
    expect(Object.keys(ROLE_VISIBILITY).sort()).toEqual([...ALL_ROLES].sort())
  })
})

describe('7-role visibility matrix (A1/A2/E1)', () => {
  it('hides dispatch dashboard and admin from operator, and shows readonly pool label', () => {
    expect(canSee('operator', 'dispatch')).toBe(false)
    expect(canSee('operator', 'admin')).toBe(false)
    expect(canSee('operator', 'pool')).toBe(true)
    expect(canSee('operator', 'mine')).toBe(true)
    expect(canSee('operator', 'workbench')).toBe(true)
    expect(canSee('operator', 'device')).toBe(true)
    expect(canSee('operator', 'knowledge')).toBe(true)
    const poolItem = WORK_MENUS.find(m => m.key === 'pool')
    expect(menuLabelForRole(poolItem, 'operator')).toBe('全量工单查询')
    expect(menuLabelForRole(poolItem, 'dispatcher')).toBe('统一工单池')
  })

  it('restricts engineer strictly to mine, workbench, knowledge, due and duty-status', () => {
    expect(canSee('engineer', 'mine')).toBe(true)
    expect(canSee('engineer', 'workbench')).toBe(true)
    expect(canSee('engineer', 'knowledge')).toBe(true)
    expect(canSee('engineer', 'dispatch')).toBe(false)
    expect(canSee('engineer', 'pool')).toBe(false)
    expect(canSee('engineer', 'device')).toBe(false)
    expect(canSee('engineer', 'calls')).toBe(false)
    expect(canSee('engineer', 'ticket-create')).toBe(false)
    expect(canSee('engineer', 'admin')).toBe(false)
  })

  it('strictly hides workbench, device, admin, dispatch, +新建工单 and internal controls from provider and oem', () => {
    for (const role of EXTERNAL_ROLES) {
      expect(canSee(role, 'pool')).toBe(true)
      expect(canSee(role, 'mine')).toBe(true)
      expect(canSee(role, 'knowledge')).toBe(true)
      expect(canSee(role, 'security')).toBe(true)

      expect(canSee(role, 'workbench')).toBe(false)
      expect(canSee(role, 'device')).toBe(false)
      expect(canSee(role, 'calls')).toBe(false)
      expect(canSee(role, 'admin')).toBe(false)
      expect(canSee(role, 'dispatch')).toBe(false)
      expect(canSee(role, 'ticket-create')).toBe(false)
      expect(canSee(role, 'due')).toBe(false)
      expect(canSee(role, 'duty-status')).toBe(false)
      expect(canSee(role, 'internal')).toBe(false)
    }
  })

  it('enforces admin menu splitting across admin, dispatcher, quality (E1)', () => {
    for (const role of ALL_ROLES) {
      expect(canSee(role, 'admin')).toBe(ADMIN_MENU_ROLES.includes(role))
    }
    expect(canSee('admin', 'admin-customers')).toBe(true)
    expect(canSee('admin', 'admin-sop')).toBe(true)
    expect(canSee('admin', 'admin-reports')).toBe(true)
    expect(canSee('admin', 'admin-accounts')).toBe(true)

    expect(canSee('dispatcher', 'admin-customers')).toBe(true)
    expect(canSee('dispatcher', 'admin-reports')).toBe(true)
    expect(canSee('dispatcher', 'admin-sop')).toBe(false)
    expect(canSee('dispatcher', 'admin-accounts')).toBe(false)

    expect(canSee('quality', 'admin-sop')).toBe(true)
    expect(canSee('quality', 'admin-reports')).toBe(true)
    expect(canSee('quality', 'admin-customers')).toBe(false)
    expect(canSee('quality', 'admin-accounts')).toBe(false)
  })

  it('returns false for missing or unknown roles/keys', () => {
    expect(canSee(undefined, 'pool')).toBe(false)
    expect(canSee(null, 'pool')).toBe(false)
    expect(canSee('unknown', 'pool')).toBe(false)
    expect(canSee('admin', '')).toBe(false)
    expect(canSee('admin', 'nonexistent')).toBe(false)
  })
})

describe('defaultViewForRole & guardViewForRole', () => {
  it('picks expected default view per role', () => {
    expect(defaultViewForRole('admin')).toBe('dispatch')
    expect(defaultViewForRole('dispatcher')).toBe('dispatch')
    expect(defaultViewForRole('engineer')).toBe('mine')
    expect(defaultViewForRole('operator')).toBe('mine')
    expect(defaultViewForRole('provider')).toBe('mine')
    expect(defaultViewForRole('quality')).toBe('pool')
    expect(defaultViewForRole('oem')).toBe('pool')
  })

  it('guards unauthorized direct URLs to denied', () => {
    expect(guardViewForRole('operator', 'dispatch')).toBe('denied')
    expect(guardViewForRole('operator', 'admin-customers')).toBe('denied')
    expect(guardViewForRole('engineer', 'pool')).toBe('denied')
    expect(guardViewForRole('engineer', 'device')).toBe('denied')
    expect(guardViewForRole('dispatcher', 'admin-sop')).toBe('denied')
    expect(guardViewForRole('dispatcher', 'admin-accounts')).toBe('denied')
    expect(guardViewForRole('provider', 'device')).toBe('denied')
    expect(guardViewForRole('oem', 'due')).toBe('denied')
    expect(guardViewForRole('quality', 'admin-sop')).toBe('admin-sop')
    expect(guardViewForRole('admin', 'admin-accounts')).toBe('admin-accounts')
    expect(guardViewForRole('oem', 'knowledge')).toBe('knowledge')
    expect(guardViewForRole('operator', 'detail')).toBe('detail')
    expect(guardViewForRole('provider', 'detail')).toBe('denied')
  })
})

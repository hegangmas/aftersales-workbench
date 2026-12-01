import { describe, expect, it } from 'vitest'
import {
  batteryText,
  callTypeLabel,
  connectionLabel,
  heartbeatText,
  ringingKey,
  shouldOpenRinging
} from './live'

describe('callbridge live snapshot', () => {
  it('opens the ringing popup once per call and only for the bound phone', () => {
    const first = { live: { phase: 'ringing', phone: '13800138000', startedAt: '2026-11-30T10:00:00' } }
    expect(shouldOpenRinging('', first)).toBe(true)
    const key = ringingKey(first)
    expect(shouldOpenRinging(key, first)).toBe(false)
    expect(shouldOpenRinging(key, { live: { phase: 'offhook', phone: '13800138000', startedAt: '2026-11-30T10:00:00' } })).toBe(false)
    expect(shouldOpenRinging(key, { live: { phase: 'ringing', phone: '13900000000', startedAt: '2026-11-30T10:05:00' } })).toBe(true)
    expect(ringingKey({ live: null })).toBe('')
    expect(ringingKey(null)).toBe('')
  })

  it('labels connection, battery and call direction in Chinese', () => {
    expect(connectionLabel(null)).toBe('话机未绑定')
    expect(connectionLabel({ bound: true, device: { online: false } })).toBe('话机未连接')
    expect(connectionLabel({ bound: true, device: { online: true } })).toBe('话机已连接')
    expect(batteryText({ batteryLevel: 77, isCharging: true })).toBe('电量 77% · 充电中')
    expect(heartbeatText({ lastHeartbeat: '2026-11-30T10:00:01' })).toBe('最近心跳 2026-11-30 10:00:01')
    expect(callTypeLabel('missed')).toBe('未接')
    expect(callTypeLabel('outgoing')).toBe('外呼')
  })
})

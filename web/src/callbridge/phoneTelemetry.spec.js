import { describe, expect, it } from 'vitest'
import { phoneTelemetry } from './phoneTelemetry'

describe('phone telemetry display', () => {
  it('reads Android telemetry without showing ping as a call state', () => {
    const view = phoneTelemetry({ bound: true, device: {
      online: true, device_id: 'phone_01', battery_level: '100',
      is_charging: 'false', last_heartbeat: '2026-12-01T17:49:07',
      pending_uploads: 0, state: 'ping', ip: '未知'
    } })
    expect(view.status).toBe('已连接')
    expect(Object.fromEntries(view.rows)).toMatchObject({
      电量: '100%', 手机状态: '在线空闲', 待上传: '0 条', '设备 IP': '—'
    })
  })

  it('labels cached battery and queue as last-reported when offline', () => {
    const view = phoneTelemetry({ bound: true, device: {
      online: '0', batteryLevel: 0, isCharging: true, pendingUploads: 2,
      lastHeartbeat: '2026-12-01T17:49:07'
    } })
    expect(view.status).toBe('未连接')
    expect(Object.fromEntries(view.rows)).toMatchObject({ 电量: '0% · 最后上报', 待上传: '2 条 · 最后上报' })
  })

  it('keeps unbound, missing readings and fetch errors distinct', () => {
    expect(phoneTelemetry({ bound: false }).status).toBe('未绑定')
    expect(phoneTelemetry(null, true).status).toBe('状态暂不可用')
    const view = phoneTelemetry({ bound: true, device: { online: true, batteryLevel: -1, pendingUploads: 0 } })
    expect(Object.fromEntries(view.rows)).toMatchObject({ 电量: '—', 待上传: '—' })
  })
})

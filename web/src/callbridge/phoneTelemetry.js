export function phoneTelemetry(snapshot, failed = false) {
  const device = snapshot?.device
  const bool = value => value === true || value === 1 || value === '1' || value === 'true'
  const integer = (value, max = Infinity) => {
    if (value === null || value === undefined || value === '' || typeof value === 'boolean') return null
    const number = Number(value)
    return Number.isInteger(number) && number >= 0 && number <= max ? number : null
  }
  const level = integer(device?.batteryLevel, 100) ?? integer(device?.battery_level, 100)
  const charging = bool(device?.isCharging ?? device?.is_charging)
  const pending = integer(device?.pendingUploads ?? device?.pending_uploads)
  const heartbeat = device?.lastHeartbeat || device?.last_heartbeat
  const online = bool(device?.online)
  const bound = bool(snapshot?.bound)
  const state = snapshot?.live?.phase || device?.state || ''
  const activity = { ping: '在线空闲', heartbeat: '在线空闲', offhook: '拨号或通话中', ringing: '来电振铃', dial_ack: '拨号已发起', dial_failed: '拨号失败' }
  const ip = device?.ip
  return {
    status: failed ? '状态暂不可用' : !snapshot ? '正在读取' : !bound ? '未绑定' : online ? '已连接' : '未连接',
    online: online && bound && !failed,
    rows: [
      ['设备编号', bound ? snapshot.deviceId || device?.deviceId || device?.device_id || '—' : '—'],
      ['电量', bound && level !== null ? level + '%' + (online && charging ? ' · 充电中' : '') + (failed || !online ? ' · 最后上报' : '') : '—'],
      ['手机状态', bound && online && !failed ? activity[state] || state || '在线空闲' : '—'],
      ['待上传', bound && pending !== null && heartbeat ? pending + ' 条' + (failed || !online ? ' · 最后上报' : '') : '—'],
      ['最近心跳', bound && heartbeat ? String(heartbeat).replace('T', ' ') : '—'],
      ['设备 IP', bound && ip && ip !== '未知' ? ip : '—']
    ]
  }
}

export function ringingKey(snapshot) {
  const call = snapshot && snapshot.live
  if (!call || call.phase !== 'ringing' || !call.phone) return ''
  return String(call.startedAt || '') + '|' + call.phone
}

export function shouldOpenRinging(previousKey, snapshot) {
  const key = ringingKey(snapshot)
  return key !== '' && key !== previousKey
}

export function connectionLabel(snapshot) {
  if (!snapshot || !snapshot.bound) return '话机未绑定'
  if (snapshot.device && snapshot.device.online) return '话机已连接'
  return '话机未连接'
}

export function batteryText(device) {
  if (!device || device.batteryLevel === null || device.batteryLevel === undefined || device.batteryLevel === '') {
    return '电量未知'
  }
  return '电量 ' + device.batteryLevel + '%' + (device.isCharging ? ' · 充电中' : '')
}

export function heartbeatText(device) {
  if (!device || !device.lastHeartbeat) return '暂无心跳'
  return '最近心跳 ' + String(device.lastHeartbeat).replace('T', ' ')
}

export function callTypeLabel(callType) {
  if (callType === 'outgoing') return '外呼'
  if (callType === 'missed') return '未接'
  return '来电'
}

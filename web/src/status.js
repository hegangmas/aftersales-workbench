import statusContract from './contracts/problem-status.json'

const CORE_BUCKETS = statusContract.buckets.core.slice()
const EXTRA_BUCKETS = statusContract.buckets.extra.slice()

const V11_STATE_MAP = statusContract.v11States.reduce((acc, item) => {
  acc[item.code] = [item.code, item.label, item.tone]
  return acc
}, {})

const LEGACY_STATE_MAP = Object.keys(statusContract.legacyDisplayMap).reduce((acc, code) => {
  const entry = statusContract.legacyDisplayMap[code]
  acc[code] = [code, entry.label, entry.tone]
  return acc
}, {})

const DISPLAY_STATUS_MAP = Object.assign({}, V11_STATE_MAP, LEGACY_STATE_MAP)

const V11_TERMINAL_STATES = new Set(
  statusContract.v11States.filter(item => item.terminal).map(item => item.code)
)

export const TERMINAL_STATES = new Set([
  ...V11_TERMINAL_STATES,
  ...Object.keys(statusContract.legacyDisplayMap).filter(code =>
    V11_TERMINAL_STATES.has(statusContract.legacyDisplayMap[code]?.v11Semantic)
  )
])

export function isTerminalState(state) {
  return Boolean(state && TERMINAL_STATES.has(state))
}

export const STATUS_FILTER_OPTIONS = statusContract.v11States.map(item => ({
  value: item.code,
  label: item.label
}))

const LEGACY_TO_V11 = Object.keys(statusContract.legacyDisplayMap).reduce((acc, code) => {
  acc[code] = statusContract.legacyDisplayMap[code].v11Semantic
  return acc
}, {
  unclaimed: 'pending_assign',
  fieldPending: 'pending_callback',
  fieldActive: 'pending_callback'
})

export function normalizeStatusFilterKey(row) {
  if (!row) return ''
  const item = row.item || row
  const state = item?.state || ''
  const sid = row.status?.id || ''
  if (row.unowned && !isTerminalState(state)) return 'pending_assign'
  if (sid === 'unclaimed' || state === 'pending_assign') return 'pending_assign'
  if (state === 'cancelled' || sid === 'cancelled') return 'cancelled'
  if (V11_STATE_MAP[state]) return state
  if (LEGACY_TO_V11[state]) return LEGACY_TO_V11[state]
  if (V11_STATE_MAP[sid]) return sid
  if (LEGACY_TO_V11[sid]) return LEGACY_TO_V11[sid]
  if (isTerminalState(state) || isTerminalState(sid)) return 'closed'
  return sid || state
}

export const BUCKET_LABELS = Object.assign(
  { '': statusContract.buckets.virtualLabels[''] || '全部' },
  statusContract.v11States.reduce((acc, item) => {
    acc[item.code] = item.label
    return acc
  }, {}),
  {
    device_pending: statusContract.buckets.virtualLabels.device_pending,
    unclaimed: statusContract.buckets.virtualLabels.unclaimed
  },
  Object.keys(statusContract.legacyDisplayMap).reduce((acc, code) => {
    if (code === 'field') {
      acc.fieldPending = statusContract.buckets.virtualLabels.fieldPending
      acc.fieldActive = statusContract.buckets.virtualLabels.fieldActive
    } else {
      acc[code] = statusContract.legacyDisplayMap[code].label
    }
    return acc
  }, {})
)

export function visibleBuckets(summary, current) {
  const extra = EXTRA_BUCKETS.filter(id => stateCount(summary, id) > 0 || current === id)
  return CORE_BUCKETS.concat(extra)
}

export function stateCount(summary, key) {
  if (!summary) return 0
  if (key === '' || key === 'total') return Number(summary.total || 0)
  return Number(summary.states && summary.states[key] || 0)
}

export function isUnowned(item) {
  return !item || !item.owner || item.owner === 'early'
}

export function displayStatus(item) {
  if (!item) return { id: '', label: '', tone: 'closed' }
  if (isUnowned(item) && !isTerminalState(item.state)) {
    return {
      id: 'unclaimed',
      label: statusContract.buckets.virtualLabels.unclaimed,
      tone: statusContract.buckets.virtualTones.unclaimed
    }
  }
  const active = Number(item.activeFieldOrders || 0) > 0
    || (item.fieldOrders || []).some(order => order && (order.state === 'linked' || order.state === 'in_progress'))
  if (item.state === 'field' && !active) {
    return {
      id: 'fieldPending',
      label: statusContract.buckets.virtualLabels.fieldPending,
      tone: statusContract.buckets.virtualTones.fieldPending
    }
  }
  if (item.state === 'field' && active) {
    return {
      id: 'fieldActive',
      label: statusContract.buckets.virtualLabels.fieldActive,
      tone: statusContract.buckets.virtualTones.fieldActive
    }
  }
  const found = DISPLAY_STATUS_MAP[item.state] || [item.state, item.state || '未知', 'closed']
  return { id: found[0], label: found[1], tone: found[2] }
}

export function rowAction(item) {
  const status = displayStatus(item)
  if (status.id === 'unclaimed') return { id: 'claim', label: '认领', claim: true }
  if (status.id === 'fieldPending') return { id: 'field', label: '关联现场单' }
  if (status.id === 'fieldActive') return { id: 'receipt', label: '记录回执' }
  if (status.id === 'verify') return { id: 'callback', label: '回访确认' }
  if (isTerminalState(status.id)) return { id: 'view', label: '查看' }
  return { id: 'note', label: '跟进' }
}

export function kindLabel(kind) {
  return { fault: '故障', consult: '咨询', service: '服务' }[kind] || ''
}

export const CHANNEL_LABELS = {
  phone: '电话',
  '400': '400电话',
  miniprogram: '客户小程序',
  provider: '服务商扫码',
  wecom: '企微群'
}

export const SUSPEND_LABELS = {
  customer_reboot: '待客户重启',
  customer_evidence: '待传证据',
  parts_wait: '待备件',
  field_wait: '待乐装回传'
}

export const DISPOSAL_LABELS = {
  remote: '远程处置',
  part: '换件',
  replace: '换装',
  onsite: '上门排查'
}

export const EVIDENCE_TYPE_LABELS = {
  photo: '现场照片',
  video: '短视频/录屏',
  timestamp_log: '故障时点/日志',
  site_compare: '同站对照',
  swap_test: '替换测试',
  platform_data: '平台报文/充电记录'
}

export const ESCALATION_LABELS = {
  none: '未升级',
  l2: '已升级二线',
  expert: '已升级专家'
}

export function channelLabel(channel) {
  return CHANNEL_LABELS[channel] || ''
}

export function suspendLabel(reason) {
  return SUSPEND_LABELS[reason] || ''
}

export const suspendReasonLabel = suspendLabel

export function disposalLabel(type) {
  return DISPOSAL_LABELS[type] || ''
}

export function evidenceTypeLabel(type) {
  return EVIDENCE_TYPE_LABELS[type] || ''
}

export function escalationLabel(level) {
  return ESCALATION_LABELS[level] || ''
}

export function parseShanghaiEpoch(stamp) {
  const match = String(stamp || '').match(/^(\d{4})-(\d{2})-(\d{2})[ T](\d{2}):(\d{2})/)
  if (!match) return null
  return Date.UTC(Number(match[1]), Number(match[2]) - 1, Number(match[3]), Number(match[4]), Number(match[5]))
}

export function slaMinuteDelta(slaDueAt, now = new Date()) {
  const due = parseShanghaiEpoch(slaDueAt)
  const nowEpoch = parseShanghaiEpoch(shanghaiStamp(now))
  if (due === null || nowEpoch === null) return null
  return Math.round((due - nowEpoch) / 60000)
}

export function slaDurationLabel(diffMinutes) {
  if (diffMinutes === 0) return '已到期'
  const overdue = diffMinutes < 0
  const abs = Math.abs(diffMinutes)
  const prefix = overdue ? '已超时' : '剩余'
  if (abs >= 24 * 60) {
    const days = Math.floor(abs / (24 * 60))
    const hours = Math.floor((abs % (24 * 60)) / 60)
    return `${prefix} ${days}天${hours}小时`
  }
  if (abs >= 60) {
    const hours = Math.floor(abs / 60)
    const minutes = abs % 60
    return minutes ? `${prefix} ${hours}h${minutes}m` : `${prefix} ${hours}h`
  }
  return `${prefix} ${abs}m`
}

export function slaPresentation(slaDueAt, state, acceptedAt, now = new Date()) {
  if (isTerminalState(state)) return null
  if (state === 'pending_assign' || (!acceptedAt && !slaDueAt)) {
    return { text: '待接单', overdue: false, unaccepted: true }
  }
  if (!slaDueAt) return { text: '待接单', overdue: false, unaccepted: true }
  const delta = slaMinuteDelta(slaDueAt, now)
  if (delta === null) return { text: '待接单', overdue: false, unaccepted: true }
  return { text: slaDurationLabel(delta), overdue: delta < 0, unaccepted: false }
}

export const SOP_CATEGORIES = [
  '无法充电·桩体',
  '充电中断·枪头',
  '离线失联·通信模块',
  '黑屏显示异常·屏幕',
  '枪锁卡滞·枪头',
  '烧蚀破损·外观件',
  '计量计费异常·计量/平台',
  '空开跳闸·配电箱',
  '安装接线缺陷·施工工艺'
]

export const URGENCY_OPTIONS = [
  { value: 'none', label: '无', tone: 'neutral' },
  { value: 'low', label: '低', tone: 'neutral' },
  { value: 'medium', label: '中', tone: 'info' },
  { value: 'high', label: '高', tone: 'warn' },
  { value: 'urgent', label: '紧急', tone: 'danger' }
]

export function urgencyPresentation(urgency) {
  const key = urgency === 'normal' ? 'medium' : (urgency || 'none')
  return URGENCY_OPTIONS.find(item => item.value === key) || URGENCY_OPTIONS[0]
}

export const CUSTOMER_TYPES = ['个人车主', '运营商', '车企客户', '渠道商']

const CUSTOMER_TYPE_MAP = {
  retail: '个人车主',
  '个人/零售': '个人车主',
  零售客户: '个人车主',
  个人车主: '个人车主',
  station: '运营商',
  operator: '运营商',
  enterprise: '运营商',
  project: '运营商',
  大客户: '运营商',
  '运营商客户': '运营商',
  '工程项目客户': '运营商',
  '政企 / 大客户': '运营商',
  运营商: '运营商',
  oem: '车企客户',
  车企客户: '车企客户',
  dealer: '渠道商',
  经销商: '渠道商',
  渠道商: '渠道商'
}

export function customerTypeLabel(type) {
  const key = String(type || '').trim()
  if (!key) return '—'
  return CUSTOMER_TYPE_MAP[key] || '—'
}

export function ticketKindLabel(kind) {
  if (kind === 'second_call') return '重开'
  return '新单'
}

export const DISPATCH_EVIDENCE = [
  { type: 'photo', label: '现场照片' },
  { type: 'nameplate', label: '桩体铭牌', aliases: ['site_compare'] }
]
export function dispatchEvidenceGap(problem) {
  const have = new Set((problem?.evidences || []).map(item => item && item.evidenceType).filter(Boolean))
  return DISPATCH_EVIDENCE.filter(item => !have.has(item.type) && !(item.aliases || []).some(alias => have.has(alias))).map(item => item.label)
}

export function suspendCountOf(problem) {
  if (Number.isFinite(Number(problem?.suspendCount))) return Number(problem.suspendCount)
  return (problem?.activities || []).filter(item => item && item.action === 'suspend').length
}

export function ticketMark(problem) {
  const compromise = Number(problem?.compromiseFlag || 0) === 1 || problem?.compromiseFlag === true
  if (compromise) return { label: '妥协', tone: 'danger' }
  if (problem?.ticketKind === 'second_call') return { label: '重开', tone: 'danger' }
  return { label: '新单', tone: 'info' }
}

const HANDLE_ACTION_LABELS = [
  ['followup', '写跟进'],
  ['dispatch', '派单'],
  ['assign', '分配'],
  ['handoff', '转派'],
  ['suspend', '挂起'],
  ['quick_close', '快通道结案'],
  ['close', '结案']
]

export function summarizeHandleCount(activities) {
  const counts = {}
  HANDLE_ACTION_LABELS.forEach(([action]) => { counts[action] = 0 })
  ;(activities || []).forEach(activity => {
    if (activity && Object.prototype.hasOwnProperty.call(counts, activity.action)) counts[activity.action] += 1
  })
  const breakdown = HANDLE_ACTION_LABELS
    .map(([action, label]) => ({ action, label, count: counts[action] }))
    .filter(row => row.count > 0)
  const handleCount = breakdown.reduce((sum, row) => sum + row.count, 0)
  return { handleCount, handleBreakdown: breakdown }
}

export function handleCountTitle(breakdown) {
  const rows = Array.isArray(breakdown) ? breakdown : []
  const lines = ['本单累计处理次数（写跟进、派单、分配、转派、挂起、快通道结案、结案各记一次）']
  if (!rows.length) lines.push('尚无处理动作')
  rows.forEach(row => lines.push(`${row.label} ${row.count}`))
  return lines.join('\n')
}

function clockText(value) {
  if (!value) return ''
  return String(value).replace('T', ' ').replace(/\.\d+/, '').replace(/Z|[+-]\d\d:\d\d$/, '')
}

export function summaryStamp(value) {
  const text = clockText(value)
  if (text.length >= 19) return text.slice(5, 19)
  if (text.length >= 16) return text.slice(5, 16) + ':00'
  return '—'
}

export function progressStamp(value) {
  const text = clockText(value)
  if (text.length >= 16) return text.slice(5, 16)
  return '—'
}

export function formatElapsedSeconds(totalSeconds) {
  const sec = Math.max(0, Math.floor(Number(totalSeconds) || 0))
  if (sec >= 86400) {
    const days = Math.floor(sec / 86400)
    const hours = Math.floor((sec % 86400) / 3600)
    return `${days}天${hours}小时`
  }
  const hours = Math.floor(sec / 3600)
  const minutes = Math.floor((sec % 3600) / 60)
  const seconds = sec % 60
  if (hours > 0) return `${hours}小时${minutes}分${seconds}秒`
  if (minutes > 0) return `${minutes}分${seconds}秒`
  return `${seconds}秒`
}

export function poolAssignAt(problem) {
  const activities = Array.isArray(problem?.activities) ? problem.activities : []
  const hit = activities.find(activity => activity && (activity.action === 'assign' || activity.action === 'force_distribute'))
  if (hit && hit.createdAt) return hit.createdAt
  return problem?.acceptedAt || null
}

export function displayModel(model, productType) {
  const name = String(model || '').trim()
  const type = String(productType || '').trim()
  if (!name) return type || '—'
  return name
}

export function modelShowsProductType(model, productType) {
  const name = String(model || '')
  const type = String(productType || '').trim()
  if (!type) return false
  return !name.includes(type)
}

export function buildEightStepProgress(problem) {
  if (!problem) return { steps: [], currentIndex: 0, anomaly: '' }
  const state = problem.state || 'pending_assign'
  const activities = Array.isArray(problem.activities) ? problem.activities : []
  const fieldOrders = Array.isArray(problem.fieldOrders) ? problem.fieldOrders : []
  const latestField = fieldOrders[0] || null
  const firstAct = action => activities.find(a => a.action === action)
  const lastAct = action => [...activities].reverse().find(a => a.action === action)

  const assignAct = activities.find(activity => activity && (activity.action === 'assign' || activity.action === 'force_distribute'))
  const followupAct = lastAct('followup')
  const dispatchAct = firstAct('dispatch')
  const callbackAct = lastAct('lezhuang_callback') || lastAct('quick_close')
  const closeAct = lastAct('close')

  const isRemoteFastClose = !latestField && (state === 'pending_accept' || state === 'closed' || state === 'resolved')
  const isSuspended = state === 'suspended'
  const isCancelled = state === 'cancelled'

  let currentIndex = 0
  if (state === 'pending_assign') currentIndex = 1
  else if (state === 'processing') currentIndex = followupAct ? 3 : 2
  else if (state === 'pending_callback') currentIndex = 4
  else if (state === 'pending_accept') currentIndex = 6
  else if (state === 'closed' || state === 'resolved') currentIndex = 7
  else if (isSuspended) {
    if (latestField) currentIndex = 4
    else if (problem.acceptedAt) currentIndex = followupAct ? 3 : 2
    else currentIndex = 1
  }

  const steps = [
    { key: 'create', label: '建单', time: progressStamp(problem.createdAt) },
    { key: 'dispatch_pool', label: '派单', time: progressStamp(assignAct?.createdAt || problem.acceptedAt) },
    { key: 'accept', label: '接单', time: progressStamp(problem.acceptedAt) },
    { key: 'followup', label: '电话跟进', time: progressStamp(followupAct?.createdAt) },
    { key: 'onsite', label: '上门处置', time: isRemoteFastClose ? '远程跳过' : progressStamp(latestField?.arrivedAt || dispatchAct?.createdAt), skipped: isRemoteFastClose },
    { key: 'callback', label: '回传', time: isRemoteFastClose ? '远程跳过' : progressStamp(latestField?.completedAt || callbackAct?.createdAt), skipped: isRemoteFastClose },
    { key: 'accept_check', label: '验收', time: progressStamp((state === 'closed' || state === 'resolved') ? closeAct?.createdAt : null) },
    { key: 'closed', label: '闭环', time: progressStamp(closeAct?.createdAt) }
  ].map((step, idx) => {
    const completedTerminal = state === 'closed' || state === 'resolved'
    let status = 'pending'
    if (step.skipped) status = 'skipped'
    else if (completedTerminal) status = 'done'
    else if (idx < currentIndex) status = 'done'
    else if (idx === currentIndex) status = isSuspended ? 'paused' : isCancelled ? 'cancelled' : 'current'
    const time = status === 'pending' ? '—' : step.time
    return { ...step, time, index: idx + 1, status }
  })

  const anomaly = isSuspended
    ? ('已挂起' + (problem.suspendReason ? ' · ' + suspendLabel(problem.suspendReason) : ''))
    : (isCancelled ? '已取消' : '')

  return { steps, currentIndex, anomaly }
}

export function avatarTone(name) {
  const tones = ['teal', 'blue', 'purple', 'pink']
  const text = String(name || '')
  let total = 0
  for (let i = 0; i < text.length; i += 1) total += text.charCodeAt(i)
  return tones[total % tones.length]
}

export function initial(name) {
  const text = String(name || '').trim()
  if (!text) return '·'
  return text.slice(0, 1).toUpperCase()
}

export function shanghaiStamp(date = new Date()) {
  const parts = new Intl.DateTimeFormat('en-US', {
    timeZone: 'Asia/Shanghai',
    year: 'numeric',
    month: '2-digit',
    day: '2-digit',
    hour: '2-digit',
    minute: '2-digit',
    hourCycle: 'h23'
  }).formatToParts(date)
  const read = type => parts.find(part => part.type === type).value
  return read('year') + '-' + read('month') + '-' + read('day') + ' ' + read('hour') + ':' + read('minute')
}

export function duePresentation(value) {
  if (!value) return { text: '未安排', tone: 'none' }
  const stamp = String(value).replace('T', ' ').replace(/\.\d+/, '').replace(/Z|[+-]\d\d:\d\d$/, '').slice(0, 16)
  const now = shanghaiStamp()
  const overdue = stamp <= now
  const sameDay = stamp.slice(0, 10) === now.slice(0, 10)
  const time = stamp.slice(11, 16)
  const month = stamp.slice(5, 7)
  const day = stamp.slice(8, 10)
  if (overdue) return { text: month + '-' + day + ' ' + time + ' · 已到期', tone: 'overdue' }
  if (sameDay) return { text: '今天 ' + time, tone: 'today' }
  return { text: month + '-' + day + ' ' + time, tone: 'later' }
}

export function updatedPresentation(value) {
  const stamp = String(value || '').replace('T', ' ').replace(/\.\d+/, '').slice(0, 16)
  if (stamp.length < 16) return { text: stamp, year: '' }
  return { text: stamp.slice(5, 16), year: stamp.slice(0, 4) + ' 年' }
}

export function dateLabel(value) {
  return value ? String(value).replace('T', ' ').replace(/\.\d+/, '').slice(0, 16) : '时间未知'
}

export function orderNumber(item) {
  if (!item) return ''
  if (item.ticketNo) return item.ticketNo
  return item.displayNumber ? 'AS-' + item.displayNumber : item.id
}

export const ROLE_LABELS = {
  admin: '管理员',
  dispatcher: '调度',
  operator: '坐席',
  engineer: '工程师',
  quality: '质量/二线',
  provider: '服务商',
  oem: '车企客户'
}
export function roleLabel(role) {
  return ROLE_LABELS[role] || role || '坐席'
}

export function summaryScope(summary) {
  if (!summary || !summary.states) return ''
  const order = ['open', 'triage', 'waiting', 'fieldPending', 'fieldActive', 'verify', 'resolved', 'answered', 'referred', 'unclaimed']
  return order
    .filter(key => Number(summary.states[key] || 0) > 0)
    .map(key => BUCKET_LABELS[key] + ' ' + summary.states[key])
    .join(' · ')
}

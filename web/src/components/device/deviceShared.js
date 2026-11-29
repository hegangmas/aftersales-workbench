import { SOP_CATEGORIES, URGENCY_OPTIONS as STATUS_URGENCY_OPTIONS, shanghaiStamp } from '../../status'

export const CHANNEL_OPTIONS = [
  { value: '400', label: '400电话' },
  { value: 'miniprogram', label: '客户小程序' },
  { value: 'provider', label: '服务商扫码' },
  { value: 'wecom', label: '企微群' },
  { value: 'phone', label: '电话受理' }
]

export const CATEGORY_OPTIONS = SOP_CATEGORIES

export const URGENCY_OPTIONS = STATUS_URGENCY_OPTIONS

export function nowBeijingInput() {
  return shanghaiStamp().replace(' ', 'T')
}

export function createTicketFormState() {
  return {
    channel: '400',
    category: '无法充电·桩体',
    urgency: 'none',
    faultOccurredAt: nowBeijingInput(),
    title: '',
    description: ''
  }
}

export function textOrDash(val) {
  if (val === undefined || val === null) return '—'
  const text = String(val).trim()
  return text || '—'
}

import { describe, expect, it } from 'vitest'
import {
  SOP_CATEGORIES,
  STATUS_FILTER_OPTIONS,
  buildEightStepProgress,
  customerTypeLabel,
  dispatchEvidenceGap,
  formatElapsedSeconds,
  isTerminalState,
  normalizeStatusFilterKey,
  slaDurationLabel,
  slaPresentation,
  summarizeHandleCount,
  suspendCountOf,
  summaryStamp,
  ticketKindLabel,
  ticketMark,
  urgencyPresentation
} from './status'

describe('status.js V1.2 business rules', () => {
  it('displays 待接单 when ticket is pending_assign or not yet accepted', () => {
    expect(slaPresentation(null, 'pending_assign', null)).toEqual({
      text: '待接单',
      overdue: false,
      unaccepted: true
    })
    expect(slaPresentation('2026-11-29T18:00:00', 'pending_assign', null)).toEqual({
      text: '待接单',
      overdue: false,
      unaccepted: true
    })
    expect(slaPresentation('2026-11-29T18:00:00', 'closed', '2026-11-29T10:00:00')).toBeNull()
  })

  it('supports 5-level urgency with grey none default and 9 non-fallback SOP categories', () => {
    expect(urgencyPresentation(null)).toEqual({ value: 'none', label: '无', tone: 'neutral' })
    expect(urgencyPresentation('normal')).toEqual({ value: 'medium', label: '中', tone: 'info' })
    expect(urgencyPresentation('urgent')).toEqual({ value: 'urgent', label: '紧急', tone: 'danger' })
    expect(SOP_CATEGORIES).toHaveLength(9)
    expect(SOP_CATEGORIES).not.toContain('其他')
    expect(ticketKindLabel('second_call')).toBe('重开')
    expect(ticketKindLabel('flow')).toBe('新单')
    expect(ticketMark({ ticketKind: 'second_call' })).toEqual({ label: '重开', tone: 'danger' })
    expect(ticketMark({ ticketKind: 'flow', compromiseFlag: 1 })).toEqual({ label: '妥协', tone: 'danger' })
    expect(ticketMark({ ticketKind: 'second_call', compromiseFlag: true })).toEqual({ label: '妥协', tone: 'danger' })
    expect(ticketMark({ ticketKind: 'new' })).toEqual({ label: '新单', tone: 'info' })
  })

  it('formats SLA remaining the same way under and over 24 hours', () => {
    const now = new Date('2026-11-29T08:00:00Z')
    expect(slaPresentation('2026-11-29 16:18:00', 'processing', '2026-11-29 16:00:00', now)).toEqual({
      text: '剩余 18m',
      overdue: false,
      unaccepted: false
    })
    expect(slaPresentation('2026-11-29 18:15:00', 'processing', '2026-11-29 16:00:00', now)).toEqual({
      text: '剩余 2h15m',
      overdue: false,
      unaccepted: false
    })
    expect(slaDurationLabel(-(115 * 60 + 57))).toBe('已超时 4天19小时')
    expect(slaPresentation('2026-11-24 20:03:00', 'processing', '2026-11-24 10:00:00', now).text).toBe('已超时 4天19小时')
    expect(slaPresentation('2026-11-29 16:00:00', 'closed', '2026-11-29 10:00:00', now)).toBeNull()
  })

  it('formats summary duration and keeps the assign timestamp off the lezhuang dispatch action', () => {
    expect(formatElapsedSeconds(3 * 3600 + 5 * 60 + 45)).toBe('3小时5分45秒')
    expect(formatElapsedSeconds(4 * 86400 + 19 * 3600)).toBe('4天19小时')
    expect(summaryStamp('2026-11-25T16:37:35')).toBe('11-25 16:37:35')
    const progress = buildEightStepProgress({
      state: 'processing',
      createdAt: '2026-11-25T16:37:35',
      acceptedAt: '2026-11-25T19:43:20',
      fieldOrders: [],
      activities: [
        { action: 'dispatch', createdAt: '2026-11-26T08:00:00' },
        { action: 'assign', createdAt: '2026-11-25T17:05:00' },
        { action: 'followup', createdAt: '2026-11-25T18:00:00' }
      ]
    })
    expect(progress.steps[0].time).toBe('11-25 16:37')
    expect(progress.steps[1].time).toBe('11-25 17:05')
    expect(progress.steps[1].time).not.toBe('11-26 08:00')
    expect(progress.steps[7].time).toBe('—')
  })

  it('maps legacy customer types onto the four Chinese labels and counts handling actions once each', () => {
    expect(customerTypeLabel('station')).toBe('运营商')
    expect(customerTypeLabel('retail')).toBe('个人车主')
    expect(customerTypeLabel('oem')).toBe('车企客户')
    expect(customerTypeLabel('dealer')).toBe('渠道商')
    expect(customerTypeLabel('enterprise')).toBe('运营商')
    expect(customerTypeLabel('project')).toBe('运营商')
    expect(customerTypeLabel('mystery')).toBe('—')
    const summary = summarizeHandleCount([
      { action: 'create' },
      { action: 'followup' },
      { action: 'followup' },
      { action: 'dispatch' },
      { action: 'assign' },
      { action: 'handoff' },
      { action: 'suspend' },
      { action: 'evidence' },
      { action: 'quick_close' },
      { action: 'close' }
    ])
    expect(summary.handleCount).toBe(8)
    expect(summary.handleBreakdown.find(row => row.action === 'followup').count).toBe(2)
    expect(summary.handleBreakdown.some(row => row.action === 'create')).toBe(false)
  })

  it('maps 6+1 states cleanly to 8-step milestone bar including suspended & remote skip', () => {
    const remoteClosed = buildEightStepProgress({
      state: 'closed',
      createdAt: '2026-11-29T10:00:00',
      acceptedAt: '2026-11-29T10:05:00',
      fieldOrders: [],
      activities: [{ action: 'close', createdAt: '2026-11-29T10:20:00' }]
    })
    expect(remoteClosed.anomaly).toBe('')
    expect(remoteClosed.steps[4].status).toBe('skipped')
    expect(remoteClosed.steps[5].status).toBe('skipped')
    expect(remoteClosed.steps[7].status).toBe('done')

    const suspended = buildEightStepProgress({
      state: 'suspended',
      suspendReason: 'customer_evidence',
      createdAt: '2026-11-29T10:00:00',
      acceptedAt: '2026-11-29T10:05:00',
      fieldOrders: [],
      activities: []
    })
    expect(suspended.anomaly).toBe('已挂起 · 待传证据')
    expect(suspended.steps[2].status).toBe('paused')

    const callbackAcceptedOnly = buildEightStepProgress({
      state: 'pending_callback',
      createdAt: '2026-11-29T10:00:00',
      acceptedAt: '2026-11-29T10:05:00',
      fieldOrders: [{ state: 'accepted', acceptedAt: '2026-11-29T10:10:00' }],
      activities: [{ action: 'lezhuang_callback', createdAt: '2026-11-29T10:10:00' }]
    })
    expect(callbackAcceptedOnly.steps[6].time).toBe('—')
  })

  it('gates dispatch evidence and counts holds', () => {
    expect(dispatchEvidenceGap({ evidences: [] })).toEqual(['现场照片', '桩体铭牌'])
    expect(dispatchEvidenceGap({ evidences: [{ evidenceType: 'photo' }, { evidenceType: 'site_compare' }] })).toEqual([])
    expect(suspendCountOf({ suspendCount: 3 })).toBe(3)
    expect(suspendCountOf({ activities: [{ action: 'suspend' }, { action: 'suspend' }, { action: 'followup' }] })).toBe(2)
  })

  it('derives 6+1 STATUS_FILTER_OPTIONS, terminal states, and normalized filter keys from contract', () => {
    expect(STATUS_FILTER_OPTIONS).toEqual([
      { value: 'pending_assign', label: '待分配' },
      { value: 'processing', label: '处理中' },
      { value: 'suspended', label: '挂起' },
      { value: 'pending_callback', label: '待回传' },
      { value: 'pending_accept', label: '待验收' },
      { value: 'closed', label: '已闭环' },
      { value: 'cancelled', label: '已取消' }
    ])

    expect(isTerminalState('closed')).toBe(true)
    expect(isTerminalState('cancelled')).toBe(true)
    expect(isTerminalState('resolved')).toBe(true)
    expect(isTerminalState('answered')).toBe(true)
    expect(isTerminalState('referred')).toBe(true)
    expect(isTerminalState('processing')).toBe(false)
    expect(isTerminalState('pending_assign')).toBe(false)
    expect(isTerminalState('')).toBe(false)
    expect(isTerminalState(null)).toBe(false)

    expect(normalizeStatusFilterKey({ unowned: true, item: { state: 'processing' }, status: { id: 'unclaimed' } })).toBe('pending_assign')
    expect(normalizeStatusFilterKey({ item: { state: 'pending_assign' } })).toBe('pending_assign')
    expect(normalizeStatusFilterKey({ item: { state: 'open' }, status: { id: 'open' } })).toBe('processing')
    expect(normalizeStatusFilterKey({ item: { state: 'triage' }, status: { id: 'triage' } })).toBe('processing')
    expect(normalizeStatusFilterKey({ item: { state: 'waiting' }, status: { id: 'waiting' } })).toBe('suspended')
    expect(normalizeStatusFilterKey({ item: { state: 'field' }, status: { id: 'fieldPending' } })).toBe('pending_callback')
    expect(normalizeStatusFilterKey({ item: { state: 'field' }, status: { id: 'fieldActive' } })).toBe('pending_callback')
    expect(normalizeStatusFilterKey({ item: { state: 'verify' }, status: { id: 'verify' } })).toBe('pending_accept')
    expect(normalizeStatusFilterKey({ item: { state: 'cancelled' }, status: { id: 'cancelled' } })).toBe('cancelled')
    expect(normalizeStatusFilterKey({ item: { state: 'resolved' }, status: { id: 'resolved' } })).toBe('closed')
    expect(normalizeStatusFilterKey({ item: { state: 'answered' }, status: { id: 'answered' } })).toBe('closed')
    expect(normalizeStatusFilterKey({ unowned: true, item: { state: 'closed' }, status: { id: 'closed' } })).toBe('closed')
  })
})

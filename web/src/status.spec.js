import { describe, expect, it } from 'vitest'
import {
  SOP_CATEGORIES,
  buildEightStepProgress,
  slaPresentation,
  ticketKindLabel,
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
    expect(ticketKindLabel('second_call')).toBe('二次来电单')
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
})

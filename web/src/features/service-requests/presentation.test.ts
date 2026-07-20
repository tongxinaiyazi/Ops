import { describe, expect, it } from 'vitest'

import {
  isServiceRequestTerminal,
  serviceRequestNextStep,
  serviceRequestProgress,
  serviceRequestStatusMeta,
} from './presentation'

describe('service request presentation', () => {
  it('gives every workflow state a text label and non-color-only next step', () => {
    expect(serviceRequestStatusMeta('PENDING_APPROVAL')).toEqual({ label: '待审批', tone: 'warning' })
    expect(serviceRequestNextStep('PENDING_APPROVAL', '李经理')).toContain('李经理')
    expect(serviceRequestNextStep('FULFILLING', null, '王工程师')).toContain('王工程师')
  })

  it('keeps rejected and cancelled requests terminal without presenting fulfillment progress', () => {
    expect(isServiceRequestTerminal('REJECTED')).toBe(true)
    expect(isServiceRequestTerminal('CANCELLED')).toBe(true)
    expect(isServiceRequestTerminal('APPROVED')).toBe(false)
    expect(serviceRequestProgress('REJECTED')).toBe(1)
    expect(serviceRequestProgress('FULFILLING')).toBe(2)
    expect(serviceRequestProgress('COMPLETED')).toBe(3)
  })
})

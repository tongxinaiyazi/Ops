import { describe, expect, it } from 'vitest'

import { defaultServiceRequestQueue } from './queues'

describe('service request default queue', () => {
  it('opens the role-specific work queue while keeping approval ahead of fulfillment', () => {
    expect(defaultServiceRequestQueue({ canApprove: true, canFulfill: true })).toBe('APPROVAL')
    expect(defaultServiceRequestQueue({ canApprove: false, canFulfill: true })).toBe('FULFILLMENT')
    expect(defaultServiceRequestQueue({ canApprove: false, canFulfill: false })).toBe('MY')
  })
})

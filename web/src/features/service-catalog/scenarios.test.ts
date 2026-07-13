import { describe, expect, it } from 'vitest'

import { findServiceScenario, serviceScenarios } from './scenarios'

describe('service catalog scenarios', () => {
  it('keeps stable unique scenario and category mappings', () => {
    expect(new Set(serviceScenarios.map((item) => item.key)).size).toBe(serviceScenarios.length)
    expect(serviceScenarios.map((item) => item.categoryCode)).toEqual([
      'ACCOUNT',
      'DEVICE',
      'NETWORK',
      'SOFTWARE',
      'EMAIL',
      'SECURITY',
      'ONBOARDING',
      'BUSINESS_SYSTEM',
      'ACCESS_REQUEST',
      'DEVELOPER_PLATFORM',
      'DATA_SERVICE',
      'OTHER',
    ])
  })

  it('returns only known templates for ticket prefilling', () => {
    expect(findServiceScenario('network-issue')?.requestTitle).toContain('网络')
    expect(findServiceScenario('unknown')).toBeUndefined()
    expect(findServiceScenario(undefined)).toBeUndefined()
  })
})

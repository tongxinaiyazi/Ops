import { mount } from '@vue/test-utils'
import { describe, expect, it } from 'vitest'

import StatusBadge from './StatusBadge.vue'

describe('StatusBadge', () => {
  it('maps controlled Agent states to a readable label and tone', () => {
    const wrapper = mount(StatusBadge, { props: { status: 'WAITING_CONFIRMATION' } })

    expect(wrapper.text()).toContain('等待确认')
    expect(wrapper.classes()).toContain('status-badge--warning')
    wrapper.unmount()
  })

  it('keeps an unknown backend status visible for diagnostics', () => {
    const wrapper = mount(StatusBadge, { props: { status: 'NEW_SAFE_STATE' } })

    expect(wrapper.text()).toContain('NEW_SAFE_STATE')
    expect(wrapper.classes()).toContain('status-badge--neutral')
    wrapper.unmount()
  })
})

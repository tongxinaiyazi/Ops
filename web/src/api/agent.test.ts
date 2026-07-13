import { describe, expect, it } from 'vitest'

import { decodeStreamEvent, parseSseFrame } from './agent'

describe('Agent SSE protocol decoder', () => {
  it('decodes an authorized knowledge citation without inventing fields', () => {
    const event = decodeStreamEvent(
      'citation.added',
      JSON.stringify({
        documentId: 'doc-1',
        documentTitle: 'VPN 认证失败处理手册',
        version: 3,
        location: 'chunk-2',
        excerpt: '检查设备时间并重新同步 MFA。',
      }),
    )

    expect(event).toEqual({
      type: 'citation.added',
      citation: {
        documentId: 'doc-1',
        documentTitle: 'VPN 认证失败处理手册',
        version: 3,
        location: 'chunk-2',
        excerpt: '检查设备时间并重新同步 MFA。',
      },
    })
  })

  it('decodes the immutable ticket proposal preview', () => {
    const event = decodeStreamEvent(
      'proposal.created',
      JSON.stringify({
        id: 'proposal-1',
        runId: 'run-1',
        actionType: 'CREATE_TICKET',
        payload: {
          title: 'VPN 认证失败',
          description: 'MFA 校验失败',
          categoryId: 'network-category',
          priority: 'HIGH',
        },
        payloadHash: 'a'.repeat(64),
        expiresAt: '2026-07-11T08:00:00Z',
        status: 'PENDING',
      }),
    )

    expect(event?.type).toBe('proposal.created')
    if (event?.type !== 'proposal.created') throw new Error('proposal event expected')
    expect(event.proposal.payload.priority).toBe('HIGH')
    expect(event.proposal.payloadHash).toHaveLength(64)
  })

  it('handles standard SSE frames and rejects malformed payloads', () => {
    expect(parseSseFrame('event: run.started\ndata: {"runId":"run-1"}\n')).toEqual({
      type: 'run.started',
      runId: 'run-1',
    })
    expect(parseSseFrame('event: proposal.created\ndata: {"id":1}\n')).toBeNull()
    expect(decodeStreamEvent('assistant.delta', 'not-json')).toBeNull()
  })
})

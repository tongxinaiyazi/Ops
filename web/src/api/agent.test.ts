import { afterEach, describe, expect, it, vi } from 'vitest'

import { agentApi, decodeStreamEvent, parseSseFrame } from './agent'

afterEach(() => {
  vi.unstubAllGlobals()
})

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
    if (event.proposal.actionType !== 'CREATE_TICKET') throw new Error('ticket proposal expected')
    expect(event.proposal.payload.priority).toBe('HIGH')
    expect(event.proposal.payloadHash).toHaveLength(64)
  })

  it('decodes an immutable service request proposal without broadening its fields', () => {
    const event = decodeStreamEvent(
      'proposal.created',
      JSON.stringify({
        id: 'proposal-2',
        runId: 'run-2',
        actionType: 'SUBMIT_SERVICE_REQUEST',
        payload: {
          catalogItemId: 'catalog-1',
          subject: 'IDE 专业版许可证',
          justification: '项目开发需要调试工具',
          neededBy: '2026-07-20',
        },
        payloadHash: 'b'.repeat(64),
        expiresAt: '2026-07-14T08:00:00Z',
        status: 'PENDING',
      }),
    )

    expect(event?.type).toBe('proposal.created')
    if (event?.type !== 'proposal.created') throw new Error('proposal event expected')
    if (event.proposal.actionType !== 'SUBMIT_SERVICE_REQUEST') {
      throw new Error('service request proposal expected')
    }
    expect(event.proposal.payload).toEqual({
      catalogItemId: 'catalog-1',
      subject: 'IDE 专业版许可证',
      justification: '项目开发需要调试工具',
      neededBy: '2026-07-20',
    })
  })

  it('handles standard SSE frames and rejects malformed payloads', () => {
    expect(parseSseFrame('event: run.started\ndata: {"runId":"run-1"}\n')).toEqual({
      type: 'run.started',
      runId: 'run-1',
    })
    expect(parseSseFrame('event: proposal.created\ndata: {"id":1}\n')).toBeNull()
    expect(decodeStreamEvent('assistant.delta', 'not-json')).toBeNull()
  })

  it('requests the latest conversation messages with an encoded object id', async () => {
    const response = {
      items: [],
      page: 0,
      size: 100,
      total: 0,
      totalPages: 0,
    }
    const fetchMock = vi.fn().mockResolvedValue(new Response(JSON.stringify(response), {
      status: 200,
      headers: { 'Content-Type': 'application/json' },
    }))
    vi.stubGlobal('fetch', fetchMock)

    await expect(agentApi.conversationMessages('conversation/with reserved?', 0, 100))
      .resolves.toEqual(response)
    expect(fetchMock).toHaveBeenCalledWith(
      '/api/v1/agent/conversations/conversation%2Fwith%20reserved%3F/messages?page=0&size=100',
      expect.objectContaining({ credentials: 'include' }),
    )
  })
})

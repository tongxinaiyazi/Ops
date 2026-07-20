import { afterEach, describe, expect, it, vi } from 'vitest'

import { serviceRequestApi } from './service-requests'

afterEach(() => {
  vi.unstubAllGlobals()
})

describe('service request API', () => {
  it('sends the idempotency key when a service request is submitted', async () => {
    const detail = { id: 'request-1', requestNo: 'SR-20260714-0001' }
    const fetchMock = vi.fn().mockResolvedValue(new Response(JSON.stringify(detail), {
      status: 200,
      headers: { 'Content-Type': 'application/json' },
    }))
    vi.stubGlobal('fetch', fetchMock)

    await serviceRequestApi.create({
      catalogItemId: 'catalog-1',
      subject: '申请 IntelliJ IDEA 许可证',
      justification: '项目开发需要使用企业版开发工具。',
    }, 'request-key-1')

    expect(fetchMock).toHaveBeenCalledWith(
      '/api/v1/service-requests',
      expect.objectContaining({
        method: 'POST',
        credentials: 'include',
        headers: expect.any(Headers),
      }),
    )
    const headers = fetchMock.mock.calls[0]?.[1]?.headers
    expect(headers).toBeInstanceOf(Headers)
    expect((headers as Headers).get('Idempotency-Key')).toBe('request-key-1')
  })

  it('encodes object ids and sends an optimistic version with approval decisions', async () => {
    const detail = { id: 'request/with reserved?', requestNo: 'SR-1' }
    const fetchMock = vi.fn().mockResolvedValue(new Response(JSON.stringify(detail), {
      status: 200,
      headers: { 'Content-Type': 'application/json' },
    }))
    vi.stubGlobal('fetch', fetchMock)

    await serviceRequestApi.decide('request/with reserved?', 'APPROVE', 4, '已核对用途')

    expect(fetchMock).toHaveBeenCalledWith(
      '/api/v1/service-requests/request%2Fwith%20reserved%3F/approval',
      expect.objectContaining({
        method: 'POST',
        body: JSON.stringify({ decision: 'APPROVE', version: 4, comment: '已核对用途' }),
      }),
    )
  })
})

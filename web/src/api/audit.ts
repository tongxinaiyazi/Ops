import { request } from './http'
import type { AuditEvent, PageResponse } from './types'

export interface AuditQuery {
  page: number
  size: number
  keyword?: string
  result?: AuditEvent['result']
  category?: string
}

export const auditApi = {
  list(query: AuditQuery): Promise<PageResponse<AuditEvent>> {
    const search = new URLSearchParams({ page: String(query.page), size: String(query.size) })
    if (query.keyword) search.set('keyword', query.keyword)
    if (query.result) search.set('result', query.result)
    if (query.category) search.set('category', query.category)
    return request<PageResponse<AuditEvent>>(`/audit/events?${search.toString()}`)
  },
}

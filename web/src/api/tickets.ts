import { request } from './http'
import type {
  CreateTicketRequest,
  PageResponse,
  TicketCategory,
  TicketDetail,
  TicketStatus,
  TicketSummary,
} from './types'

export type TicketQueue = 'ALL' | 'REQUESTED_BY_ME' | 'ASSIGNED_TO_ME' | 'UNASSIGNED' | 'SLA_RISK'

export interface TicketListQuery {
  page: number
  size: number
  keyword?: string
  status?: TicketStatus
  queue?: TicketQueue
}

function toQueryString(query: TicketListQuery): string {
  const search = new URLSearchParams({ page: String(query.page), size: String(query.size) })
  if (query.keyword) search.set('keyword', query.keyword)
  if (query.status) search.set('status', query.status)
  if (query.queue) search.set('queue', query.queue)
  return search.toString()
}

export const ticketApi = {
  list(query: TicketListQuery): Promise<PageResponse<TicketSummary>> {
    return request<PageResponse<TicketSummary>>(`/tickets?${toQueryString(query)}`)
  },

  get(id: string): Promise<TicketDetail> {
    return request<TicketDetail>(`/tickets/${encodeURIComponent(id)}`)
  },

  changeStatus(
    id: string,
    status: TicketStatus,
    version: number,
    comment?: string,
  ): Promise<TicketDetail> {
    return request<TicketDetail>(`/tickets/${encodeURIComponent(id)}/status`, {
      method: 'PATCH',
      body: { status, version, ...(comment ? { comment } : {}) },
    })
  },

  assign(id: string, assigneeId: string, version: number): Promise<TicketDetail> {
    return request<TicketDetail>(`/tickets/${encodeURIComponent(id)}/assignee`, {
      method: 'PATCH',
      body: { assigneeId, version },
    })
  },

  comment(id: string, body: string): Promise<undefined> {
    return request<undefined>(`/tickets/${encodeURIComponent(id)}/comments`, {
      method: 'POST',
      body: { body },
    })
  },

  categories(): Promise<TicketCategory[]> {
    return request<TicketCategory[]>('/tickets/categories')
  },

  create(payload: CreateTicketRequest, idempotencyKey: string): Promise<TicketDetail> {
    return request<TicketDetail>('/tickets', {
      method: 'POST',
      body: payload,
      headers: { 'Idempotency-Key': idempotencyKey },
    })
  },
}

import { request } from './http'
import type {
  CreateServiceRequestRequest,
  PageResponse,
  ServiceCatalogItem,
  ServiceRequestDetail,
  ServiceRequestSummary,
  ServiceRequestStatus,
} from './types'

export type ServiceRequestQueue = 'MY' | 'APPROVAL' | 'FULFILLMENT'
export type ServiceRequestDecision = 'APPROVE' | 'REJECT'

export interface ServiceRequestListQuery {
  page: number
  size: number
  queue: ServiceRequestQueue
  status?: ServiceRequestStatus
}

function toQueryString(query: ServiceRequestListQuery): string {
  const search = new URLSearchParams({
    page: String(query.page),
    size: String(query.size),
    queue: query.queue,
  })
  if (query.status) search.set('status', query.status)
  return search.toString()
}

export const serviceCatalogApi = {
  list(): Promise<ServiceCatalogItem[]> {
    return request<ServiceCatalogItem[]>('/service-catalog/items')
  },
}

export const serviceRequestApi = {
  list(query: ServiceRequestListQuery): Promise<PageResponse<ServiceRequestSummary>> {
    return request<PageResponse<ServiceRequestSummary>>(`/service-requests?${toQueryString(query)}`)
  },

  get(id: string): Promise<ServiceRequestDetail> {
    return request<ServiceRequestDetail>(`/service-requests/${encodeURIComponent(id)}`)
  },

  create(payload: CreateServiceRequestRequest, idempotencyKey: string): Promise<ServiceRequestDetail> {
    return request<ServiceRequestDetail>('/service-requests', {
      method: 'POST',
      body: payload,
      headers: { 'Idempotency-Key': idempotencyKey },
    })
  },

  decide(
    id: string,
    decision: ServiceRequestDecision,
    version: number,
    comment?: string,
  ): Promise<ServiceRequestDetail> {
    return request<ServiceRequestDetail>(`/service-requests/${encodeURIComponent(id)}/approval`, {
      method: 'POST',
      body: { decision, version, ...(comment ? { comment } : {}) },
    })
  },

  startFulfillment(id: string, version: number): Promise<ServiceRequestDetail> {
    return request<ServiceRequestDetail>(`/service-requests/${encodeURIComponent(id)}/fulfillment/start`, {
      method: 'POST',
      body: { version },
    })
  },

  completeFulfillment(id: string, version: number, comment: string): Promise<ServiceRequestDetail> {
    return request<ServiceRequestDetail>(`/service-requests/${encodeURIComponent(id)}/fulfillment/complete`, {
      method: 'POST',
      body: { version, comment },
    })
  },

  cancel(id: string, version: number, comment: string): Promise<ServiceRequestDetail> {
    return request<ServiceRequestDetail>(`/service-requests/${encodeURIComponent(id)}/cancel`, {
      method: 'POST',
      body: { version, comment },
    })
  },
}

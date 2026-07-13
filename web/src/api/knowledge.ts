import { request } from './http'
import type {
  CreateKnowledgeDocumentRequest,
  DocumentStatus,
  KnowledgeDocument,
  PageResponse,
  PublishKnowledgeDocumentResponse,
} from './types'

export interface KnowledgeQuery {
  page: number
  size: number
  keyword?: string
  status?: DocumentStatus
}

export const knowledgeApi = {
  list(query: KnowledgeQuery): Promise<PageResponse<KnowledgeDocument>> {
    const search = new URLSearchParams({ page: String(query.page), size: String(query.size) })
    if (query.keyword) search.set('keyword', query.keyword)
    if (query.status) search.set('status', query.status === 'REVIEWING' ? 'REVIEW' : query.status)
    return request<PageResponse<KnowledgeDocument>>(`/knowledge/documents?${search.toString()}`)
  },

  create(payload: CreateKnowledgeDocumentRequest): Promise<KnowledgeDocument> {
    return request<KnowledgeDocument>('/knowledge/documents', {
      method: 'POST',
      body: payload,
    })
  },

  publish(documentId: string, version: number): Promise<PublishKnowledgeDocumentResponse> {
    return request<PublishKnowledgeDocumentResponse>(
      `/knowledge/documents/${encodeURIComponent(documentId)}/publish`,
      { method: 'POST', body: { version } },
    )
  },
}

import { ApiError, buildApiUrl, request } from './http'
import { getAccessToken } from './token-vault'
import type {
  ActionProposal,
  AgentCitation,
  AgentRunCreated,
  AgentStreamEvent,
  ConversationMessage,
  ConversationSummary,
  PageResponse,
  TicketPriority,
} from './types'

export interface StartRunRequest {
  conversationId?: string
  message: string
}

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === 'object' && value !== null
}

function stringValue(record: Record<string, unknown>, key: string): string | null {
  const value = record[key]
  return typeof value === 'string' ? value : null
}

function isTicketPriority(value: string | null): value is TicketPriority {
  return value === 'LOW' || value === 'MEDIUM' || value === 'HIGH' || value === 'URGENT'
}

function isProposalStatus(value: string | null): value is ActionProposal['status'] {
  return (
    value === 'PENDING' ||
    value === 'CONFIRMED' ||
    value === 'REJECTED' ||
    value === 'EXPIRED' ||
    value === 'EXECUTED' ||
    value === 'FAILED'
  )
}

function parseCitation(payload: Record<string, unknown>): AgentCitation | null {
  const documentId = stringValue(payload, 'documentId')
  const documentTitle = stringValue(payload, 'documentTitle')
  const version = payload.version
  const location = stringValue(payload, 'location')
  const excerpt = stringValue(payload, 'excerpt')
  if (!documentId || !documentTitle || typeof version !== 'number' || !location || !excerpt) {
    return null
  }
  return { documentId, documentTitle, version, location, excerpt }
}

function parseProposal(payload: Record<string, unknown>): ActionProposal | null {
  const id = stringValue(payload, 'id')
  const runId = stringValue(payload, 'runId')
  const actionType = stringValue(payload, 'actionType')
  const payloadHash = stringValue(payload, 'payloadHash')
  const expiresAt = stringValue(payload, 'expiresAt')
  const status = stringValue(payload, 'status')
  const rawPreview = payload.payload
  if (
    !id ||
    !runId ||
    (actionType !== 'CREATE_TICKET' && actionType !== 'SUBMIT_SERVICE_REQUEST') ||
    !payloadHash ||
    !expiresAt ||
    !isProposalStatus(status) ||
    !isRecord(rawPreview)
  ) {
    return null
  }

  let proposal: ActionProposal
  if (actionType === 'CREATE_TICKET') {
    const title = stringValue(rawPreview, 'title')
    const description = stringValue(rawPreview, 'description')
    const categoryId = stringValue(rawPreview, 'categoryId')
    const priority = stringValue(rawPreview, 'priority')
    if (!title || !description || !categoryId || !isTicketPriority(priority)) {
      return null
    }
    proposal = {
      id,
      runId,
      actionType,
      payload: { title, description, categoryId, priority },
      payloadHash,
      expiresAt,
      status,
    }
  } else {
    const catalogItemId = stringValue(rawPreview, 'catalogItemId')
    const subject = stringValue(rawPreview, 'subject')
    const justification = stringValue(rawPreview, 'justification')
    const neededByValue = rawPreview.neededBy
    if (
      !catalogItemId ||
      !subject ||
      !justification ||
      (neededByValue !== null && neededByValue !== undefined && typeof neededByValue !== 'string')
    ) {
      return null
    }
    proposal = {
      id,
      runId,
      actionType,
      payload: {
        catalogItemId,
        subject,
        justification,
        neededBy: typeof neededByValue === 'string' ? neededByValue : null,
      },
      payloadHash,
      expiresAt,
      status,
    }
  }
  const executedResourceId = payload.executedResourceId
  if (typeof executedResourceId === 'string' || executedResourceId === null) {
    proposal.executedResourceId = executedResourceId
  }
  return proposal
}

export function decodeStreamEvent(eventName: string, rawData: string): AgentStreamEvent | null {
  let payload: unknown
  try {
    payload = JSON.parse(rawData)
  } catch {
    return null
  }
  if (!isRecord(payload)) {
    return null
  }
  const payloadType = stringValue(payload, 'type')
  const type = eventName || payloadType || ''

  if (type === 'assistant.delta') {
    const delta = stringValue(payload, 'delta')
    return delta === null ? null : { type, delta }
  }
  if (type === 'citation.added') {
    const citation = parseCitation(payload)
    return citation ? { type, citation } : null
  }
  if (type === 'proposal.created') {
    const proposal = parseProposal(payload)
    return proposal ? { type, proposal } : null
  }
  if (type === 'tool.started' || type === 'tool.completed') {
    const toolCallId = stringValue(payload, 'toolCallId')
    const toolName = stringValue(payload, 'toolName')
    const status = stringValue(payload, 'status')
    if (
      !toolCallId ||
      !toolName ||
      (status !== 'RUNNING' && status !== 'COMPLETED' && status !== 'FAILED')
    ) {
      return null
    }
    return { type, toolCallId, toolName, status }
  }
  if (
    type === 'run.started' ||
    type === 'run.waiting_confirmation' ||
    type === 'run.completed' ||
    type === 'heartbeat'
  ) {
    const runId = stringValue(payload, 'runId')
    return runId ? { type, runId } : null
  }
  if (type === 'run.failed') {
    const runId = stringValue(payload, 'runId')
    const errorCode = stringValue(payload, 'errorCode')
    const message = stringValue(payload, 'message')
    return runId && errorCode && message ? { type, runId, errorCode, message } : null
  }
  return null
}

export function parseSseFrame(frame: string): AgentStreamEvent | null {
  let eventName = ''
  const dataLines: string[] = []
  for (const line of frame.split('\n')) {
    if (line.startsWith('event:')) {
      eventName = line.slice(6).trim()
    } else if (line.startsWith('data:')) {
      dataLines.push(line.slice(5).trimStart())
    }
  }
  if (dataLines.length === 0) {
    return null
  }
  return decodeStreamEvent(eventName, dataLines.join('\n'))
}

export const agentApi = {
  conversations(page = 0, size = 30): Promise<PageResponse<ConversationSummary>> {
    return request<PageResponse<ConversationSummary>>(
      `/agent/conversations?page=${String(page)}&size=${String(size)}`,
    )
  },

  conversationMessages(
    conversationId: string,
    page = 0,
    size = 100,
  ): Promise<PageResponse<ConversationMessage>> {
    return request<PageResponse<ConversationMessage>>(
      `/agent/conversations/${encodeURIComponent(conversationId)}/messages?page=${String(page)}&size=${String(size)}`,
    )
  },

  startRun(payload: StartRunRequest, idempotencyKey: string): Promise<AgentRunCreated> {
    return request<AgentRunCreated>('/agent/runs', {
      method: 'POST',
      body: payload,
      headers: { 'Idempotency-Key': idempotencyKey },
    })
  },

  confirmProposal(proposalId: string, idempotencyKey: string): Promise<ActionProposal> {
    return request<ActionProposal>(
      `/agent/action-proposals/${encodeURIComponent(proposalId)}/confirm`,
      {
        method: 'POST',
        headers: { 'Idempotency-Key': idempotencyKey },
      },
    )
  },

  rejectProposal(proposalId: string): Promise<ActionProposal> {
    return request<ActionProposal>(
      `/agent/action-proposals/${encodeURIComponent(proposalId)}/reject`,
      { method: 'POST' },
    )
  },

  async streamRun(
    runId: string,
    signal: AbortSignal,
    onEvent: (event: AgentStreamEvent) => void,
  ): Promise<void> {
    const headers = new Headers({ Accept: 'text/event-stream' })
    const token = getAccessToken()
    if (token) headers.set('Authorization', `Bearer ${token}`)

    const response = await fetch(
      buildApiUrl(`/agent/runs/${encodeURIComponent(runId)}/events`),
      { method: 'GET', headers, credentials: 'include', signal },
    )
    if (!response.ok || !response.body) {
      throw new ApiError({
        title: 'Agent 事件流连接失败',
        status: response.status,
        detail: response.status === 401 ? '登录状态已失效，请重新登录。' : '无法接收运行进度。',
      })
    }

    const reader = response.body.pipeThrough(new TextDecoderStream()).getReader()
    let buffer = ''
    for (;;) {
      const { value, done } = await reader.read()
      if (done) break
      buffer += value.replace(/\r\n/g, '\n')
      let boundary = buffer.indexOf('\n\n')
      while (boundary >= 0) {
        const event = parseSseFrame(buffer.slice(0, boundary))
        buffer = buffer.slice(boundary + 2)
        if (event) onEvent(event)
        boundary = buffer.indexOf('\n\n')
      }
    }
  },
}

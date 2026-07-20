import { describe, expect, it } from 'vitest'

import type { ConversationMessage } from '@/api/types'
import {
  deduplicateAgentCitations,
  shouldSendMessageOnKeydown,
  sortConversationMessagesChronologically,
} from './chat-interactions'

function message(
  id: string,
  createdAt: string,
  role: ConversationMessage['role'] = 'ASSISTANT',
): ConversationMessage {
  return {
    id,
    runId: `run-${id}`,
    role,
    content: id,
    citations: [],
    createdAt,
  }
}

describe('Agent chat interactions', () => {
  it('uses Enter to send while preserving Shift+Enter and IME composition', () => {
    expect(shouldSendMessageOnKeydown(
      { key: 'Enter', shiftKey: false, isComposing: false },
      false,
    )).toBe(true)
    expect(shouldSendMessageOnKeydown(
      { key: 'Enter', shiftKey: true, isComposing: false },
      false,
    )).toBe(false)
    expect(shouldSendMessageOnKeydown(
      { key: 'Enter', shiftKey: false, isComposing: true },
      false,
    )).toBe(false)
    expect(shouldSendMessageOnKeydown(
      { key: 'Enter', shiftKey: false, isComposing: false },
      true,
    )).toBe(false)
  })

  it('orders a newest-first API page chronologically without mutating it', () => {
    const newestFirst = [
      message('message-3', '2026-07-13T10:02:00Z'),
      message('message-2', '2026-07-13T10:01:00Z'),
      message('message-1', '2026-07-13T10:01:00Z', 'USER'),
    ]

    expect(sortConversationMessagesChronologically(newestFirst).map((item) => item.id))
      .toEqual(['message-1', 'message-2', 'message-3'])
    expect(newestFirst.map((item) => item.id))
      .toEqual(['message-3', 'message-2', 'message-1'])
  })

  it('keeps one citation per document version and location', () => {
    const citations = [
      {
        documentId: 'document-vpn',
        documentTitle: 'VPN 手册',
        version: 2,
        location: 'chunk-3',
        excerpt: '第一次召回摘要',
      },
      {
        documentId: 'document-vpn',
        documentTitle: 'VPN 手册',
        version: 2,
        location: 'chunk-3',
        excerpt: '重复召回摘要',
      },
      {
        documentId: 'document-vpn',
        documentTitle: 'VPN 手册',
        version: 3,
        location: 'chunk-3',
        excerpt: '新版本摘要',
      },
    ]

    expect(deduplicateAgentCitations(citations)).toEqual([citations[0], citations[2]])
  })
})

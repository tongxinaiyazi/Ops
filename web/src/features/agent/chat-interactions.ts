import type { AgentCitation, ConversationMessage } from '@/api/types'

export interface ComposerKeyEvent {
  key: string
  shiftKey: boolean
  isComposing: boolean
}

export function shouldSendMessageOnKeydown(
  event: ComposerKeyEvent,
  compositionActive: boolean,
): boolean {
  return event.key === 'Enter' && !event.shiftKey && !event.isComposing && !compositionActive
}

export function sortConversationMessagesChronologically(
  messages: readonly ConversationMessage[],
): ConversationMessage[] {
  return [...messages].sort((left, right) => {
    const createdAtComparison = left.createdAt.localeCompare(right.createdAt)
    return createdAtComparison !== 0 ? createdAtComparison : left.id.localeCompare(right.id)
  })
}

export function deduplicateAgentCitations(
  citations: readonly AgentCitation[],
): AgentCitation[] {
  const seen = new Set<string>()
  return citations.filter((citation) => {
    const key = `${citation.documentId}\u0000${String(citation.version)}\u0000${citation.location}`
    if (seen.has(key)) return false
    seen.add(key)
    return true
  })
}

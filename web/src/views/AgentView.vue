<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ChatLineRound, CircleCheck, Connection, Document, Plus, Promotion } from '@element-plus/icons-vue'
import { ElMessage, ElMessageBox } from 'element-plus'

import { agentApi } from '@/api/agent'
import { getErrorMessage } from '@/api/http'
import { serviceCatalogApi } from '@/api/service-requests'
import { ticketApi } from '@/api/tickets'
import type {
  ActionProposal,
  AgentCitation,
  AgentRunStatus,
  AgentStreamEvent,
  AgentToolTrace,
  ConversationMessage,
  ConversationSummary,
  ServiceCatalogItem,
  TicketCategory,
} from '@/api/types'
import PageHeader from '@/components/PageHeader.vue'
import StatusBadge from '@/components/StatusBadge.vue'
import {
  deduplicateAgentCitations,
  shouldSendMessageOnKeydown,
  sortConversationMessagesChronologically,
} from '@/features/agent/chat-interactions'
import { formatDateTime } from '@/utils/format'
import { useSessionStore } from '@/stores/session'
import { workspaceModeFor } from '@/auth/access-control'

const router = useRouter()
const session = useSessionStore()
const conversations = ref<ConversationSummary[]>([])
const categories = ref<TicketCategory[]>([])
const serviceCatalogItems = ref<ServiceCatalogItem[]>([])
const loadingConversations = ref(true)
const conversationsError = ref('')
const currentConversationId = ref<string | null>(null)
const conversationMessages = ref<ConversationMessage[]>([])
const loadingMessages = ref(false)
const messagesError = ref('')
const messagesTotal = ref(0)
const currentRunId = ref<string | null>(null)
const message = ref('')
const composerComposing = ref(false)
const assistantContentRef = ref<HTMLElement | null>(null)
const assistantText = ref('')
const runStatus = ref<AgentRunStatus | null>(null)
const runError = ref('')
const toolTraces = ref<AgentToolTrace[]>([])
const citations = ref<AgentCitation[]>([])
const proposal = ref<ActionProposal | null>(null)
const sending = ref(false)
const decidingProposal = ref(false)
let streamAbortController: AbortController | null = null
let historyLoadSequence = 0

const composerDisabled = computed(() => sending.value || proposal.value?.status === 'PENDING')
const canSend = computed(() => message.value.trim().length > 0 && !composerDisabled.value)
const selectedConversation = computed(() =>
  conversations.value.find((item) => item.id === currentConversationId.value),
)
const historyLimited = computed(() => messagesTotal.value > conversationMessages.value.length)
const hasRunOutput = computed(() =>
  sending.value ||
  toolTraces.value.length > 0 ||
  assistantText.value.length > 0 ||
  citations.value.length > 0 ||
  proposal.value !== null ||
  runError.value.length > 0,
)
const showWelcome = computed(() => currentConversationId.value === null && !hasRunOutput.value)
const ticketProposal = computed(() =>
  proposal.value?.actionType === 'CREATE_TICKET' ? proposal.value : null,
)
const serviceRequestProposal = computed(() =>
  proposal.value?.actionType === 'SUBMIT_SERVICE_REQUEST' ? proposal.value : null,
)
const categoryName = computed(() => {
  const categoryId = ticketProposal.value?.payload.categoryId
  if (!categoryId) return ''
  return categories.value.find((item) => item.id === categoryId)?.name ?? categoryId
})
const serviceCatalogItemName = computed(() => {
  const catalogItemId = serviceRequestProposal.value?.payload.catalogItemId
  if (!catalogItemId) return ''
  return serviceCatalogItems.value.find((item) => item.id === catalogItemId)?.name ?? catalogItemId
})

const workspaceMode = computed(() => workspaceModeFor(session.user))
const presentation = computed(() => {
  if (workspaceMode.value === 'ADMIN') {
    return {
      title: 'Agent 治理助手',
      description: '在全局授权范围内检查工单和知识证据，所有业务写入仍需人工确认。',
      welcomeTitle: '从全组织服务数据中获得可审计的治理线索',
      welcomeDescription: 'Agent 工具仍受白名单、轮次、超时和审计约束，不会获得任意系统写权限。',
    }
  }
  if (workspaceMode.value === 'LEAD_ENGINEER') {
    return {
      title: '首席工程师 Copilot',
      description: '结合全组织工单与企业知识辅助跨部门排障，工具调用和引用来源全程可见。',
      welcomeTitle: '从全组织工单与可信知识中形成可执行的处理建议',
      welcomeDescription: 'Copilot 可以读取授权范围内的工单和知识，但不能获得管理员权限或绕过人工确认。',
    }
  }
  if (workspaceMode.value === 'APPROVER') {
    return {
      title: '审批 Copilot',
      description: '结合本人服务记录与可信知识辅助判断，审批决定始终由你在申请详情中完成。',
      welcomeTitle: '在不放宽审批权限的前提下获得可追溯建议',
      welcomeDescription: 'Copilot 可以读取你本人的申请和授权知识，但不能代替你审批、接单或完成履约。',
    }
  }
  if (workspaceMode.value === 'ENGINEER') {
    return {
      title: '工程师 Copilot',
      description: '结合部门工单与企业知识辅助排障，工具调用和引用来源全程可见。',
      welcomeTitle: '把部门工单上下文与可信知识组合成处理建议',
      welcomeDescription: 'Copilot 可以读取授权范围内的工单和知识，但不能绕过状态机或直接修改业务数据。',
    }
  }
  return {
    title: 'Agent 自助助手',
    description: '基于权限感知 RAG 自助排障；需要人工服务时先生成工单提案。',
    welcomeTitle: '从企业知识和我的服务记录中获得可追溯答案',
    welcomeDescription: '创建工单时先生成不可变提案，由你检查并确认后才会执行。',
  }
})

const suggestions = computed(() => {
  if (workspaceMode.value === 'ADMIN') {
    return [
      '列出全组织最近的工单，并指出需要关注的处理状态。',
      '检索企业知识中有关 VPN 认证的处理规范，并给出引用。',
      '说明一次受控 Agent 创建工单提案时有哪些人工确认边界。',
    ]
  }
  if (workspaceMode.value === 'LEAD_ENGINEER') {
    return [
      '列出全组织最近的工单，并按部门、处理状态给出跟进建议。',
      '检索 VPN 认证失败处理手册，并给出可以协调各部门执行的排查步骤。',
      '说明首席工程师读取跨部门工单时会执行哪些权限校验。',
    ]
  }
  if (workspaceMode.value === 'APPROVER') {
    return [
      '列出我本人最近的服务申请，并说明当前进度。',
      '检索软件许可证申请规范，并给出审批时需要核对的证据。',
      '说明 Agent 为什么不能替我审批或直接完成服务申请。',
    ]
  }
  if (workspaceMode.value === 'ENGINEER') {
    return [
      '列出当前部门最近的工单，并按处理状态给出跟进建议。',
      '检索 VPN 认证失败处理手册，并给出可以回复申请人的排查步骤。',
      '说明读取工单详情和检索知识时分别会执行哪些权限校验。',
    ]
  }
  return [
    'VPN 认证失败应该怎么处理？请引用公司知识库。',
    '列出我最近的工单，并说明当前状态。',
    '列出我最近的服务申请，并说明审批或履约进度。',
    '帮我生成一个软件许可证服务申请提案，先不要提交。',
    '帮我生成一个网络故障工单提案，先不要创建。',
  ]
})

async function loadReferenceData(): Promise<void> {
  loadingConversations.value = true
  conversationsError.value = ''
  try {
    const [conversationPage, ticketCategories, catalogItems] = await Promise.all([
      agentApi.conversations(0, 30),
      ticketApi.categories(),
      serviceCatalogApi.list(),
    ])
    conversations.value = conversationPage.items
    categories.value = ticketCategories
    serviceCatalogItems.value = catalogItems
  } catch (error: unknown) {
    conversationsError.value = getErrorMessage(error)
  } finally {
    loadingConversations.value = false
  }
}

async function scrollToLatestMessage(): Promise<void> {
  await nextTick()
  const container = assistantContentRef.value
  if (container) {
    container.scrollTop = container.scrollHeight
  }
}

function clearConversationHistory(): void {
  historyLoadSequence += 1
  conversationMessages.value = []
  loadingMessages.value = false
  messagesError.value = ''
  messagesTotal.value = 0
}

async function loadConversationHistory(conversationId: string): Promise<boolean> {
  const sequence = ++historyLoadSequence
  loadingMessages.value = true
  messagesError.value = ''
  conversationMessages.value = []
  messagesTotal.value = 0
  let loaded = false

  try {
    const page = await agentApi.conversationMessages(conversationId, 0, 100)
    if (sequence !== historyLoadSequence || currentConversationId.value !== conversationId) {
      return false
    }
    conversationMessages.value = sortConversationMessagesChronologically(page.items).map((item) => ({
      ...item,
      citations: deduplicateAgentCitations(item.citations),
    }))
    messagesTotal.value = page.total
    loaded = true
  } catch (error: unknown) {
    if (sequence === historyLoadSequence && currentConversationId.value === conversationId) {
      messagesError.value = getErrorMessage(error)
    }
  } finally {
    if (sequence === historyLoadSequence) {
      loadingMessages.value = false
    }
  }

  if (loaded) {
    await scrollToLatestMessage()
  }
  return loaded
}

function resetRunOutput(): void {
  streamAbortController?.abort()
  streamAbortController = null
  currentRunId.value = null
  assistantText.value = ''
  runStatus.value = null
  runError.value = ''
  toolTraces.value = []
  citations.value = []
  proposal.value = null
}

function newConversation(): void {
  currentConversationId.value = null
  message.value = ''
  clearConversationHistory()
  resetRunOutput()
}

async function selectConversation(conversation: ConversationSummary): Promise<void> {
  currentConversationId.value = conversation.id
  resetRunOutput()
  await loadConversationHistory(conversation.id)
}

function selectConversationFromPicker(event: Event): void {
  const conversationId = (event.target as HTMLSelectElement).value
  if (!conversationId) {
    newConversation()
    return
  }
  const conversation = conversations.value.find((item) => item.id === conversationId)
  if (conversation) {
    void selectConversation(conversation)
  }
}

function useSuggestion(value: string): void {
  message.value = value
}

function messageRoleLabel(role: ConversationMessage['role']): string {
  const labels: Record<ConversationMessage['role'], string> = {
    USER: '你',
    ASSISTANT: 'Agent',
    TOOL: '工具结果',
  }
  return labels[role]
}

function handleComposerKeydown(event: KeyboardEvent): void {
  if (!shouldSendMessageOnKeydown(event, composerComposing.value)) return
  event.preventDefault()
  void submit()
}

function handleStreamEvent(event: AgentStreamEvent): void {
  if (event.type === 'run.started') {
    runStatus.value = 'RUNNING'
    return
  }
  if (event.type === 'assistant.delta') {
    assistantText.value += event.delta
    return
  }
  if (event.type === 'citation.added') {
    if (!citations.value.some((item) => item.documentId === event.citation.documentId && item.location === event.citation.location)) {
      citations.value.push(event.citation)
    }
    return
  }
  if (event.type === 'proposal.created') {
    proposal.value = event.proposal
    return
  }
  if (event.type === 'tool.started' || event.type === 'tool.completed') {
    const existing = toolTraces.value.find((item) => item.toolCallId === event.toolCallId)
    if (existing) {
      existing.status = event.status
    } else {
      toolTraces.value.push({
        toolCallId: event.toolCallId,
        toolName: event.toolName,
        status: event.status,
      })
    }
    return
  }
  if (event.type === 'run.waiting_confirmation') {
    runStatus.value = 'WAITING_CONFIRMATION'
    return
  }
  if (event.type === 'run.completed') {
    runStatus.value = 'COMPLETED'
    return
  }
  if (event.type === 'run.failed') {
    runStatus.value = 'FAILED'
    runError.value = `${event.message}（${event.errorCode}）`
  }
}

async function submit(): Promise<void> {
  const prompt = message.value.trim()
  if (!prompt || sending.value) return

  resetRunOutput()
  sending.value = true
  runStatus.value = 'QUEUED'
  try {
    const created = await agentApi.startRun(
      {
        ...(currentConversationId.value ? { conversationId: currentConversationId.value } : {}),
        message: prompt,
      },
      `agent-${crypto.randomUUID()}`,
    )
    currentConversationId.value = created.conversationId
    currentRunId.value = created.runId
    runStatus.value = created.status
    messagesError.value = ''
    loadingMessages.value = false
    conversationMessages.value = [
      ...conversationMessages.value,
      {
        id: `pending-${created.runId}`,
        runId: created.runId,
        role: 'USER',
        content: prompt,
        citations: [],
        createdAt: new Date().toISOString(),
      },
    ]
    messagesTotal.value = Math.max(messagesTotal.value + 1, conversationMessages.value.length)
    message.value = ''
    composerComposing.value = false
    await scrollToLatestMessage()

    streamAbortController = new AbortController()
    await agentApi.streamRun(created.runId, streamAbortController.signal, handleStreamEvent)
    await loadReferenceData()
    const historyLoaded = await loadConversationHistory(created.conversationId)
    if (historyLoaded && currentRunId.value === created.runId) {
      assistantText.value = ''
      citations.value = []
    }
  } catch (error: unknown) {
    if (error instanceof DOMException && error.name === 'AbortError') return
    runStatus.value = 'FAILED'
    runError.value = getErrorMessage(error)
  } finally {
    sending.value = false
    streamAbortController = null
  }
}

async function confirmProposal(): Promise<void> {
  const current = proposal.value
  if (!current || current.status !== 'PENDING') return
  const isServiceRequest = current.actionType === 'SUBMIT_SERVICE_REQUEST'
  try {
    await ElMessageBox.confirm(
      isServiceRequest
        ? '确认后将按冻结内容提交服务申请，并进入审批或履约队列。该动作具备幂等保护。'
        : '确认后将按预览内容创建一张工单。该动作具备幂等保护，但不能在此处修改参数。',
      isServiceRequest ? '确认提交服务申请提案' : '确认执行工单提案',
      {
        type: 'warning',
        confirmButtonText: isServiceRequest ? '确认提交' : '确认创建',
        cancelButtonText: '返回检查',
      },
    )
  } catch {
    return
  }

  decidingProposal.value = true
  try {
    proposal.value = await agentApi.confirmProposal(current.id, `confirm-${crypto.randomUUID()}`)
    runStatus.value = 'COMPLETED'
    ElMessage.success(isServiceRequest
      ? '服务申请已提交，重复确认不会产生第二条申请'
      : '工单已创建，重复确认不会产生第二张工单')
  } catch (error: unknown) {
    ElMessage.error(getErrorMessage(error))
  } finally {
    decidingProposal.value = false
  }
}

async function rejectProposal(): Promise<void> {
  const current = proposal.value
  if (!current || current.status !== 'PENDING') return
  decidingProposal.value = true
  try {
    proposal.value = await agentApi.rejectProposal(current.id)
    runStatus.value = 'COMPLETED'
    ElMessage.success(current.actionType === 'SUBMIT_SERVICE_REQUEST'
      ? '提案已拒绝，未提交服务申请'
      : '提案已拒绝，未创建工单')
  } catch (error: unknown) {
    ElMessage.error(getErrorMessage(error))
  } finally {
    decidingProposal.value = false
  }
}

async function openExecutedResource(): Promise<void> {
  const current = proposal.value
  const resourceId = current?.executedResourceId
  if (!current || !resourceId) return
  await router.push(current.actionType === 'SUBMIT_SERVICE_REQUEST'
    ? { name: 'service-request-detail', params: { id: resourceId } }
    : { name: 'ticket-detail', params: { id: resourceId } })
}

function toolLabel(toolName: string): string {
  const ticketScopeLabel = workspaceMode.value === 'ADMIN'
    ? '查询全局授权工单'
    : workspaceMode.value === 'LEAD_ENGINEER'
      ? '查询全组织工单'
    : workspaceMode.value === 'ENGINEER'
      ? '查询部门工单'
      : '查询我的工单'
  const labels: Record<string, string> = {
    search_knowledge: '检索企业知识',
    list_my_tickets: ticketScopeLabel,
    get_ticket_detail: '读取工单详情',
    list_my_service_requests: '查询我的服务申请',
    propose_create_ticket: '生成工单提案',
    propose_service_request: '生成服务申请提案',
  }
  return labels[toolName] ?? toolName
}

onMounted(loadReferenceData)
onBeforeUnmount(() => {
  historyLoadSequence += 1
  streamAbortController?.abort()
})
</script>

<template>
  <div class="page agent-page">
    <PageHeader :title="presentation.title" :description="presentation.description">
      <template #actions>
        <el-button :icon="Plus" @click="newConversation">新会话</el-button>
      </template>
    </PageHeader>

    <div class="agent-layout">
      <aside class="conversation-panel surface-card" aria-label="Agent 会话列表">
        <div class="conversation-panel__header">
          <strong>最近会话</strong>
          <span>仅显示本人数据</span>
        </div>
        <div v-if="conversationsError" class="conversation-error" role="alert">
          <span>{{ conversationsError }}</span>
          <el-button text type="primary" @click="loadReferenceData">重试</el-button>
        </div>
        <el-skeleton v-else-if="loadingConversations" :rows="5" animated class="conversation-loading" />
        <div v-else-if="conversations.length > 0" class="conversation-list">
          <button
            v-for="conversation in conversations"
            :key="conversation.id"
            type="button"
            class="conversation-item"
            :class="{ 'conversation-item--active': currentConversationId === conversation.id }"
            :aria-pressed="currentConversationId === conversation.id"
            @click="selectConversation(conversation)"
          >
            <span>{{ conversation.title }}</span>
            <small>{{ formatDateTime(conversation.updatedAt) }}</small>
          </button>
        </div>
        <p v-else class="conversation-empty">完成一次提问后，会话会出现在这里。</p>
      </aside>

      <div class="mobile-conversation-picker surface-card">
        <label for="mobile-conversation">选择历史会话</label>
        <select
          id="mobile-conversation"
          :value="currentConversationId ?? ''"
          :disabled="loadingConversations || Boolean(conversationsError)"
          @change="selectConversationFromPicker"
        >
          <option value="">新建会话</option>
          <option v-for="conversation in conversations" :key="conversation.id" :value="conversation.id">
            {{ conversation.title }}
          </option>
        </select>
        <span v-if="loadingConversations" role="status">正在加载会话…</span>
        <div v-else-if="conversationsError" class="mobile-conversation-error" role="alert">
          <span>{{ conversationsError }}</span>
          <el-button text type="primary" @click="loadReferenceData">重试</el-button>
        </div>
      </div>

      <section class="assistant-panel surface-card" aria-label="Agent 对话工作区">
        <header class="assistant-panel__header">
          <div>
            <span class="assistant-icon"><el-icon aria-hidden="true"><ChatLineRound /></el-icon></span>
            <div>
              <strong>{{ selectedConversation?.title ?? '新建受控会话' }}</strong>
              <small>不会展示模型隐藏思维链</small>
            </div>
          </div>
          <StatusBadge v-if="runStatus" :status="runStatus" />
        </header>

        <div ref="assistantContentRef" class="assistant-content">
          <div v-if="showWelcome" class="agent-welcome">
            <span class="agent-welcome__icon"><el-icon :size="30" aria-hidden="true"><Connection /></el-icon></span>
            <h2>{{ presentation.welcomeTitle }}</h2>
            <p>{{ presentation.welcomeDescription }}</p>
            <div class="suggestion-list" aria-label="示例问题">
              <button v-for="suggestion in suggestions" :key="suggestion" type="button" @click="useSuggestion(suggestion)">
                {{ suggestion }}
              </button>
            </div>
          </div>

          <div
            v-else
            class="conversation-log"
            role="log"
            aria-live="polite"
            :aria-busy="loadingMessages"
            aria-label="Agent 会话消息"
          >
            <div v-if="loadingMessages" class="history-loading" role="status">
              <span>正在加载会话历史…</span>
              <el-skeleton :rows="4" animated />
            </div>

            <div v-else-if="messagesError" class="history-state history-state--error" role="alert">
              <strong>会话历史加载失败</strong>
              <span>{{ messagesError }}</span>
              <el-button type="primary" plain @click="currentConversationId && loadConversationHistory(currentConversationId)">
                重新加载
              </el-button>
            </div>

            <template v-else>
              <p v-if="historyLimited" class="history-limit" role="status">
                仅展示最近 100 条消息（共 {{ messagesTotal }} 条）
              </p>
              <div v-if="conversationMessages.length > 0" class="history-message-list">
                <article
                  v-for="historyMessage in conversationMessages"
                  :key="historyMessage.id"
                  class="history-message"
                  :class="`history-message--${historyMessage.role.toLowerCase()}`"
                  :aria-label="`${messageRoleLabel(historyMessage.role)}的消息`"
                >
                  <header>
                    <strong>{{ messageRoleLabel(historyMessage.role) }}</strong>
                    <time :datetime="historyMessage.createdAt">{{ formatDateTime(historyMessage.createdAt) }}</time>
                  </header>
                  <p>{{ historyMessage.content }}</p>
                  <section
                    v-if="historyMessage.citations.length > 0"
                    class="history-citations"
                    :aria-label="`${messageRoleLabel(historyMessage.role)}消息的引用来源`"
                  >
                    <h3><el-icon aria-hidden="true"><Document /></el-icon>引用来源</h3>
                    <article
                      v-for="citation in historyMessage.citations"
                      :key="`${citation.documentId}-${citation.location}`"
                      class="citation-card"
                    >
                      <div>
                        <strong>{{ citation.documentTitle }}</strong>
                        <span>版本 {{ citation.version }} · {{ citation.location }}</span>
                      </div>
                      <p>{{ citation.excerpt }}</p>
                    </article>
                  </section>
                </article>
              </div>
              <div
                v-else-if="currentConversationId && !hasRunOutput"
                class="history-state"
                role="status"
              >
                <strong>这个会话还没有消息</strong>
                <span>发送问题后，完整对话会保存在这里。</span>
              </div>
            </template>

            <div v-if="hasRunOutput" class="run-output">
              <div v-if="sending && !assistantText && !proposal" class="agent-progress" role="status">
                <el-icon class="is-loading" aria-hidden="true"><Connection /></el-icon>
                <span>Agent 正在执行受控工具循环…</span>
              </div>

              <div v-if="toolTraces.length > 0" class="trace-card">
                <h2>工具执行轨迹</h2>
                <ul>
                  <li v-for="trace in toolTraces" :key="trace.toolCallId">
                    <el-icon aria-hidden="true"><CircleCheck v-if="trace.status === 'COMPLETED'" /><Connection v-else /></el-icon>
                    <span>{{ toolLabel(trace.toolName) }}</span>
                    <StatusBadge :status="trace.status" />
                  </li>
                </ul>
              </div>

              <article v-if="assistantText" class="assistant-answer">
                <div class="answer-heading"><el-icon aria-hidden="true"><ChatLineRound /></el-icon><h2>Agent 回答</h2></div>
                <p>{{ assistantText }}</p>
              </article>

              <section v-if="citations.length > 0" class="citation-section" aria-label="回答来源">
                <h2><el-icon aria-hidden="true"><Document /></el-icon>引用来源</h2>
                <article v-for="citation in citations" :key="`${citation.documentId}-${citation.location}`" class="citation-card">
                  <div>
                    <strong>{{ citation.documentTitle }}</strong>
                    <span>版本 {{ citation.version }} · {{ citation.location }}</span>
                  </div>
                  <p>{{ citation.excerpt }}</p>
                </article>
              </section>

              <section v-if="proposal" class="proposal-card" aria-labelledby="proposal-title">
                <div class="proposal-card__header">
                  <div>
                    <span class="proposal-kicker">人工确认点</span>
                    <h2 id="proposal-title">
                      {{ proposal.actionType === 'SUBMIT_SERVICE_REQUEST' ? '提交服务申请提案' : '创建工单提案' }}
                    </h2>
                  </div>
                  <StatusBadge :status="proposal.status" />
                </div>
                <dl v-if="ticketProposal">
                  <div><dt>标题</dt><dd>{{ ticketProposal.payload.title }}</dd></div>
                  <div><dt>分类</dt><dd>{{ categoryName }}</dd></div>
                  <div><dt>优先级</dt><dd>{{ ticketProposal.payload.priority }}</dd></div>
                  <div class="proposal-description"><dt>问题描述</dt><dd>{{ ticketProposal.payload.description }}</dd></div>
                  <div><dt>有效期至</dt><dd>{{ formatDateTime(proposal.expiresAt) }}</dd></div>
                  <div><dt>载荷校验</dt><dd class="mono" :title="proposal.payloadHash">{{ proposal.payloadHash.slice(0, 16) }}…</dd></div>
                </dl>
                <dl v-else-if="serviceRequestProposal">
                  <div><dt>申请主题</dt><dd>{{ serviceRequestProposal.payload.subject }}</dd></div>
                  <div><dt>标准服务</dt><dd>{{ serviceCatalogItemName }}</dd></div>
                  <div><dt>期望日期</dt><dd>{{ serviceRequestProposal.payload.neededBy ?? '未指定' }}</dd></div>
                  <div class="proposal-description"><dt>业务用途与必要性</dt><dd>{{ serviceRequestProposal.payload.justification }}</dd></div>
                  <div><dt>有效期至</dt><dd>{{ formatDateTime(proposal.expiresAt) }}</dd></div>
                  <div><dt>载荷校验</dt><dd class="mono" :title="proposal.payloadHash">{{ proposal.payloadHash.slice(0, 16) }}…</dd></div>
                </dl>
                <p class="proposal-note">确认时服务端会重新校验所有者、权限、过期时间和载荷哈希。</p>
                <div v-if="proposal.status === 'PENDING'" class="proposal-actions">
                  <el-button :disabled="decidingProposal" @click="rejectProposal">拒绝</el-button>
                  <el-button type="primary" :loading="decidingProposal" :icon="Promotion" @click="confirmProposal">
                    {{ proposal.actionType === 'SUBMIT_SERVICE_REQUEST' ? '确认并提交申请' : '确认并创建工单' }}
                  </el-button>
                </div>
                <el-button v-else-if="proposal.status === 'EXECUTED' && proposal.executedResourceId" type="primary" plain @click="openExecutedResource">
                  {{ proposal.actionType === 'SUBMIT_SERVICE_REQUEST' ? '查看已提交申请' : '查看已创建工单' }}
                </el-button>
              </section>

              <div v-if="runError" class="error-panel" role="alert">
                <span>{{ runError }}</span>
              </div>
            </div>
          </div>
        </div>

        <form class="composer" @submit.prevent="submit">
          <label for="agent-message">向 Agent 提问</label>
          <el-input
            id="agent-message"
            v-model="message"
            type="textarea"
            :rows="3"
            maxlength="4000"
            resize="none"
            show-word-limit
            placeholder="描述问题，或要求 Agent 先生成工单/服务申请提案…"
            :disabled="composerDisabled"
            aria-describedby="agent-message-hint"
            @compositionstart="composerComposing = true"
            @compositionend="composerComposing = false"
            @keydown="handleComposerKeydown"
          />
          <div class="composer__footer">
            <span id="agent-message-hint">Enter 发送 · Shift + Enter 换行 · 不要输入密码、Token 或 MFA 验证码</span>
            <el-button
              type="primary"
              native-type="submit"
              :icon="Promotion"
              :loading="sending"
              :disabled="!canSend"
              aria-label="发送消息"
            >
              发送
            </el-button>
          </div>
        </form>
      </section>
    </div>
  </div>
</template>

<style scoped>
.agent-page {
  display: grid;
  gap: 20px;
}

.agent-layout {
  display: grid;
  grid-template-columns: 260px minmax(0, 1fr);
  min-height: calc(100dvh - 180px);
  gap: 16px;
}

.conversation-panel {
  align-self: stretch;
  overflow: hidden;
}

.conversation-panel__header {
  display: grid;
  padding: 16px;
  border-bottom: 1px solid var(--color-border);
}

.conversation-panel__header strong { font-size: 14px; }
.conversation-panel__header span,
.conversation-item small { color: var(--color-text-muted); font-size: 11px; }

.conversation-loading { padding: 18px; }
.conversation-error { display: grid; padding: 16px; gap: 8px; color: var(--color-destructive); font-size: 13px; }
.conversation-list { display: grid; padding: 8px; gap: 4px; }

.conversation-item {
  display: grid;
  width: 100%;
  padding: 11px 10px;
  text-align: left;
  background: transparent;
  border: 1px solid transparent;
  border-radius: var(--radius-sm);
  cursor: pointer;
}

.conversation-item span { overflow: hidden; font-size: 13px; font-weight: 600; text-overflow: ellipsis; white-space: nowrap; }
.conversation-item:hover { background: var(--color-surface-muted); }
.conversation-item:focus-visible,
.suggestion-list button:focus-visible,
.mobile-conversation-picker select:focus-visible {
  outline: 2px solid var(--color-accent);
  outline-offset: 2px;
}
.conversation-item--active {
  color: var(--color-accent);
  background: var(--color-info-soft);
  border-color: color-mix(in srgb, var(--color-accent) 45%, transparent);
  box-shadow: inset 3px 0 0 var(--color-accent);
}
.conversation-empty { padding: 20px 16px; margin: 0; color: var(--color-text-muted); font-size: 13px; }

.mobile-conversation-picker { display: none; }

.assistant-panel { display: grid; grid-template-rows: auto minmax(320px, 1fr) auto; min-width: 0; overflow: hidden; }
.assistant-panel__header { display: flex; min-height: 68px; padding: 12px 18px; align-items: center; justify-content: space-between; border-bottom: 1px solid var(--color-border); }
.assistant-panel__header > div { display: flex; gap: 10px; align-items: center; }
.assistant-panel__header > div > div { display: grid; }
.assistant-panel__header small { color: var(--color-text-muted); font-size: 11px; }
.assistant-icon { display: grid; width: 36px; height: 36px; color: var(--color-accent); background: var(--color-info-soft); border-radius: 8px; place-items: center; }
.assistant-content { min-height: 0; max-height: calc(100dvh - 365px); padding: 22px; overflow-y: auto; }

.agent-welcome { display: grid; max-width: 720px; margin: 24px auto; text-align: center; justify-items: center; }
.agent-welcome__icon { display: grid; width: 62px; height: 62px; color: var(--color-accent); background: var(--color-info-soft); border: 1px solid color-mix(in srgb, var(--color-accent) 22%, transparent); border-radius: 16px; place-items: center; }
.agent-welcome h2 { margin: 18px 0 6px; font-size: 21px; }
.agent-welcome p { max-width: 62ch; margin: 0; color: var(--color-text-muted); }
.suggestion-list { display: grid; width: min(100%, 620px); margin-top: 24px; gap: 8px; }
.suggestion-list button { padding: 12px 14px; color: var(--color-secondary); text-align: left; background: var(--color-surface); border: 1px solid var(--color-border); border-radius: 8px; cursor: pointer; }
.suggestion-list button:hover { color: var(--color-accent); border-color: var(--color-accent); }

.conversation-log { display: grid; width: min(100%, 860px); margin: 0 auto; gap: 16px; }
.history-loading { display: grid; gap: 14px; color: var(--color-text-muted); font-size: 13px; }
.history-state {
  display: grid;
  padding: 28px 20px;
  gap: 6px;
  color: var(--color-text-muted);
  text-align: center;
  background: var(--color-surface-muted);
  border: 1px dashed var(--color-border);
  border-radius: var(--radius-md);
  justify-items: center;
}
.history-state strong { color: var(--color-foreground); }
.history-state--error { color: var(--color-destructive); }
.history-limit {
  padding: 8px 12px;
  margin: 0;
  color: var(--color-text-muted);
  text-align: center;
  background: var(--color-surface-muted);
  border-radius: var(--radius-sm);
  font-size: 12px;
}
.history-message-list { display: grid; gap: 16px; }
.history-message {
  display: grid;
  width: min(82%, 720px);
  padding: 14px 16px;
  gap: 10px;
  background: var(--color-surface);
  border: 1px solid var(--color-border);
  border-radius: var(--radius-md);
  box-shadow: var(--shadow-sm);
}
.history-message--user {
  color: var(--color-foreground);
  background: var(--color-info-soft);
  border-color: color-mix(in srgb, var(--color-accent) 35%, var(--color-border));
  justify-self: end;
}
.history-message--assistant,
.history-message--tool { justify-self: start; }
.history-message--tool {
  background: var(--color-surface-muted);
  border-style: dashed;
}
.history-message > header { display: flex; gap: 16px; align-items: baseline; justify-content: space-between; }
.history-message > header strong { font-size: 13px; }
.history-message > header time { color: var(--color-text-muted); font-size: 11px; }
.history-message > p { margin: 0; line-height: 1.65; overflow-wrap: anywhere; white-space: pre-wrap; }
.history-citations { display: grid; padding-top: 10px; gap: 8px; border-top: 1px solid var(--color-border); }
.history-citations h3 { display: flex; margin: 0; gap: 6px; align-items: center; color: var(--color-accent); font-size: 12px; }

.run-output { display: grid; width: 100%; gap: 16px; }
.agent-progress { display: flex; gap: 10px; align-items: center; color: var(--color-text-muted); }
.trace-card,
.assistant-answer,
.citation-section,
.proposal-card { padding: 18px; border: 1px solid var(--color-border); border-radius: var(--radius-md); }
.trace-card { background: var(--color-surface-muted); }
.trace-card h2,
.citation-section h2 { margin: 0 0 12px; font-size: 14px; }
.trace-card ul { display: grid; padding: 0; margin: 0; gap: 8px; list-style: none; }
.trace-card li { display: grid; grid-template-columns: 20px 1fr auto; gap: 8px; align-items: center; }
.answer-heading,
.citation-section h2 { display: flex; gap: 8px; align-items: center; color: var(--color-accent); }
.answer-heading h2 { margin: 0; color: var(--color-foreground); font-size: 15px; }
.assistant-answer p { margin: 12px 0 0; white-space: pre-wrap; }
.citation-section { display: grid; gap: 10px; }
.citation-card { padding: 12px 14px; background: var(--color-surface-muted); border-left: 3px solid var(--color-accent); border-radius: 4px 8px 8px 4px; }
.citation-card > div { display: flex; gap: 12px; align-items: baseline; justify-content: space-between; }
.citation-card span { color: var(--color-text-muted); font-size: 12px; }
.citation-card p { margin: 6px 0 0; color: var(--color-secondary); font-size: 13px; }

.proposal-card { border-color: color-mix(in srgb, var(--color-warning) 45%, var(--color-border)); box-shadow: var(--shadow-sm); }
.proposal-card__header { display: flex; align-items: flex-start; justify-content: space-between; }
.proposal-kicker { color: var(--color-warning); font-size: 11px; font-weight: 700; letter-spacing: .08em; text-transform: uppercase; }
.proposal-card h2 { margin: 2px 0 0; font-size: 18px; }
.proposal-card dl { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); margin: 18px 0; gap: 12px 20px; }
.proposal-card dl div { display: grid; gap: 3px; }
.proposal-card dt { color: var(--color-text-muted); font-size: 12px; }
.proposal-card dd { margin: 0; overflow-wrap: anywhere; }
.proposal-description { grid-column: 1 / -1; }
.proposal-note { color: var(--color-text-muted); font-size: 12px; }
.proposal-actions { display: flex; gap: 10px; justify-content: flex-end; }

.composer { padding: 16px 18px; border-top: 1px solid var(--color-border); }
.composer > label { display: block; margin-bottom: 7px; font-size: 13px; font-weight: 600; }
.composer__footer { display: flex; gap: 12px; margin-top: 10px; align-items: center; justify-content: space-between; }
.composer__footer span { color: var(--color-text-muted); font-size: 11px; }

@media (max-width: 1023px) {
  .agent-layout { grid-template-columns: 220px minmax(0, 1fr); }
}

@media (max-width: 767px) {
  .agent-layout { display: block; min-height: auto; }
  .conversation-panel { display: none; }
  .mobile-conversation-picker {
    display: grid;
    padding: 14px;
    margin-bottom: 12px;
    gap: 7px;
  }
  .mobile-conversation-picker label { font-size: 13px; font-weight: 600; }
  .mobile-conversation-picker select {
    width: 100%;
    min-height: 44px;
    padding: 0 12px;
    color: var(--color-foreground);
    background: var(--color-surface);
    border: 1px solid var(--color-border);
    border-radius: var(--radius-sm);
    font: inherit;
  }
  .mobile-conversation-picker > span,
  .mobile-conversation-error { color: var(--color-text-muted); font-size: 12px; }
  .mobile-conversation-error { display: flex; gap: 8px; align-items: center; justify-content: space-between; }
  .assistant-content { max-height: none; padding: 16px; }
  .assistant-panel { min-height: calc(100dvh - 190px); }
  .history-message { width: 100%; }
  .proposal-card dl { grid-template-columns: 1fr; }
  .proposal-description { grid-column: auto; }
  .citation-card > div,
  .composer__footer { align-items: flex-start; flex-direction: column; }
  .composer__footer :deep(.el-button) { width: 100%; }
  .proposal-actions { flex-direction: column-reverse; }
  .proposal-actions :deep(.el-button) { width: 100%; margin-left: 0; }
}
</style>

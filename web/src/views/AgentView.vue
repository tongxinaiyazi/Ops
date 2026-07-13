<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ChatLineRound, CircleCheck, Connection, Document, Plus, Promotion } from '@element-plus/icons-vue'
import { ElMessage, ElMessageBox } from 'element-plus'

import { agentApi } from '@/api/agent'
import { getErrorMessage } from '@/api/http'
import { ticketApi } from '@/api/tickets'
import type {
  ActionProposal,
  AgentCitation,
  AgentRunStatus,
  AgentStreamEvent,
  AgentToolTrace,
  ConversationSummary,
  TicketCategory,
} from '@/api/types'
import PageHeader from '@/components/PageHeader.vue'
import StatusBadge from '@/components/StatusBadge.vue'
import { formatDateTime } from '@/utils/format'
import { useSessionStore } from '@/stores/session'
import { workspaceModeFor } from '@/auth/access-control'

const router = useRouter()
const session = useSessionStore()
const conversations = ref<ConversationSummary[]>([])
const categories = ref<TicketCategory[]>([])
const loadingConversations = ref(true)
const conversationsError = ref('')
const currentConversationId = ref<string | null>(null)
const currentRunId = ref<string | null>(null)
const message = ref('')
const assistantText = ref('')
const runStatus = ref<AgentRunStatus | null>(null)
const runError = ref('')
const toolTraces = ref<AgentToolTrace[]>([])
const citations = ref<AgentCitation[]>([])
const proposal = ref<ActionProposal | null>(null)
const sending = ref(false)
const decidingProposal = ref(false)
let streamAbortController: AbortController | null = null

const canSend = computed(() => message.value.trim().length > 0 && !sending.value)
const selectedConversation = computed(() =>
  conversations.value.find((item) => item.id === currentConversationId.value),
)
const categoryName = computed(() => {
  const categoryId = proposal.value?.payload.categoryId
  if (!categoryId) return ''
  return categories.value.find((item) => item.id === categoryId)?.name ?? categoryId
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
    '帮我生成一个网络故障工单提案，先不要创建。',
  ]
})

async function loadReferenceData(): Promise<void> {
  loadingConversations.value = true
  conversationsError.value = ''
  try {
    const [conversationPage, ticketCategories] = await Promise.all([
      agentApi.conversations(0, 30),
      ticketApi.categories(),
    ])
    conversations.value = conversationPage.items
    categories.value = ticketCategories
  } catch (error: unknown) {
    conversationsError.value = getErrorMessage(error)
  } finally {
    loadingConversations.value = false
  }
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
  resetRunOutput()
}

function selectConversation(conversation: ConversationSummary): void {
  currentConversationId.value = conversation.id
  resetRunOutput()
}

function useSuggestion(value: string): void {
  message.value = value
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
    message.value = ''

    streamAbortController = new AbortController()
    await agentApi.streamRun(created.runId, streamAbortController.signal, handleStreamEvent)
    await loadReferenceData()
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
  try {
    await ElMessageBox.confirm(
      '确认后将按预览内容创建一张工单。该动作具备幂等保护，但不能在此处修改参数。',
      '确认执行工单提案',
      { type: 'warning', confirmButtonText: '确认创建', cancelButtonText: '返回检查' },
    )
  } catch {
    return
  }

  decidingProposal.value = true
  try {
    proposal.value = await agentApi.confirmProposal(current.id, `confirm-${crypto.randomUUID()}`)
    runStatus.value = 'COMPLETED'
    ElMessage.success('工单已创建，重复确认不会产生第二张工单')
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
    ElMessage.success('提案已拒绝，未创建工单')
  } catch (error: unknown) {
    ElMessage.error(getErrorMessage(error))
  } finally {
    decidingProposal.value = false
  }
}

async function openExecutedTicket(): Promise<void> {
  const ticketId = proposal.value?.executedResourceId
  if (ticketId) await router.push({ name: 'ticket-detail', params: { id: ticketId } })
}

function toolLabel(toolName: string): string {
  const ticketScopeLabel = workspaceMode.value === 'ADMIN'
    ? '查询全局授权工单'
    : workspaceMode.value === 'ENGINEER'
      ? '查询部门工单'
      : '查询我的工单'
  const labels: Record<string, string> = {
    search_knowledge: '检索企业知识',
    list_my_tickets: ticketScopeLabel,
    get_ticket_detail: '读取工单详情',
    propose_create_ticket: '生成工单提案',
  }
  return labels[toolName] ?? toolName
}

onMounted(loadReferenceData)
onBeforeUnmount(() => streamAbortController?.abort())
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
            @click="selectConversation(conversation)"
          >
            <span>{{ conversation.title }}</span>
            <small>{{ formatDateTime(conversation.updatedAt) }}</small>
          </button>
        </div>
        <p v-else class="conversation-empty">完成一次提问后，会话会出现在这里。</p>
      </aside>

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

        <div class="assistant-content" aria-live="polite">
          <div v-if="!currentRunId && !assistantText && !proposal" class="agent-welcome">
            <span class="agent-welcome__icon"><el-icon :size="30" aria-hidden="true"><Connection /></el-icon></span>
            <h2>{{ presentation.welcomeTitle }}</h2>
            <p>{{ presentation.welcomeDescription }}</p>
            <div class="suggestion-list" aria-label="示例问题">
              <button v-for="suggestion in suggestions" :key="suggestion" type="button" @click="useSuggestion(suggestion)">
                {{ suggestion }}
              </button>
            </div>
          </div>

          <div v-else class="run-output">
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
                  <h2 id="proposal-title">创建工单提案</h2>
                </div>
                <StatusBadge :status="proposal.status" />
              </div>
              <dl>
                <div><dt>标题</dt><dd>{{ proposal.payload.title }}</dd></div>
                <div><dt>分类</dt><dd>{{ categoryName }}</dd></div>
                <div><dt>优先级</dt><dd>{{ proposal.payload.priority }}</dd></div>
                <div class="proposal-description"><dt>问题描述</dt><dd>{{ proposal.payload.description }}</dd></div>
                <div><dt>有效期至</dt><dd>{{ formatDateTime(proposal.expiresAt) }}</dd></div>
                <div><dt>载荷校验</dt><dd class="mono" :title="proposal.payloadHash">{{ proposal.payloadHash.slice(0, 16) }}…</dd></div>
              </dl>
              <p class="proposal-note">确认时服务端会重新校验所有者、权限、过期时间和载荷哈希。</p>
              <div v-if="proposal.status === 'PENDING'" class="proposal-actions">
                <el-button :disabled="decidingProposal" @click="rejectProposal">拒绝</el-button>
                <el-button type="primary" :loading="decidingProposal" :icon="Promotion" @click="confirmProposal">
                  确认并创建工单
                </el-button>
              </div>
              <el-button v-else-if="proposal.status === 'EXECUTED' && proposal.executedResourceId" type="primary" plain @click="openExecutedTicket">
                查看已创建工单
              </el-button>
            </section>

            <div v-if="runError" class="error-panel" role="alert">
              <span>{{ runError }}</span>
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
            placeholder="描述问题，或要求 Agent 先生成工单提案…"
            :disabled="sending || proposal?.status === 'PENDING'"
            @keydown.ctrl.enter="submit"
          />
          <div class="composer__footer">
            <span>Ctrl + Enter 发送 · 不要输入密码、Token 或 MFA 验证码</span>
            <el-button type="primary" native-type="submit" :icon="Promotion" :loading="sending" :disabled="!canSend">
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
.conversation-item--active { background: var(--color-info-soft); border-color: color-mix(in srgb, var(--color-accent) 30%, transparent); }
.conversation-empty { padding: 20px 16px; margin: 0; color: var(--color-text-muted); font-size: 13px; }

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

.run-output { display: grid; max-width: 860px; margin: 0 auto; gap: 16px; }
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
  .assistant-content { max-height: none; padding: 16px; }
  .assistant-panel { min-height: calc(100dvh - 190px); }
  .proposal-card dl { grid-template-columns: 1fr; }
  .proposal-description { grid-column: auto; }
  .citation-card > div,
  .composer__footer { align-items: flex-start; flex-direction: column; }
  .composer__footer :deep(.el-button) { width: 100%; }
  .proposal-actions { flex-direction: column-reverse; }
  .proposal-actions :deep(.el-button) { width: 100%; margin-left: 0; }
}
</style>

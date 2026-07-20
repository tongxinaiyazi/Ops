export interface UserProfile {
  id: string
  username: string
  displayName: string
  departmentId: string
  departmentName: string
  roles: string[]
  permissions: string[]
}

export interface SessionResponse {
  accessToken: string
  expiresAt: string
  user: UserProfile
}

export interface PageResponse<T> {
  items: T[]
  page: number
  size: number
  total: number
  totalPages: number
}

export type TicketStatus =
  | 'OPEN'
  | 'ASSIGNED'
  | 'IN_PROGRESS'
  | 'WAITING_REQUESTER'
  | 'RESOLVED'
  | 'CLOSED'
  | 'CANCELLED'
export type TicketPriority = 'LOW' | 'MEDIUM' | 'HIGH' | 'URGENT'

export interface TicketSummary {
  id: string
  code: string
  title: string
  status: TicketStatus
  priority: TicketPriority
  categoryName: string
  requesterName: string
  assigneeName: string | null
  slaDueAt: string | null
  updatedAt: string
  version: number
}

export interface TicketActivity {
  id: string
  type: 'CREATED' | 'STATUS_CHANGED' | 'COMMENTED' | 'ASSIGNED'
  actorName: string
  summary: string
  occurredAt: string
}

export interface TicketDetail extends TicketSummary {
  description: string
  requesterDepartmentName: string
  createdAt: string
  resolvedAt: string | null
  activities: TicketActivity[]
}

export interface CreateTicketRequest {
  title: string
  description: string
  categoryId: string
  priority: TicketPriority
}

export interface TicketCategory {
  id: string
  code: string
  name: string
  description: string
  defaultPriority: TicketPriority
  targetMinutes: number
}

export interface AssignableUser {
  id: string
  displayName: string
  departmentId: string
  departmentName: string
}

export interface DailyTicketTrend {
  date: string
  created: number
  resolved: number
}

export interface DashboardSummary {
  workspaceMode: 'EMPLOYEE' | 'ENGINEER' | 'LEAD_ENGINEER' | 'APPROVER' | 'ADMIN'
  scopeLabel: string
  openTickets: number
  slaAtRiskTickets: number
  unassignedTickets: number
  assignedToMeTickets: number
  waitingRequesterTickets: number
  resolvedLast7Days: number
  publishedDocuments: number
  agentSuccessRate: number
  dailyTrend: DailyTicketTrend[]
  recentTickets: TicketSummary[]
}

export type DocumentStatus = 'DRAFT' | 'REVIEWING' | 'PUBLISHED' | 'ARCHIVED'

export interface KnowledgeDocument {
  id: string
  title: string
  categoryName: string
  status: DocumentStatus
  activeVersion: number | null
  visibility: 'PUBLIC' | 'DEPARTMENT' | 'PRIVATE'
  ownerName: string
  updatedAt: string
  indexedAt: string | null
  version: number
}

export type DocumentVisibilityInput = 'PRIVATE' | 'DEPARTMENT' | 'ORGANIZATION'

export interface CreateKnowledgeDocumentRequest {
  title: string
  originalFilename: string
  content: string
  visibility: DocumentVisibilityInput
}

export interface PublishKnowledgeDocumentResponse {
  jobId: string
  status: 'PENDING'
}

export interface ConversationSummary {
  id: string
  title: string
  updatedAt: string
  lastRunStatus: AgentRunStatus | null
}

export type ConversationMessageRole = 'USER' | 'ASSISTANT' | 'TOOL'

export interface ConversationMessage {
  id: string
  runId: string | null
  role: ConversationMessageRole
  content: string
  citations: AgentCitation[]
  createdAt: string
}

export type AgentRunStatus =
  | 'QUEUED'
  | 'RUNNING'
  | 'WAITING_CONFIRMATION'
  | 'COMPLETED'
  | 'FAILED'
  | 'CANCELLED'
  | 'TIMED_OUT'

export interface AgentRunCreated {
  runId: string
  conversationId: string
  status: AgentRunStatus
}

export interface AgentCitation {
  documentId: string
  documentTitle: string
  version: number
  location: string
  excerpt: string
}

export interface AgentToolTrace {
  toolCallId: string
  toolName: string
  status: 'RUNNING' | 'COMPLETED' | 'FAILED'
}

export interface CreateTicketProposalPayload {
  title: string
  description: string
  categoryId: string
  priority: TicketPriority
}

export interface SubmitServiceRequestProposalPayload {
  catalogItemId: string
  subject: string
  justification: string
  neededBy: string | null
}

interface ActionProposalBase {
  id: string
  runId: string
  payloadHash: string
  expiresAt: string
  status: 'PENDING' | 'CONFIRMED' | 'REJECTED' | 'EXPIRED' | 'EXECUTED' | 'FAILED'
  executedResourceId?: string | null
}

export interface CreateTicketActionProposal extends ActionProposalBase {
  actionType: 'CREATE_TICKET'
  payload: CreateTicketProposalPayload
}

export interface SubmitServiceRequestActionProposal extends ActionProposalBase {
  actionType: 'SUBMIT_SERVICE_REQUEST'
  payload: SubmitServiceRequestProposalPayload
}

export type ActionProposal = CreateTicketActionProposal | SubmitServiceRequestActionProposal

export type AgentStreamEvent =
  | { type: 'run.started'; runId: string }
  | { type: 'assistant.delta'; delta: string }
  | ({ type: 'tool.started' } & AgentToolTrace)
  | ({ type: 'tool.completed' } & AgentToolTrace)
  | { type: 'citation.added'; citation: AgentCitation }
  | { type: 'proposal.created'; proposal: ActionProposal }
  | { type: 'run.waiting_confirmation'; runId: string }
  | { type: 'run.completed'; runId: string }
  | { type: 'run.failed'; runId: string; errorCode: string; message: string }
  | { type: 'heartbeat'; runId: string }

export interface AuditEvent {
  id: string
  occurredAt: string
  actorName: string
  actorType: 'USER' | 'AGENT' | 'SYSTEM'
  action: string
  resourceType: string
  resourceId: string
  result: 'SUCCESS' | 'DENIED' | 'FAILED'
  traceId: string
  summary: string
}

export type UserStatus = 'ACTIVE' | 'LOCKED' | 'DISABLED'

export interface UserDirectoryItem {
  id: string
  username: string
  displayName: string
  email: string
  departmentId: string
  departmentName: string
  status: UserStatus
  roles: string[]
  permissions: string[]
  lastLoginAt: string | null
  createdAt: string
}

export interface ServiceCatalogItem {
  id: string
  code: string
  name: string
  description: string
  category: string
  approvalRequired: boolean
  ticketCategoryId: string
  targetHours: number
  enabled: boolean
}

export type ServiceRequestStatus =
  | 'PENDING_APPROVAL'
  | 'APPROVED'
  | 'REJECTED'
  | 'FULFILLING'
  | 'COMPLETED'
  | 'CANCELLED'

export interface ServiceRequestSummary {
  id: string
  requestNo: string
  catalogItemCode: string
  catalogItemName: string
  catalogCategory: string
  subject: string
  status: ServiceRequestStatus
  source: 'MANUAL' | 'AGENT_PROPOSAL'
  requesterName: string
  requesterDepartmentName: string
  approverName: string | null
  fulfillmentAssigneeName: string | null
  linkedTicketId: string | null
  linkedTicketNo: string | null
  neededBy: string | null
  targetDueAt: string
  updatedAt: string
  version: number
}

export type ServiceRequestActivityType =
  | 'CREATED'
  | 'APPROVED'
  | 'REJECTED'
  | 'FULFILLMENT_STARTED'
  | 'COMPLETED'
  | 'CANCELLED'

export interface ServiceRequestActivity {
  id: string
  type: ServiceRequestActivityType
  actorName: string
  fromStatus: ServiceRequestStatus | null
  toStatus: ServiceRequestStatus | null
  summary: string
  occurredAt: string
}

export interface ServiceRequestDetail extends ServiceRequestSummary {
  requesterId: string
  requesterDepartmentId: string
  approverId: string | null
  fulfillmentAssigneeId: string | null
  catalogItemId: string
  approvalRequired: boolean
  justification: string
  decisionComment: string | null
  fulfillmentComment: string | null
  decidedAt: string | null
  completedAt: string | null
  cancelledAt: string | null
  createdAt: string
  activities: ServiceRequestActivity[]
}

export interface CreateServiceRequestRequest {
  catalogItemId: string
  subject: string
  justification: string
  neededBy?: string
}

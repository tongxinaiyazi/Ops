<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ArrowLeft, ChatLineRound, Plus, Refresh, User } from '@element-plus/icons-vue'
import { ElMessage, ElMessageBox } from 'element-plus'

import { getErrorMessage } from '@/api/http'
import { ticketApi } from '@/api/tickets'
import type { AssignableUser, TicketDetail, TicketStatus } from '@/api/types'
import { userApi } from '@/api/users'
import PageHeader from '@/components/PageHeader.vue'
import StatusBadge from '@/components/StatusBadge.vue'
import { useSessionStore } from '@/stores/session'
import { formatDateTime, priorityLabel } from '@/utils/format'
import { canCreateTicket, hasPermission } from '@/auth/access-control'

const route = useRoute()
const router = useRouter()
const session = useSessionStore()
const ticket = ref<TicketDetail | null>(null)
const assignees = ref<AssignableUser[]>([])
const loading = ref(true)
const errorMessage = ref('')
const selectedAssigneeId = ref('')
const selectedStatus = ref<TicketStatus | ''>('')
const statusComment = ref('')
const newComment = ref('')
const actionLoading = ref<'assign' | 'status' | 'comment' | null>(null)

const canManage = computed(
  () => hasPermission(session.user, 'TICKET_MANAGE'),
)
const canCreate = computed(() => canCreateTicket(session.user))

const allowedStatusOptions = computed<TicketStatus[]>(() => {
  const status = ticket.value?.status
  if (!status) return []
  const transitions: Record<TicketStatus, TicketStatus[]> = {
    OPEN: ['ASSIGNED', 'IN_PROGRESS', 'CANCELLED'],
    ASSIGNED: ['IN_PROGRESS', 'CANCELLED'],
    IN_PROGRESS: ['WAITING_REQUESTER', 'RESOLVED', 'CANCELLED'],
    WAITING_REQUESTER: ['IN_PROGRESS', 'CANCELLED'],
    RESOLVED: ['IN_PROGRESS', 'CLOSED'],
    CLOSED: [],
    CANCELLED: [],
  }
  if (canManage.value) return transitions[status]
  return status === 'OPEN' ? ['CANCELLED'] : []
})

async function load(): Promise<void> {
  loading.value = true
  errorMessage.value = ''
  try {
    ticket.value = await ticketApi.get(String(route.params.id))
    selectedAssigneeId.value = ''
    selectedStatus.value = ''
    if (canManage.value) {
      assignees.value = await userApi.assignees()
    }
  } catch (error: unknown) {
    errorMessage.value = getErrorMessage(error)
  } finally {
    loading.value = false
  }
}

async function assignTicket(): Promise<void> {
  const current = ticket.value
  if (!current || !selectedAssigneeId.value) return
  actionLoading.value = 'assign'
  try {
    ticket.value = await ticketApi.assign(current.id, selectedAssigneeId.value, current.version)
    selectedAssigneeId.value = ''
    ElMessage.success('工单已指派给服务台工程师')
  } catch (error: unknown) {
    ElMessage.error(getErrorMessage(error))
  } finally {
    actionLoading.value = null
  }
}

async function changeStatus(): Promise<void> {
  const current = ticket.value
  const target = selectedStatus.value
  if (!current || !target) return
  if (target === 'CLOSED' || target === 'CANCELLED') {
    try {
      await ElMessageBox.confirm(
        target === 'CLOSED' ? '关闭后工单将进入终态，确认继续？' : '取消后工单将进入终态，确认继续？',
        '确认状态变更',
        { type: 'warning', confirmButtonText: '确认变更', cancelButtonText: '返回' },
      )
    } catch {
      return
    }
  }
  actionLoading.value = 'status'
  try {
    ticket.value = await ticketApi.changeStatus(
      current.id,
      target,
      current.version,
      statusComment.value.trim() || undefined,
    )
    selectedStatus.value = ''
    statusComment.value = ''
    ElMessage.success('工单状态已更新')
  } catch (error: unknown) {
    ElMessage.error(getErrorMessage(error))
  } finally {
    actionLoading.value = null
  }
}

async function addComment(): Promise<void> {
  const current = ticket.value
  const body = newComment.value.trim()
  if (!current || !body) return
  actionLoading.value = 'comment'
  try {
    await ticketApi.comment(current.id, body)
    newComment.value = ''
    await load()
    ElMessage.success('评论已添加到工单时间线')
  } catch (error: unknown) {
    ElMessage.error(getErrorMessage(error))
  } finally {
    actionLoading.value = null
  }
}

function statusLabel(status: TicketStatus): string {
  const labels: Record<TicketStatus, string> = {
    OPEN: '待处理',
    ASSIGNED: '已分配',
    IN_PROGRESS: '处理中',
    WAITING_REQUESTER: '等待申请人',
    RESOLVED: '已解决',
    CLOSED: '已关闭',
    CANCELLED: '已取消',
  }
  return labels[status]
}

onMounted(load)
watch(() => route.params.id, load)
</script>

<template>
  <div class="page page-stack">
    <PageHeader
      :title="ticket ? ticket.title : '工单详情'"
      :description="ticket ? `${ticket.code} · ${ticket.categoryName}` : '查看工单状态、上下文和处理时间线。'"
    >
      <template #actions>
        <el-button :icon="ArrowLeft" @click="router.push({ name: 'tickets' })">返回列表</el-button>
        <el-button :icon="Refresh" :loading="loading" @click="load">刷新</el-button>
        <el-button v-if="canCreate" type="primary" :icon="Plus" @click="router.push({ name: 'ticket-create' })">新建工单</el-button>
      </template>
    </PageHeader>

    <div v-if="errorMessage" class="error-panel" role="alert">
      <span>{{ errorMessage }}</span>
      <el-button @click="load">重新加载</el-button>
    </div>

    <div v-if="loading" class="surface-card loading-region"><el-skeleton :rows="9" animated /></div>

    <template v-else-if="ticket">
      <section class="ticket-summary surface-card" aria-label="工单摘要">
        <div class="ticket-summary__status">
          <StatusBadge :status="ticket.status" />
          <span class="priority">{{ priorityLabel(ticket.priority) }}优先级</span>
        </div>
        <dl>
          <div><dt>申请人</dt><dd>{{ ticket.requesterName }}</dd></div>
          <div><dt>所属部门</dt><dd>{{ ticket.requesterDepartmentName }}</dd></div>
          <div><dt>当前负责人</dt><dd>{{ ticket.assigneeName ?? '待分配' }}</dd></div>
          <div><dt>SLA 截止</dt><dd class="mono">{{ formatDateTime(ticket.slaDueAt) }}</dd></div>
          <div><dt>创建时间</dt><dd class="mono">{{ formatDateTime(ticket.createdAt) }}</dd></div>
          <div><dt>最近更新</dt><dd class="mono">{{ formatDateTime(ticket.updatedAt) }}</dd></div>
        </dl>
      </section>

      <section v-if="canManage || allowedStatusOptions.length > 0" class="workflow-panel surface-card" aria-label="工单处理操作">
        <div v-if="canManage" class="workflow-block">
          <div class="workflow-heading"><el-icon aria-hidden="true"><User /></el-icon><div><h2>指派工程师</h2><p>仅可选择服务端校验后的活动工程师。</p></div></div>
          <div class="workflow-action">
            <el-select v-model="selectedAssigneeId" filterable placeholder="选择服务台工程师" aria-label="选择服务台工程师">
              <el-option v-for="assignee in assignees" :key="assignee.id" :label="`${assignee.displayName} · ${assignee.departmentName}`" :value="assignee.id" />
            </el-select>
            <el-button type="primary" :loading="actionLoading === 'assign'" :disabled="!selectedAssigneeId" @click="assignTicket">确认指派</el-button>
          </div>
        </div>

        <div class="workflow-block">
          <div class="workflow-heading"><el-icon aria-hidden="true"><Refresh /></el-icon><div><h2>推进状态</h2><p>状态迁移由领域状态机再次校验。</p></div></div>
          <div class="status-workflow">
            <el-select v-model="selectedStatus" placeholder="选择下一状态" aria-label="选择下一工单状态">
              <el-option v-for="status in allowedStatusOptions" :key="status" :label="statusLabel(status)" :value="status" />
            </el-select>
            <el-input v-model="statusComment" maxlength="2000" placeholder="处理说明（可选）" aria-label="状态变更说明" />
            <el-button type="primary" :loading="actionLoading === 'status'" :disabled="!selectedStatus" @click="changeStatus">更新状态</el-button>
          </div>
        </div>
      </section>

      <section class="detail-grid">
        <div class="detail-column">
          <article class="surface-card description-panel">
            <h2>问题描述</h2>
            <p>{{ ticket.description }}</p>
          </article>

          <article class="surface-card comment-panel">
            <div class="workflow-heading"><el-icon aria-hidden="true"><ChatLineRound /></el-icon><div><h2>添加评论</h2><p>评论会进入不可删除的工单活动时间线。</p></div></div>
            <el-input v-model="newComment" type="textarea" :rows="3" maxlength="5000" show-word-limit placeholder="补充排查结果或回复…" aria-label="工单评论" />
            <el-button type="primary" :loading="actionLoading === 'comment'" :disabled="!newComment.trim()" @click="addComment">提交评论</el-button>
          </article>
        </div>

        <article class="surface-card timeline-panel">
          <h2>处理时间线</h2>
          <el-timeline v-if="ticket.activities.length > 0">
            <el-timeline-item
              v-for="activity in ticket.activities"
              :key="activity.id"
              :timestamp="formatDateTime(activity.occurredAt)"
              placement="top"
            >
              <strong>{{ activity.summary }}</strong>
              <p>{{ activity.actorName }}</p>
            </el-timeline-item>
          </el-timeline>
          <p v-else class="muted-text">暂无处理活动。</p>
        </article>
      </section>
    </template>
  </div>
</template>

<style scoped>
.ticket-summary { padding: 20px; }
.ticket-summary__status { display: flex; gap: 10px; align-items: center; padding-bottom: 16px; border-bottom: 1px solid var(--color-border); }
.priority { color: var(--color-text-muted); font-size: 13px; }
dl { display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); margin: 0; gap: 0; }
dl div { padding: 16px 16px 0 0; }
dt { color: var(--color-text-muted); font-size: 12px; }
dd { margin: 4px 0 0; font-weight: 600; }

.workflow-panel { display: grid; grid-template-columns: 1fr 1.35fr; padding: 18px; gap: 20px; }
.workflow-block + .workflow-block { padding-left: 20px; border-left: 1px solid var(--color-border); }
.workflow-heading { display: flex; gap: 10px; align-items: flex-start; }
.workflow-heading > .el-icon { margin-top: 3px; color: var(--color-accent); }
.workflow-heading h2 { margin: 0; font-size: 15px; }
.workflow-heading p { margin: 2px 0 0; color: var(--color-text-muted); font-size: 11px; }
.workflow-action { display: grid; grid-template-columns: minmax(0, 1fr) auto; margin-top: 12px; gap: 8px; }
.status-workflow { display: grid; grid-template-columns: 150px minmax(0, 1fr) auto; margin-top: 12px; gap: 8px; }

.detail-grid { display: grid; grid-template-columns: minmax(0, 1.25fr) minmax(320px, .75fr); gap: 16px; align-items: start; }
.detail-column { display: grid; gap: 16px; }
.description-panel,
.timeline-panel,
.comment-panel { padding: 20px; }
.description-panel h2,
.timeline-panel > h2 { margin: 0 0 16px; font-size: 17px; }
.description-panel > p { max-width: 78ch; margin: 0; line-height: 1.75; white-space: pre-wrap; }
.comment-panel :deep(.el-textarea) { margin: 14px 0 10px; }
.comment-panel > :deep(.el-button) { display: flex; margin-left: auto; }
.timeline-panel :deep(.el-timeline) { padding-left: 6px; }
.timeline-panel :deep(.el-timeline-item__content) p { margin: 4px 0 0; color: var(--color-text-muted); font-size: 12px; }

@media (max-width: 1100px) {
  .workflow-panel { grid-template-columns: 1fr; }
  .workflow-block + .workflow-block { padding-top: 18px; padding-left: 0; border-top: 1px solid var(--color-border); border-left: 0; }
}

@media (max-width: 899px) {
  .detail-grid { grid-template-columns: 1fr; }
}

@media (max-width: 767px) {
  .workflow-action,
  .status-workflow { grid-template-columns: 1fr; }
  .workflow-action :deep(.el-button),
  .status-workflow :deep(.el-button) { width: 100%; }
}

@media (max-width: 599px) {
  dl { grid-template-columns: 1fr 1fr; }
}
</style>

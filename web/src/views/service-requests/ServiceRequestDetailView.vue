<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import {
  ArrowLeft,
  Check,
  CircleCheck,
  Close,
  Link,
  Refresh,
  Service,
} from '@element-plus/icons-vue'
import { ElMessage, ElMessageBox } from 'element-plus'

import { getErrorMessage } from '@/api/http'
import { serviceRequestApi, type ServiceRequestDecision, type ServiceRequestQueue } from '@/api/service-requests'
import type { ServiceRequestDetail, ServiceRequestStatus } from '@/api/types'
import {
  canApproveServiceRequest,
  canFulfillServiceRequest,
  canReadOwnServiceRequests,
  hasPermission,
} from '@/auth/access-control'
import PageHeader from '@/components/PageHeader.vue'
import ServiceRequestStatusBadge from '@/components/ServiceRequestStatusBadge.vue'
import {
  serviceRequestActivityLabel,
  serviceRequestNextStep,
  serviceRequestProgress,
} from '@/features/service-requests/presentation'
import { useSessionStore } from '@/stores/session'
import { formatDateTime } from '@/utils/format'

type DialogAction = 'APPROVE' | 'REJECT' | 'COMPLETE'

const route = useRoute()
const router = useRouter()
const session = useSessionStore()
const requestDetail = ref<ServiceRequestDetail | null>(null)
const loading = ref(true)
const errorMessage = ref('')
const actionLoading = ref<'decision' | 'start' | 'complete' | 'cancel' | null>(null)
const dialogAction = ref<DialogAction | null>(null)
const actionComment = ref('')

const canApprove = computed(() => {
  const current = requestDetail.value
  return current?.status === 'PENDING_APPROVAL'
    && canApproveServiceRequest(session.user)
    && !isRequester.value
})
const canStartFulfillment = computed(() => requestDetail.value?.status === 'APPROVED' && canFulfillServiceRequest(session.user))
const canCompleteFulfillment = computed(() => {
  const current = requestDetail.value
  if (current?.status !== 'FULFILLING' || !canFulfillServiceRequest(session.user)) return false
  return current.fulfillmentAssigneeId === session.user?.id
    || hasPermission(session.user, 'SERVICE_REQUEST_FULFILL_ALL')
})
const isRequester = computed(() => {
  const current = requestDetail.value
  if (!current || !session.user) return false
  if (current.requesterId) return current.requesterId === session.user.id
  return canReadOwnServiceRequests(session.user) && current.requesterName === session.user.displayName
})
const canCancel = computed(() => {
  const status = requestDetail.value?.status
  return isRequester.value && (status === 'PENDING_APPROVAL' || status === 'APPROVED')
})
const nextStep = computed(() => {
  const current = requestDetail.value
  if (!current) return ''
  return serviceRequestNextStep(current.status, current.approverName, current.fulfillmentAssigneeName)
})
const progress = computed(() => requestDetail.value ? serviceRequestProgress(requestDetail.value.status) : 0)
const returnQueue = computed<ServiceRequestQueue>(() => {
  const value = route.query.fromQueue
  return value === 'APPROVAL' || value === 'FULFILLMENT' ? value : 'MY'
})

function statusIsException(status: ServiceRequestStatus): boolean {
  return status === 'REJECTED' || status === 'CANCELLED'
}

async function load(): Promise<void> {
  loading.value = true
  errorMessage.value = ''
  try {
    requestDetail.value = await serviceRequestApi.get(String(route.params.id))
  } catch (error: unknown) {
    errorMessage.value = getErrorMessage(error)
  } finally {
    loading.value = false
  }
}

function openAction(action: DialogAction): void {
  dialogAction.value = action
  actionComment.value = ''
}

function closeAction(): void {
  dialogAction.value = null
  actionComment.value = ''
}

async function submitDialogAction(): Promise<void> {
  const current = requestDetail.value
  const action = dialogAction.value
  if (!current || !action) return
  const comment = actionComment.value.trim()
  if ((action === 'REJECT' || action === 'COMPLETE') && comment.length < 5) {
    ElMessage.warning(action === 'REJECT'
      ? '驳回时请填写至少 5 个字符的原因'
      : '完成时请填写至少 5 个字符的履约说明')
    return
  }

  actionLoading.value = action === 'COMPLETE' ? 'complete' : 'decision'
  try {
    if (action === 'COMPLETE') {
      requestDetail.value = await serviceRequestApi.completeFulfillment(current.id, current.version, comment)
      ElMessage.success('服务交付已完成')
    } else {
      const decision: ServiceRequestDecision = action
      requestDetail.value = await serviceRequestApi.decide(current.id, decision, current.version, comment || undefined)
      ElMessage.success(action === 'APPROVE' ? '申请已审批通过' : '申请已驳回')
    }
    closeAction()
  } catch (error: unknown) {
    ElMessage.error(getErrorMessage(error))
  } finally {
    actionLoading.value = null
  }
}

async function startFulfillment(): Promise<void> {
  const current = requestDetail.value
  if (!current) return
  try {
    await ElMessageBox.confirm(
      '领取后将进入履约阶段，并可能生成关联工单。确认开始吗？',
      '开始服务履约',
      { type: 'warning', confirmButtonText: '确认领取', cancelButtonText: '返回' },
    )
  } catch {
    return
  }

  actionLoading.value = 'start'
  try {
    requestDetail.value = await serviceRequestApi.startFulfillment(current.id, current.version)
    ElMessage.success('已领取服务申请')
  } catch (error: unknown) {
    ElMessage.error(getErrorMessage(error))
  } finally {
    actionLoading.value = null
  }
}

async function cancelRequest(): Promise<void> {
  const current = requestDetail.value
  if (!current) return
  let comment = ''
  try {
    const result = await ElMessageBox.prompt(
      '取消后不会继续审批或履约。请填写取消原因。',
      '取消服务申请',
      {
        type: 'warning',
        confirmButtonText: '确认取消',
        cancelButtonText: '返回',
        inputPlaceholder: '例如：需求已变更',
        inputValidator: (value) => {
          const length = value.trim().length
          return (length >= 5 && length <= 2000) || '请填写 5–2000 个字符的取消原因'
        },
      },
    )
    comment = result.value.trim()
  } catch {
    return
  }

  actionLoading.value = 'cancel'
  try {
    requestDetail.value = await serviceRequestApi.cancel(current.id, current.version, comment)
    ElMessage.success('服务申请已取消')
  } catch (error: unknown) {
    ElMessage.error(getErrorMessage(error))
  } finally {
    actionLoading.value = null
  }
}

async function backToList(): Promise<void> {
  await router.push({ name: 'service-requests', query: { queue: returnQueue.value } })
}

onMounted(load)
watch(() => route.params.id, load)
</script>

<template>
  <div class="page page-stack">
    <PageHeader
      :title="requestDetail ? requestDetail.subject : '服务申请详情'"
      :description="requestDetail ? `${requestDetail.requestNo} · ${requestDetail.catalogItemName}` : '查看审批、履约与审计时间线。'"
    >
      <template #actions>
        <el-button :icon="ArrowLeft" @click="backToList">返回队列</el-button>
        <el-button :icon="Refresh" :loading="loading" @click="load">刷新</el-button>
      </template>
    </PageHeader>

    <div v-if="errorMessage" class="error-panel" role="alert">
      <span>{{ errorMessage }}</span>
      <el-button @click="load">重新加载</el-button>
    </div>

    <div v-if="loading" class="surface-card loading-region"><el-skeleton :rows="10" animated /></div>

    <template v-else-if="requestDetail">
      <section class="status-overview surface-card" aria-label="服务申请当前状态">
        <div class="status-overview__heading">
          <div>
            <ServiceRequestStatusBadge :status="requestDetail.status" />
            <span>最近更新 {{ formatDateTime(requestDetail.updatedAt) }}</span>
          </div>
          <div class="status-overview__actions">
            <el-button v-if="canApprove" type="danger" plain :icon="Close" @click="openAction('REJECT')">驳回</el-button>
            <el-button v-if="canApprove" type="primary" :icon="Check" @click="openAction('APPROVE')">审批通过</el-button>
            <el-button v-if="canStartFulfillment" type="primary" :icon="Service" :loading="actionLoading === 'start'" @click="startFulfillment">领取履约</el-button>
            <el-button v-if="canCompleteFulfillment" type="primary" :icon="CircleCheck" @click="openAction('COMPLETE')">完成交付</el-button>
            <el-button v-if="canCancel" type="danger" plain :loading="actionLoading === 'cancel'" @click="cancelRequest">取消申请</el-button>
          </div>
        </div>

        <div class="next-step" :class="{ 'next-step--exception': statusIsException(requestDetail.status) }">
          <strong>{{ statusIsException(requestDetail.status) ? '处理结果' : '下一步' }}</strong>
          <p>{{ nextStep }}</p>
        </div>

        <el-steps class="workflow-steps" :active="progress" finish-status="success" align-center>
          <el-step title="提交申请" description="冻结申请内容" />
          <el-step title="人工审批" description="校验业务必要性" />
          <el-step title="服务履约" description="工程师交付并留痕" />
        </el-steps>
      </section>

      <section class="request-summary surface-card" aria-label="服务申请摘要">
        <dl>
          <div><dt>申请人</dt><dd>{{ requestDetail.requesterName }}</dd></div>
          <div><dt>所属部门</dt><dd>{{ requestDetail.requesterDepartmentName }}</dd></div>
          <div><dt>审批人</dt><dd>{{ requestDetail.approverName ?? '待分配' }}</dd></div>
          <div><dt>履约负责人</dt><dd>{{ requestDetail.fulfillmentAssigneeName ?? '待领取' }}</dd></div>
          <div><dt>期望交付</dt><dd class="mono">{{ requestDetail.neededBy ?? '未指定' }}</dd></div>
          <div><dt>提交时间</dt><dd class="mono">{{ formatDateTime(requestDetail.createdAt) }}</dd></div>
        </dl>
        <div v-if="requestDetail.linkedTicketId" class="linked-ticket">
          <div><el-icon aria-hidden="true"><Link /></el-icon><span><strong>关联履约工单</strong><small class="mono">{{ requestDetail.linkedTicketNo ?? requestDetail.linkedTicketId }}</small></span></div>
          <el-button type="primary" plain @click="router.push({ name: 'ticket-detail', params: { id: requestDetail.linkedTicketId } })">查看工单</el-button>
        </div>
      </section>

      <section class="detail-grid">
        <div class="detail-column">
          <article class="surface-card content-panel">
            <h2>申请内容</h2>
            <span class="content-label">服务项</span>
            <strong>{{ requestDetail.catalogItemName }} <small class="mono">{{ requestDetail.catalogItemCode }}</small></strong>
            <span class="content-label">业务用途与必要性</span>
            <p>{{ requestDetail.justification }}</p>
          </article>

          <article v-if="requestDetail.decisionComment || requestDetail.fulfillmentComment" class="surface-card decision-panel">
            <h2>处理意见</h2>
            <div v-if="requestDetail.decisionComment"><span>审批意见</span><p>{{ requestDetail.decisionComment }}</p></div>
            <div v-if="requestDetail.fulfillmentComment"><span>履约说明</span><p>{{ requestDetail.fulfillmentComment }}</p></div>
          </article>
        </div>

        <article class="surface-card timeline-panel">
          <h2>流程时间线</h2>
          <el-timeline v-if="requestDetail.activities.length > 0">
            <el-timeline-item
              v-for="activity in requestDetail.activities"
              :key="activity.id"
              :timestamp="formatDateTime(activity.occurredAt)"
              placement="top"
            >
              <strong>{{ serviceRequestActivityLabel(activity.type) }}</strong>
              <p>{{ activity.summary }}</p>
              <small>{{ activity.actorName }}</small>
            </el-timeline-item>
          </el-timeline>
          <p v-else class="muted-text">暂无流程活动。</p>
        </article>
      </section>
    </template>

    <el-dialog
      :model-value="dialogAction !== null"
      :title="dialogAction === 'APPROVE' ? '审批通过' : dialogAction === 'REJECT' ? '驳回申请' : '完成服务交付'"
      width="min(520px, calc(100vw - 32px))"
      :close-on-click-modal="false"
      @close="closeAction"
    >
      <p class="dialog-guidance">
        {{ dialogAction === 'REJECT' ? '请给出可执行的驳回原因，便于申请人调整后重新提交。' : dialogAction === 'COMPLETE' ? '完成后申请进入终态，处理记录会进入审计时间线。' : '确认申请用途与权限范围后通过。' }}
      </p>
      <label class="dialog-label" for="service-request-action-comment">
        {{ dialogAction === 'REJECT' ? '驳回原因（必填）' : dialogAction === 'COMPLETE' ? '履约说明（必填）' : '处理意见（可选）' }}
      </label>
      <el-input
        id="service-request-action-comment"
        v-model="actionComment"
        type="textarea"
        :rows="4"
        maxlength="2000"
        show-word-limit
        :placeholder="dialogAction === 'REJECT' ? '说明不通过原因与调整建议' : '补充审批或交付说明'"
      />
      <template #footer>
        <el-button @click="closeAction">取消</el-button>
        <el-button
          :type="dialogAction === 'REJECT' ? 'danger' : 'primary'"
          :loading="actionLoading === 'decision' || actionLoading === 'complete'"
          @click="submitDialogAction"
        >
          {{ dialogAction === 'APPROVE' ? '确认通过' : dialogAction === 'REJECT' ? '确认驳回' : '确认完成' }}
        </el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.status-overview { padding: 20px; }
.status-overview__heading { display: flex; gap: 16px; align-items: center; justify-content: space-between; }
.status-overview__heading > div:first-child { display: flex; gap: 10px; align-items: center; color: var(--color-text-muted); font-size: 12px; }
.status-overview__actions { display: flex; gap: 8px; flex-wrap: wrap; justify-content: flex-end; }
.status-overview__actions :deep(.el-button) { min-height: 44px; margin-left: 0; }
.next-step { padding: 14px 16px; margin: 18px 0 22px; background: var(--color-info-soft); border: 1px solid color-mix(in srgb, var(--color-accent) 22%, var(--color-border)); border-radius: 8px; }
.next-step--exception { background: var(--color-destructive-soft); border-color: color-mix(in srgb, var(--color-destructive) 25%, var(--color-border)); }
.next-step strong { color: var(--color-accent); font-size: 13px; }
.next-step--exception strong { color: var(--color-destructive); }
.next-step p { margin: 4px 0 0; color: var(--color-secondary); }
.workflow-steps { padding: 0 20px 6px; }
.request-summary { padding: 20px; }
dl { display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); margin: 0; }
dl div { padding: 4px 20px 16px 0; }
dt { color: var(--color-text-muted); font-size: 12px; }
dd { margin: 4px 0 0; font-weight: 600; }
.linked-ticket { display: flex; min-height: 64px; padding: 12px 14px; gap: 16px; align-items: center; justify-content: space-between; background: var(--color-surface-muted); border: 1px solid var(--color-border); border-radius: 8px; }
.linked-ticket > div { display: flex; gap: 10px; align-items: center; }
.linked-ticket .el-icon { color: var(--color-accent); }
.linked-ticket span { display: grid; }
.linked-ticket small { color: var(--color-text-muted); }
.detail-grid { display: grid; grid-template-columns: minmax(0, 1.25fr) minmax(320px, .75fr); gap: 16px; align-items: start; }
.detail-column { display: grid; gap: 16px; }
.content-panel,
.decision-panel,
.timeline-panel { padding: 20px; }
.content-panel h2,
.decision-panel h2,
.timeline-panel h2 { margin: 0 0 16px; font-size: 17px; }
.content-panel { display: grid; }
.content-panel > strong { margin-bottom: 18px; }
.content-panel > strong small { margin-left: 5px; color: var(--color-text-muted); font-weight: 400; }
.content-label,
.decision-panel span { color: var(--color-text-muted); font-size: 12px; font-weight: 600; }
.content-panel p,
.decision-panel p { margin: 5px 0 0; line-height: 1.75; white-space: pre-wrap; }
.decision-panel > div + div { padding-top: 14px; margin-top: 14px; border-top: 1px solid var(--color-border); }
.timeline-panel :deep(.el-timeline) { padding-left: 6px; }
.timeline-panel :deep(.el-timeline-item__content) p { margin: 4px 0; color: var(--color-secondary); }
.timeline-panel :deep(.el-timeline-item__content) small { color: var(--color-text-muted); }
.dialog-guidance { margin: 0 0 16px; color: var(--color-secondary); }
.dialog-label { display: block; margin-bottom: 8px; font-size: 13px; font-weight: 600; }

@media (max-width: 899px) {
  .detail-grid { grid-template-columns: 1fr; }
  .status-overview__heading { align-items: flex-start; flex-direction: column; }
  .status-overview__actions { width: 100%; justify-content: flex-start; }
}

@media (max-width: 699px) {
  dl { grid-template-columns: 1fr 1fr; }
  .workflow-steps { padding-inline: 0; }
  .workflow-steps :deep(.el-step__description) { display: none; }
  .status-overview__heading > div:first-child { align-items: flex-start; flex-direction: column; }
  .status-overview__actions { display: grid; grid-template-columns: 1fr; }
  .status-overview__actions :deep(.el-button) { width: 100%; }
  .linked-ticket { align-items: stretch; flex-direction: column; }
  .linked-ticket :deep(.el-button) { width: 100%; }
}
</style>

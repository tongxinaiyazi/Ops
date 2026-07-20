import type { ServiceRequestActivityType, ServiceRequestStatus } from '@/api/types'

export type ServiceRequestTone = 'danger' | 'info' | 'primary' | 'success' | 'warning'

export interface ServiceRequestStatusMeta {
  label: string
  tone: ServiceRequestTone
}

const statusMetadata: Record<ServiceRequestStatus, ServiceRequestStatusMeta> = {
  PENDING_APPROVAL: { label: '待审批', tone: 'warning' },
  APPROVED: { label: '已通过', tone: 'info' },
  REJECTED: { label: '已驳回', tone: 'danger' },
  FULFILLING: { label: '履约中', tone: 'primary' },
  COMPLETED: { label: '已完成', tone: 'success' },
  CANCELLED: { label: '已取消', tone: 'info' },
}

const activityLabels: Record<ServiceRequestActivityType, string> = {
  CREATED: '申请已提交',
  APPROVED: '审批已通过',
  REJECTED: '审批已驳回',
  FULFILLMENT_STARTED: '开始履约',
  COMPLETED: '履约已完成',
  CANCELLED: '申请已取消',
}

export function serviceRequestStatusMeta(status: ServiceRequestStatus): ServiceRequestStatusMeta {
  return statusMetadata[status]
}

export function serviceRequestActivityLabel(type: ServiceRequestActivityType): string {
  return activityLabels[type]
}

export function serviceRequestNextStep(
  status: ServiceRequestStatus,
  approverName?: string | null,
  fulfillmentAssigneeName?: string | null,
): string {
  const messages: Record<ServiceRequestStatus, string> = {
    PENDING_APPROVAL: `${approverName ?? '指定审批人'}将核对申请理由与业务必要性。`,
    APPROVED: '审批已通过，等待服务台领取并生成履约工单。',
    REJECTED: '申请已终止，请根据审批意见调整后重新提交。',
    FULFILLING: `${fulfillmentAssigneeName ?? '服务台工程师'}正在执行交付，可通过关联工单跟踪技术进度。`,
    COMPLETED: '服务已交付完成，审批与履约记录已留存审计。',
    CANCELLED: '申请已取消，不会继续审批或履约。',
  }
  return messages[status]
}

export function serviceRequestProgress(status: ServiceRequestStatus): number {
  if (status === 'PENDING_APPROVAL') return 1
  if (status === 'APPROVED') return 2
  if (status === 'FULFILLING') return 2
  if (status === 'COMPLETED') return 3
  return 1
}

export function isServiceRequestTerminal(status: ServiceRequestStatus): boolean {
  return status === 'COMPLETED' || status === 'REJECTED' || status === 'CANCELLED'
}

import type { ServiceRequestQueue } from '@/api/service-requests'

export interface ServiceRequestQueueAccess {
  canApprove: boolean
  canFulfill: boolean
}

export function defaultServiceRequestQueue(access: ServiceRequestQueueAccess): ServiceRequestQueue {
  if (access.canApprove) return 'APPROVAL'
  if (access.canFulfill) return 'FULFILLMENT'
  return 'MY'
}

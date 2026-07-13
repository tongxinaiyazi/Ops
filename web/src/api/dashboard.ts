import { request } from './http'
import type { DashboardSummary } from './types'

export const dashboardApi = {
  summary(): Promise<DashboardSummary> {
    return request<DashboardSummary>('/dashboard/summary')
  },
}

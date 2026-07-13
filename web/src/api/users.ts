import { request } from './http'
import type { AssignableUser, PageResponse, UserDirectoryItem, UserStatus } from './types'

export interface UserDirectoryQuery {
  page: number
  size: number
  keyword?: string
  status?: UserStatus
  role?: string
}

function directoryQueryString(query: UserDirectoryQuery): string {
  const search = new URLSearchParams({ page: String(query.page), size: String(query.size) })
  if (query.keyword) search.set('keyword', query.keyword)
  if (query.status) search.set('status', query.status)
  if (query.role) search.set('role', query.role)
  return search.toString()
}

export const userApi = {
  assignees(): Promise<AssignableUser[]> {
    return request<AssignableUser[]>('/users/assignees')
  },

  directory(query: UserDirectoryQuery): Promise<PageResponse<UserDirectoryItem>> {
    return request<PageResponse<UserDirectoryItem>>(`/users/directory?${directoryQueryString(query)}`)
  },
}

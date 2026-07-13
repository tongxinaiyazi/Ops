import { request } from './http'
import type { SessionResponse } from './types'

export interface LoginRequest {
  username: string
  password: string
}

export const authApi = {
  login(payload: LoginRequest): Promise<SessionResponse> {
    return request<SessionResponse>('/auth/login', {
      method: 'POST',
      body: payload,
      skipAuth: true,
      skipRefresh: true,
    })
  },

  refresh(): Promise<SessionResponse> {
    return request<SessionResponse>('/auth/refresh', {
      method: 'POST',
      skipAuth: true,
      skipRefresh: true,
    })
  },

  logout(): Promise<undefined> {
    return request<undefined>('/auth/logout', { method: 'POST', skipRefresh: true })
  },
}

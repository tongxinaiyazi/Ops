import { computed, ref } from 'vue'
import { defineStore } from 'pinia'

import { authApi, type LoginRequest } from '@/api/auth'
import { setRefreshHandler } from '@/api/http'
import { clearAccessToken, setAccessToken } from '@/api/token-vault'
import type { SessionResponse, UserProfile } from '@/api/types'

export const useSessionStore = defineStore('session', () => {
  const user = ref<UserProfile | null>(null)
  const expiresAt = ref<string | null>(null)
  const initialized = ref(false)
  const authenticating = ref(false)

  const isAuthenticated = computed(() => user.value !== null)

  function applySession(session: SessionResponse): void {
    setAccessToken(session.accessToken)
    user.value = session.user
    expiresAt.value = session.expiresAt
  }

  function clearSession(): void {
    clearAccessToken()
    user.value = null
    expiresAt.value = null
  }

  async function refresh(): Promise<boolean> {
    try {
      applySession(await authApi.refresh())
      return true
    } catch {
      clearSession()
      return false
    }
  }

  async function bootstrap(): Promise<void> {
    if (initialized.value) return
    await refresh()
    initialized.value = true
  }

  async function login(payload: LoginRequest): Promise<void> {
    authenticating.value = true
    try {
      applySession(await authApi.login(payload))
      initialized.value = true
    } finally {
      authenticating.value = false
    }
  }

  async function logout(): Promise<void> {
    try {
      await authApi.logout()
    } finally {
      clearSession()
      initialized.value = true
    }
  }

  setRefreshHandler(refresh)

  return {
    user,
    expiresAt,
    initialized,
    authenticating,
    isAuthenticated,
    bootstrap,
    login,
    logout,
  }
})

import { describe, expect, it } from 'vitest'

import type { UserProfile } from '@/api/types'
import {
  canAccess,
  canCreateTicket,
  hasPermission,
  workspaceModeFor,
  workspaceScopeLabel,
} from './access-control'

function user(overrides: Partial<UserProfile> = {}): UserProfile {
  return {
    id: 'user-1',
    username: 'employee',
    displayName: '演示员工',
    departmentId: 'department-1',
    departmentName: '总部信息技术部',
    roles: ['EMPLOYEE'],
    permissions: ['TICKET_READ_OWN', 'TICKET_CREATE', 'KNOWLEDGE_READ', 'AGENT_USE'],
    ...overrides,
  }
}

describe('access control', () => {
  it('maps built-in identities to their safest workspace scope', () => {
    expect(workspaceModeFor(user())).toBe('EMPLOYEE')
    expect(workspaceModeFor(user({ roles: ['ENGINEER'] }))).toBe('ENGINEER')
    expect(workspaceModeFor(user({ roles: ['ADMIN'] }))).toBe('ADMIN')
    expect(workspaceScopeLabel(user({ roles: ['ENGINEER'] }))).toBe('总部信息技术部范围')
  })

  it('matches any declared role or permission and denies missing sessions', () => {
    expect(canAccess(user(), { anyPermissions: ['AGENT_USE', 'AUDIT_READ'] })).toBe(true)
    expect(canAccess(user(), { anyRoles: ['ADMIN'] })).toBe(false)
    expect(canAccess(null, { anyPermissions: ['AGENT_USE'] })).toBe(false)
  })

  it('keeps the administrator override aligned with backend authorization', () => {
    const administrator = user({ roles: ['ADMIN'], permissions: [] })

    expect(hasPermission(administrator, 'AUDIT_READ')).toBe(true)
    expect(canCreateTicket(administrator)).toBe(true)
  })

  it('requires ticket creation permission while keeping the engineer focused on the service queue', () => {
    expect(canCreateTicket(user())).toBe(true)
    expect(canCreateTicket(user({ permissions: ['TICKET_READ_OWN'] }))).toBe(false)
    expect(canCreateTicket(user({ roles: ['ENGINEER'], permissions: ['TICKET_MANAGE'] }))).toBe(false)
  })
})

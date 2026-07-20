import { describe, expect, it } from 'vitest'

import type { UserProfile } from '@/api/types'
import {
  canAccess,
  canApproveServiceRequest,
  canBrowseServiceCatalog,
  canCreateTicket,
  canCreateServiceRequest,
  canFulfillServiceRequest,
  canReadOwnServiceRequests,
  canManageTicket,
  hasPermission,
  workspaceModeFor,
  workspaceRoleLabel,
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
    expect(workspaceModeFor(user({ roles: ['LEAD_ENGINEER'] }))).toBe('LEAD_ENGINEER')
    expect(workspaceModeFor(user({ roles: ['APPROVER'] }))).toBe('APPROVER')
    expect(workspaceModeFor(user({ roles: ['CUSTOM_SUPPORT'], permissions: ['TICKET_MANAGE_ALL'] }))).toBe('LEAD_ENGINEER')
    expect(workspaceModeFor(user({ roles: ['ADMIN'] }))).toBe('ADMIN')
    expect(workspaceScopeLabel(user({ roles: ['ENGINEER'] }))).toBe('总部信息技术部范围')
    expect(workspaceScopeLabel(user({ roles: ['LEAD_ENGINEER'] }))).toBe('全组织工单')
    expect(workspaceRoleLabel('LEAD_ENGINEER')).toBe('首席服务台工程师')
    expect(workspaceRoleLabel('APPROVER')).toBe('部门审批人')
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

  it('grants the lead engineer only explicitly assigned organization-wide ticket access', () => {
    const leadEngineer = user({ roles: ['LEAD_ENGINEER'], permissions: ['TICKET_MANAGE_ALL'] })

    expect(hasPermission(leadEngineer, 'TICKET_MANAGE_ALL')).toBe(true)
    expect(canManageTicket(leadEngineer)).toBe(true)
    expect(hasPermission(leadEngineer, 'SYSTEM_ADMIN')).toBe(false)
    expect(hasPermission(leadEngineer, 'AUDIT_READ')).toBe(false)
    expect(canAccess(leadEngineer, { anyRoles: ['ADMIN'] })).toBe(false)
  })

  it('keeps service request creation, approval, and fulfillment duties separated', () => {
    const employee = user({
      permissions: ['SERVICE_REQUEST_CREATE', 'SERVICE_REQUEST_READ_OWN'],
    })
    const approver = user({ roles: ['APPROVER'], permissions: ['SERVICE_REQUEST_APPROVE'] })
    const engineer = user({ roles: ['ENGINEER'], permissions: ['SERVICE_REQUEST_FULFILL'] })

    expect(canBrowseServiceCatalog(employee)).toBe(true)
    expect(canCreateServiceRequest(employee)).toBe(true)
    expect(canReadOwnServiceRequests(employee)).toBe(true)
    expect(canApproveServiceRequest(employee)).toBe(false)
    expect(canApproveServiceRequest(approver)).toBe(true)
    expect(canFulfillServiceRequest(approver)).toBe(false)
    expect(canFulfillServiceRequest(engineer)).toBe(true)
    expect(canCreateServiceRequest(engineer)).toBe(false)
    expect(canFulfillServiceRequest(user({ roles: ['LEAD_ENGINEER'], permissions: ['SERVICE_REQUEST_FULFILL_ALL'] }))).toBe(true)
  })
})

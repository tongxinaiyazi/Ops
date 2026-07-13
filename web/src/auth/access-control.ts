import type { UserProfile } from '@/api/types'

export const builtInRoles = ['ADMIN', 'ENGINEER', 'EMPLOYEE'] as const
export type BuiltInRole = (typeof builtInRoles)[number]

export const permissionCodes = [
  'TICKET_READ_OWN',
  'TICKET_READ_DEPARTMENT',
  'TICKET_MANAGE',
  'TICKET_CREATE',
  'KNOWLEDGE_READ',
  'KNOWLEDGE_MANAGE',
  'AGENT_USE',
  'AUDIT_READ',
  'SYSTEM_ADMIN',
] as const
export type PermissionCode = (typeof permissionCodes)[number]
export type WorkspaceMode = 'EMPLOYEE' | 'ENGINEER' | 'ADMIN'

export interface AccessRequirement {
  anyPermissions?: readonly PermissionCode[]
  anyRoles?: readonly BuiltInRole[]
}

export function hasRole(user: UserProfile | null, role: BuiltInRole): boolean {
  return user?.roles.includes(role) === true
}

export function hasPermission(user: UserProfile | null, permission: PermissionCode): boolean {
  return hasRole(user, 'ADMIN') || user?.permissions.includes(permission) === true
}

export function canAccess(user: UserProfile | null, requirement?: AccessRequirement): boolean {
  if (!user) return false
  if (!requirement) return true

  const roleMatch = requirement.anyRoles?.some((role) => hasRole(user, role)) === true
  const permissionMatch = requirement.anyPermissions?.some((permission) => hasPermission(user, permission)) === true
  return roleMatch || permissionMatch
}

export function workspaceModeFor(user: UserProfile | null): WorkspaceMode {
  if (hasRole(user, 'ADMIN')) return 'ADMIN'
  if (hasRole(user, 'ENGINEER')) return 'ENGINEER'
  return 'EMPLOYEE'
}

export function workspaceRoleLabel(mode: WorkspaceMode): string {
  const labels: Record<WorkspaceMode, string> = {
    ADMIN: '系统管理员',
    ENGINEER: '服务台工程师',
    EMPLOYEE: '企业员工',
  }
  return labels[mode]
}

export function workspaceScopeLabel(user: UserProfile | null): string {
  const mode = workspaceModeFor(user)
  if (mode === 'ADMIN') return '全组织范围'
  if (mode === 'ENGINEER') return `${user?.departmentName ?? '当前部门'}范围`
  return '仅本人数据'
}

export function canCreateTicket(user: UserProfile | null): boolean {
  return hasPermission(user, 'TICKET_CREATE')
}

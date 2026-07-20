import { nextTick } from 'vue'
import { createRouter, createWebHistory, type Router } from 'vue-router'
import type { Pinia } from 'pinia'

import { canAccess, type AccessRequirement } from '@/auth/access-control'
import { useSessionStore } from '@/stores/session'

declare module 'vue-router' {
  interface RouteMeta {
    title: string
    requiresAuth?: boolean
    access?: AccessRequirement
  }
}

export const router = createRouter({
  history: createWebHistory(import.meta.env.BASE_URL),
  scrollBehavior: () => ({ top: 0 }),
  routes: [
    {
      path: '/login',
      name: 'login',
      component: () => import('@/views/LoginView.vue'),
      meta: { title: '登录' },
    },
    {
      path: '/',
      component: () => import('@/layouts/AppShell.vue'),
      meta: { title: '控制台', requiresAuth: true },
      children: [
        {
          path: '',
          redirect: { name: 'dashboard' },
        },
        {
          path: 'dashboard',
          name: 'dashboard',
          component: () => import('@/views/DashboardView.vue'),
          meta: { title: '工作台', requiresAuth: true },
        },
        {
          path: 'tickets',
          name: 'tickets',
          component: () => import('@/views/tickets/TicketListView.vue'),
          meta: {
            title: '工单',
            requiresAuth: true,
            access: {
              anyPermissions: ['TICKET_READ_OWN', 'TICKET_READ_DEPARTMENT', 'TICKET_MANAGE', 'TICKET_MANAGE_ALL'],
            },
          },
        },
        {
          path: 'tickets/new',
          name: 'ticket-create',
          component: () => import('@/views/tickets/TicketCreateView.vue'),
          meta: {
            title: '新建工单',
            requiresAuth: true,
            access: { anyPermissions: ['TICKET_CREATE'] },
          },
        },
        {
          path: 'tickets/:id',
          name: 'ticket-detail',
          component: () => import('@/views/tickets/TicketDetailView.vue'),
          meta: {
            title: '工单详情',
            requiresAuth: true,
            access: {
              anyPermissions: ['TICKET_READ_OWN', 'TICKET_READ_DEPARTMENT', 'TICKET_MANAGE', 'TICKET_MANAGE_ALL'],
            },
          },
        },
        {
          path: 'services',
          name: 'service-catalog',
          component: () => import('@/views/ServiceCatalogView.vue'),
          meta: {
            title: '服务目录',
            requiresAuth: true,
            access: {
              anyPermissions: [
                'SERVICE_REQUEST_CREATE',
                'SERVICE_REQUEST_READ_OWN',
                'SERVICE_REQUEST_APPROVE',
                'SERVICE_REQUEST_FULFILL',
                'SERVICE_REQUEST_FULFILL_ALL',
              ],
            },
          },
        },
        {
          path: 'requests',
          name: 'service-requests',
          component: () => import('@/views/service-requests/ServiceRequestListView.vue'),
          meta: {
            title: '服务申请中心',
            requiresAuth: true,
            access: {
              anyPermissions: [
                'SERVICE_REQUEST_CREATE',
                'SERVICE_REQUEST_READ_OWN',
                'SERVICE_REQUEST_APPROVE',
                'SERVICE_REQUEST_FULFILL',
                'SERVICE_REQUEST_FULFILL_ALL',
              ],
            },
          },
        },
        {
          path: 'requests/new/:catalogItemId',
          name: 'service-request-create',
          component: () => import('@/views/service-requests/ServiceRequestCreateView.vue'),
          meta: {
            title: '发起服务申请',
            requiresAuth: true,
            access: { anyPermissions: ['SERVICE_REQUEST_CREATE'] },
          },
        },
        {
          path: 'requests/:id',
          name: 'service-request-detail',
          component: () => import('@/views/service-requests/ServiceRequestDetailView.vue'),
          meta: {
            title: '服务申请详情',
            requiresAuth: true,
            access: {
              anyPermissions: [
                'SERVICE_REQUEST_READ_OWN',
                'SERVICE_REQUEST_APPROVE',
                'SERVICE_REQUEST_FULFILL',
                'SERVICE_REQUEST_FULFILL_ALL',
              ],
            },
          },
        },
        {
          path: 'knowledge',
          name: 'knowledge',
          component: () => import('@/views/KnowledgeView.vue'),
          meta: {
            title: '知识库',
            requiresAuth: true,
            access: { anyPermissions: ['KNOWLEDGE_READ', 'KNOWLEDGE_MANAGE'] },
          },
        },
        {
          path: 'agent',
          name: 'agent',
          component: () => import('@/views/AgentView.vue'),
          meta: {
            title: 'Agent 助手',
            requiresAuth: true,
            access: { anyPermissions: ['AGENT_USE'] },
          },
        },
        {
          path: 'audit',
          name: 'audit',
          component: () => import('@/views/AuditView.vue'),
          meta: {
            title: '审计日志',
            requiresAuth: true,
            access: { anyPermissions: ['AUDIT_READ'] },
          },
        },
        {
          path: 'admin/users',
          name: 'admin-users',
          component: () => import('@/views/admin/UserDirectoryView.vue'),
          meta: {
            title: '用户与权限',
            requiresAuth: true,
            access: { anyRoles: ['ADMIN'], anyPermissions: ['SYSTEM_ADMIN'] },
          },
        },
        {
          path: 'forbidden',
          name: 'forbidden',
          component: () => import('@/views/ForbiddenView.vue'),
          meta: { title: '无权访问', requiresAuth: true },
        },
      ],
    },
    {
      path: '/:pathMatch(.*)*',
      name: 'not-found',
      component: () => import('@/views/NotFoundView.vue'),
      meta: { title: '页面不存在' },
    },
  ],
})

export function installRouterGuards(appRouter: Router, pinia: Pinia): void {
  appRouter.beforeEach(async (to) => {
    const session = useSessionStore(pinia)
    await session.bootstrap()

    if (to.meta.requiresAuth && !session.isAuthenticated) {
      return { name: 'login', query: { redirect: to.fullPath } }
    }
    if (to.name === 'login' && session.isAuthenticated) {
      return { name: 'dashboard' }
    }
    if (to.meta.access && !canAccess(session.user, to.meta.access)) {
      return { name: 'forbidden', query: { from: to.fullPath } }
    }
    return true
  })

  appRouter.afterEach((to) => {
    document.title = `${to.meta.title} · 智维云 AgentOps`
    void nextTick(() => {
      document.querySelector<HTMLElement>('#main-content')?.focus()
    })
  })
}

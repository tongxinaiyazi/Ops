import { expect, test, type Page } from '@playwright/test'

import type { ServiceRequestDetail } from '../src/api/types'

const employee = {
  id: 'user-1',
  username: 'employee',
  displayName: '演示员工',
  departmentId: 'department-1',
  departmentName: '总部信息技术部',
  roles: ['EMPLOYEE'],
  permissions: [
    'TICKET_READ_OWN',
    'TICKET_CREATE',
    'AGENT_USE',
    'KNOWLEDGE_READ',
    'SERVICE_REQUEST_CREATE',
    'SERVICE_REQUEST_READ_OWN',
  ],
}

const approver = {
  ...employee,
  id: 'approver-1',
  username: 'approver',
  displayName: '部门审批人',
  roles: ['APPROVER'],
  permissions: ['SERVICE_REQUEST_APPROVE', 'KNOWLEDGE_READ', 'AGENT_USE'],
}

const engineer = {
  ...employee,
  id: 'engineer-1',
  username: 'engineer',
  displayName: '服务台工程师',
  roles: ['ENGINEER'],
  permissions: [
    'TICKET_MANAGE',
    'TICKET_READ_DEPARTMENT',
    'KNOWLEDGE_READ',
    'KNOWLEDGE_MANAGE',
    'AGENT_USE',
    'SERVICE_REQUEST_FULFILL',
  ],
}

const leadEngineer = {
  ...engineer,
  id: 'lead-engineer-1',
  username: 'lead_engineer',
  displayName: '首席服务台工程师',
  roles: ['LEAD_ENGINEER'],
  permissions: [...engineer.permissions, 'TICKET_MANAGE_ALL', 'SERVICE_REQUEST_FULFILL_ALL'],
}

const admin = {
  ...employee,
  id: 'admin-1',
  username: 'admin',
  displayName: '平台管理员',
  roles: ['ADMIN'],
  permissions: [
    'TICKET_READ_OWN',
    'TICKET_READ_DEPARTMENT',
    'TICKET_MANAGE',
    'KNOWLEDGE_READ',
    'KNOWLEDGE_MANAGE',
    'AGENT_USE',
    'AUDIT_READ',
    'SYSTEM_ADMIN',
  ],
}

async function mockSession(page: Page, user = employee): Promise<void> {
  await page.route('**/api/v1/auth/refresh', async (route) => {
    await route.fulfill({
      status: 200,
      contentType: 'application/json',
      body: JSON.stringify({
        accessToken: 'access-token',
        expiresAt: '2026-07-12T01:00:00Z',
        user,
      }),
    })
  })
  await page.route('**/api/v1/service-catalog/items', async (route) => {
    await route.fulfill({ contentType: 'application/json', body: '[]' })
  })
}

async function mockDashboard(
  page: Page,
  workspaceMode: 'EMPLOYEE' | 'ENGINEER' | 'LEAD_ENGINEER' | 'ADMIN',
): Promise<void> {
  const scopeLabel = workspaceMode === 'ADMIN'
    ? '全组织范围'
    : workspaceMode === 'LEAD_ENGINEER'
      ? '全组织工单'
      : workspaceMode === 'ENGINEER'
        ? '总部信息技术部范围'
        : '仅本人数据'
  await page.route('**/api/v1/dashboard/summary', async (route) => {
    await route.fulfill({
      contentType: 'application/json',
      body: JSON.stringify({
        workspaceMode,
        scopeLabel,
        openTickets: 4,
        slaAtRiskTickets: 1,
        unassignedTickets: 2,
        assignedToMeTickets: 3,
        waitingRequesterTickets: 1,
        resolvedLast7Days: 8,
        publishedDocuments: 12,
        agentSuccessRate: 0.94,
        dailyTrend: [],
        recentTickets: [],
      }),
    })
  })
}

async function mockConversationMessages(
  page: Page,
  conversationId: string,
  messages: ReadonlyArray<Record<string, unknown>>,
): Promise<void> {
  await page.route(`**/api/v1/agent/conversations/${conversationId}/messages?*`, async (route) => {
    await route.fulfill({
      contentType: 'application/json',
      body: JSON.stringify({
        items: messages,
        page: 0,
        size: 100,
        total: messages.length,
        totalPages: messages.length > 0 ? 1 : 0,
      }),
    })
  })
}

async function openNavigationOnMobile(page: Page): Promise<void> {
  if ((page.viewportSize()?.width ?? 1280) >= 1024) return
  const menuButton = page.getByRole('button', { name: '打开主导航' })
  await expect(menuButton).toBeVisible()
  await menuButton.click()
  await expect(page.getByRole('navigation', { name: '移动端主导航' })).toBeVisible()
}

test('未登录用户会进入登录页', async ({ page }) => {
  await page.route('**/api/v1/auth/refresh', async (route) => {
    await route.fulfill({ status: 401, contentType: 'application/problem+json', body: '{}' })
  })

  await page.goto('/')

  await expect(page.getByRole('heading', { name: '欢迎回到智维云' })).toBeVisible()
  await expect(page.getByLabel('用户名')).toBeVisible()
  await expect(page.getByText('访问令牌仅保存在当前页面内存中')).toBeVisible()
})

test('员工看到自助服务入口且不能进入审计页面', async ({ page }) => {
  await mockSession(page, employee)
  await mockDashboard(page, 'EMPLOYEE')

  await page.goto('/dashboard')
  await openNavigationOnMobile(page)

  await expect(page.getByRole('button', { name: '我的服务', exact: true })).toBeVisible()
  await expect(page.getByRole('button', { name: '服务目录', exact: true })).toBeVisible()
  await expect(page.getByRole('button', { name: 'Agent 自助助手', exact: true })).toBeVisible()
  await expect(page.getByRole('button', { name: '审计日志', exact: true })).toHaveCount(0)

  await page.goto('/audit')
  await expect(page.getByRole('heading', { name: '无权访问此页面' })).toBeVisible()
})

test('工程师看到部门队列和知识运营但没有员工提单与治理入口', async ({ page }) => {
  await mockSession(page, engineer)
  await mockDashboard(page, 'ENGINEER')

  await page.goto('/dashboard')
  await openNavigationOnMobile(page)

  await expect(page.getByRole('button', { name: '工程师工作台', exact: true })).toBeVisible()
  await expect(page.getByRole('button', { name: '部门工单队列', exact: true })).toBeVisible()
  await expect(page.getByRole('button', { name: '知识运营', exact: true })).toBeVisible()
  await expect(page.getByRole('button', { name: '工程师 Copilot', exact: true })).toBeVisible()
  await expect(page.getByRole('button', { name: '新建工单', exact: true })).toHaveCount(0)
  await expect(page.getByRole('button', { name: '用户与权限', exact: true })).toHaveCount(0)
})

test('首席工程师可处理全组织工单但没有管理员治理入口', async ({ page }) => {
  await mockSession(page, leadEngineer)
  await mockDashboard(page, 'LEAD_ENGINEER')

  let crossDepartmentTicket = {
    id: 'finance-ticket-1',
    code: 'IT-DEMO-FIN-0001',
    title: '月末费控系统无法提交',
    description: '财务月末关账期间无法提交报销单。',
    status: 'ASSIGNED',
    priority: 'URGENT',
    categoryName: '业务系统',
    requesterName: '财务员工',
    requesterDepartmentName: '财务部',
    assigneeName: '财务 IT 工程师',
    slaDueAt: '2026-07-12T02:00:00Z',
    createdAt: '2026-07-12T00:00:00Z',
    updatedAt: '2026-07-12T00:15:00Z',
    resolvedAt: null,
    version: 3,
    activities: [
      { id: 'activity-fin-1', type: 'CREATED', actorName: '财务员工', summary: '工单已创建', occurredAt: '2026-07-12T00:00:00Z' },
    ],
  }
  await page.route('**/api/v1/tickets/finance-ticket-1', async (route) => {
    await route.fulfill({ contentType: 'application/json', body: JSON.stringify(crossDepartmentTicket) })
  })
  await page.route('**/api/v1/users/assignees', async (route) => {
    await route.fulfill({
      contentType: 'application/json',
      body: JSON.stringify([
        { id: 'finance-engineer-1', displayName: '财务 IT 工程师', departmentId: 'department-fin', departmentName: '财务部' },
        { id: 'rnd-engineer-1', displayName: '研发 IT 工程师', departmentId: 'department-rnd', departmentName: '研发中心' },
      ]),
    })
  })
  await page.route('**/api/v1/tickets/finance-ticket-1/status', async (route) => {
    expect(await route.request().postDataJSON()).toEqual({
      status: 'IN_PROGRESS',
      version: 3,
      comment: '首席工程师跨部门接管处理',
    })
    crossDepartmentTicket = { ...crossDepartmentTicket, status: 'IN_PROGRESS', version: 4 }
    await route.fulfill({ contentType: 'application/json', body: JSON.stringify(crossDepartmentTicket) })
  })

  await page.goto('/dashboard')
  await openNavigationOnMobile(page)

  await expect(page.getByRole('button', { name: '首席工程师工作台', exact: true })).toBeVisible()
  await expect(page.getByRole('button', { name: '全组织工单队列', exact: true })).toBeVisible()
  await expect(page.getByRole('button', { name: '知识运营', exact: true })).toBeVisible()
  await expect(page.getByRole('button', { name: '首席工程师 Copilot', exact: true })).toBeVisible()
  await expect(page.getByRole('button', { name: '用户与权限', exact: true })).toHaveCount(0)
  await expect(page.getByRole('button', { name: '审计日志', exact: true })).toHaveCount(0)

  await page.goto('/tickets/finance-ticket-1')
  await expect(page.getByRole('heading', { name: '月末费控系统无法提交' })).toBeVisible()
  await expect(page.getByText('财务部', { exact: true })).toBeVisible()
  await expect(page.getByRole('region', { name: '工单处理操作' })).toBeVisible()
  await expect(page.getByRole('combobox', { name: '选择服务台工程师' })).toBeVisible()

  const statusSelect = page.locator('.status-workflow .el-select')
  await statusSelect.scrollIntoViewIfNeeded()
  await statusSelect.click()
  await page.getByText('处理中', { exact: true }).click()
  await page.getByLabel('状态变更说明').fill('首席工程师跨部门接管处理')
  await page.getByRole('button', { name: '更新状态' }).click()
  await expect(page.getByText('工单状态已更新')).toBeVisible()

  await page.goto('/admin/users')
  await expect(page.getByRole('heading', { name: '无权访问此页面' })).toBeVisible()
  await page.goto('/audit')
  await expect(page.getByRole('heading', { name: '无权访问此页面' })).toBeVisible()
})

test('管理员看到全局运营、身份治理与审计入口', async ({ page }) => {
  await mockSession(page, admin)
  await mockDashboard(page, 'ADMIN')

  await page.goto('/dashboard')
  await openNavigationOnMobile(page)

  await expect(page.getByRole('button', { name: '运营总览', exact: true })).toBeVisible()
  await expect(page.getByRole('button', { name: '全局工单', exact: true })).toBeVisible()
  await expect(page.getByRole('button', { name: '知识治理', exact: true })).toBeVisible()
  await expect(page.getByRole('button', { name: '用户与权限', exact: true })).toBeVisible()
  await expect(page.getByRole('button', { name: '审计日志', exact: true })).toBeVisible()
})

test('服务申请从员工提交经人工审批后由工程师履约', async ({ page }) => {
  let currentUser = employee
  const catalogItem = {
    id: 'catalog-license',
    code: 'SOFTWARE_LICENSE',
    name: '软件与许可证申请',
    description: '申请企业软件许可与帐号开通。',
    category: '软件服务',
    approvalRequired: true,
    ticketCategoryId: 'ticket-category-software',
    targetHours: 24,
    enabled: true,
  }
  let serviceRequest: ServiceRequestDetail = {
    id: 'service-request-1',
    requestNo: 'SR-20260714-0001',
    requesterId: employee.id,
    requesterDepartmentId: employee.departmentId,
    approverId: approver.id,
    fulfillmentAssigneeId: null,
    catalogItemId: catalogItem.id,
    catalogItemCode: catalogItem.code,
    catalogItemName: catalogItem.name,
    catalogCategory: catalogItem.category,
    approvalRequired: true,
    subject: '申请软件与许可证申请',
    justification: '新项目需要使用企业版 IDE 完成 Java 开发与调试。',
    status: 'PENDING_APPROVAL',
    source: 'MANUAL',
    requesterName: employee.displayName,
    requesterDepartmentName: employee.departmentName,
    approverName: approver.displayName,
    fulfillmentAssigneeName: null,
    linkedTicketId: null,
    linkedTicketNo: null,
    neededBy: null,
    targetDueAt: '2026-07-15T02:00:00Z',
    createdAt: '2026-07-14T02:00:00Z',
    updatedAt: '2026-07-14T02:00:00Z',
    version: 0,
    decisionComment: null,
    fulfillmentComment: null,
    decidedAt: null,
    completedAt: null,
    cancelledAt: null,
    activities: [{
      id: 'service-activity-1',
      type: 'CREATED',
      actorName: employee.displayName,
      fromStatus: null,
      toStatus: 'PENDING_APPROVAL',
      summary: '服务申请已提交',
      occurredAt: '2026-07-14T02:00:00Z',
    }],
  }

  await page.route('**/api/v1/auth/refresh', async (route) => {
    await route.fulfill({
      status: 200,
      contentType: 'application/json',
      body: JSON.stringify({ accessToken: 'access-token', expiresAt: '2026-07-14T12:00:00Z', user: currentUser }),
    })
  })
  await page.route('**/api/v1/service-catalog/items', async (route) => {
    await route.fulfill({ contentType: 'application/json', body: JSON.stringify([catalogItem]) })
  })
  await page.route('**/api/v1/service-requests', async (route) => {
    expect(route.request().method()).toBe('POST')
    expect(route.request().headers()['idempotency-key']).toBeTruthy()
    expect(await route.request().postDataJSON()).toEqual({
      catalogItemId: catalogItem.id,
      subject: '申请软件与许可证申请',
      justification: '新项目需要使用企业版 IDE 完成 Java 开发与调试。',
    })
    await route.fulfill({ contentType: 'application/json', body: JSON.stringify(serviceRequest) })
  })
  await page.route('**/api/v1/service-requests/service-request-1', async (route) => {
    await route.fulfill({ contentType: 'application/json', body: JSON.stringify(serviceRequest) })
  })
  await page.route('**/api/v1/service-requests/service-request-1/approval', async (route) => {
    expect(await route.request().postDataJSON()).toEqual({
      decision: 'APPROVE',
      version: 0,
      comment: '项目用途与许可范围已核对',
    })
    serviceRequest = {
      ...serviceRequest,
      status: 'APPROVED',
      version: 1,
      decisionComment: '项目用途与许可范围已核对',
      decidedAt: '2026-07-14T02:10:00Z',
      updatedAt: '2026-07-14T02:10:00Z',
      activities: [...serviceRequest.activities, {
        id: 'service-activity-2',
        type: 'APPROVED',
        actorName: approver.displayName,
        fromStatus: 'PENDING_APPROVAL',
        toStatus: 'APPROVED',
        summary: '申请已审批通过',
        occurredAt: '2026-07-14T02:10:00Z',
      }],
    }
    await route.fulfill({ contentType: 'application/json', body: JSON.stringify(serviceRequest) })
  })
  await page.route('**/api/v1/service-requests/service-request-1/fulfillment/start', async (route) => {
    expect(await route.request().postDataJSON()).toEqual({ version: 1 })
    serviceRequest = {
      ...serviceRequest,
      status: 'FULFILLING',
      version: 2,
      fulfillmentAssigneeName: engineer.displayName,
      fulfillmentAssigneeId: engineer.id,
      linkedTicketId: 'fulfillment-ticket-1',
      linkedTicketNo: 'IT-20260714-0008',
      updatedAt: '2026-07-14T02:20:00Z',
      activities: [...serviceRequest.activities, {
        id: 'service-activity-3',
        type: 'FULFILLMENT_STARTED',
        actorName: engineer.displayName,
        fromStatus: 'APPROVED',
        toStatus: 'FULFILLING',
        summary: '工程师已领取履约',
        occurredAt: '2026-07-14T02:20:00Z',
      }],
    }
    await route.fulfill({ contentType: 'application/json', body: JSON.stringify(serviceRequest) })
  })
  await page.route('**/api/v1/service-requests/service-request-1/fulfillment/complete', async (route) => {
    expect(await route.request().postDataJSON()).toEqual({ version: 2, comment: '许可证已分配并完成激活验证' })
    serviceRequest = {
      ...serviceRequest,
      status: 'COMPLETED',
      version: 3,
      fulfillmentComment: '许可证已分配并完成激活验证',
      completedAt: '2026-07-14T02:30:00Z',
      updatedAt: '2026-07-14T02:30:00Z',
      activities: [...serviceRequest.activities, {
        id: 'service-activity-4',
        type: 'COMPLETED',
        actorName: engineer.displayName,
        fromStatus: 'FULFILLING',
        toStatus: 'COMPLETED',
        summary: '服务交付已完成',
        occurredAt: '2026-07-14T02:30:00Z',
      }],
    }
    await route.fulfill({ contentType: 'application/json', body: JSON.stringify(serviceRequest) })
  })

  await page.goto('/services')
  await expect(page.getByRole('heading', { name: '企业 IT 服务目录' })).toBeVisible()
  await page.getByRole('button', { name: '发起申请' }).click()
  await expect(page.getByRole('heading', { name: '发起服务申请' })).toBeVisible()
  await page.getByLabel('业务用途与必要性').fill('新项目需要使用企业版 IDE 完成 Java 开发与调试。')
  await page.getByRole('button', { name: '提交服务申请' }).click()
  await expect(page.getByText('待审批', { exact: true })).toBeVisible()

  currentUser = approver
  await page.reload()
  await expect(page.getByRole('button', { name: '审批通过' })).toBeVisible()
  await page.getByRole('button', { name: '审批通过' }).click()
  await page.getByLabel('处理意见（可选）').fill('项目用途与许可范围已核对')
  await page.getByRole('button', { name: '确认通过' }).click()
  await expect(page.getByText('已通过', { exact: true })).toBeVisible()

  currentUser = engineer
  await page.reload()
  await page.getByRole('button', { name: '领取履约' }).click()
  await page.getByRole('button', { name: '确认领取' }).click()
  await expect(page.getByText('IT-20260714-0008', { exact: true })).toBeVisible()
  await page.getByRole('button', { name: '完成交付' }).click()
  await page.getByLabel('履约说明（必填）').fill('许可证已分配并完成激活验证')
  await page.getByRole('button', { name: '确认完成' }).click()
  await expect(page.getByText('已完成', { exact: true })).toBeVisible()
  await expect(page.getByText('许可证已分配并完成激活验证', { exact: true })).toBeVisible()
})

test('375px 视口下服务目录与申请表单无横向溢出', async ({ page }) => {
  await page.setViewportSize({ width: 375, height: 812 })
  await mockSession(page, employee)
  await page.route('**/api/v1/service-catalog/items', async (route) => {
    await route.fulfill({
      contentType: 'application/json',
      body: JSON.stringify([{
        id: 'catalog-device',
        code: 'DEVICE_REQUEST',
        name: '办公设备申请',
        description: '申请标准办公电脑与外设。',
        category: '设备服务',
        approvalRequired: true,
        ticketCategoryId: 'ticket-category-device',
        targetHours: 48,
        enabled: true,
      }]),
    })
  })

  await page.goto('/services')
  await expect(page.getByRole('heading', { name: '企业 IT 服务目录' })).toBeVisible()
  await expect(page.getByRole('button', { name: '打开主导航' })).toBeVisible()
  expect(await page.evaluate('document.documentElement.scrollWidth <= document.documentElement.clientWidth')).toBe(true)

  await page.getByRole('button', { name: '发起申请' }).click()
  await expect(page.getByRole('heading', { name: '发起服务申请' })).toBeVisible()
  await expect(page.getByLabel('业务用途与必要性')).toBeVisible()
  expect(await page.evaluate('document.documentElement.scrollWidth <= document.documentElement.clientWidth')).toBe(true)
})

test('Agent 展示检索引用并在人工确认后执行冻结工单提案', async ({ page }) => {
  await mockSession(page)
  await mockConversationMessages(page, 'conversation-1', [
    {
      id: 'message-user-1',
      runId: 'run-1',
      role: 'USER',
      content: '帮我生成一个网络故障工单提案，先不要创建。',
      citations: [],
      createdAt: '2026-07-12T00:00:00Z',
    },
    {
      id: 'message-assistant-1',
      runId: 'run-1',
      role: 'ASSISTANT',
      content: '已生成待确认提案，请检查冻结内容后决定是否执行。',
      citations: [{
        documentId: 'document-1',
        documentTitle: 'VPN 认证失败处理手册',
        version: 1,
        location: 'chunk-1',
        excerpt: '检查日期、时间和时区，清理旧凭据并重新同步 MFA。',
      }],
      createdAt: '2026-07-12T00:00:01Z',
    },
  ])
  await page.route('**/api/v1/agent/conversations?*', async (route) => {
    await route.fulfill({
      contentType: 'application/json',
      body: JSON.stringify({ items: [], page: 0, size: 30, total: 0, totalPages: 0 }),
    })
  })
  await page.route('**/api/v1/tickets/categories', async (route) => {
    await route.fulfill({
      contentType: 'application/json',
      body: JSON.stringify([
        { id: 'network', code: 'NETWORK', name: '网络连接', defaultPriority: 'HIGH' },
      ]),
    })
  })
  await page.route('**/api/v1/agent/runs', async (route) => {
    expect(route.request().method()).toBe('POST')
    expect(route.request().headers()['authorization']).toBe('Bearer access-token')
    expect(route.request().headers()['idempotency-key']).toMatch(/^agent-/)
    await route.fulfill({
      status: 202,
      contentType: 'application/json',
      body: JSON.stringify({ runId: 'run-1', conversationId: 'conversation-1', status: 'QUEUED' }),
    })
  })
  await page.route('**/api/v1/agent/runs/run-1/events', async (route) => {
    expect(route.request().headers()['authorization']).toBe('Bearer access-token')
    const events: Array<[string, Record<string, unknown>]> = [
      ['run.started', { runId: 'run-1' }],
      ['tool.started', { toolCallId: 'tool-1', toolName: 'search_knowledge', status: 'RUNNING' }],
      ['tool.completed', { toolCallId: 'tool-1', toolName: 'search_knowledge', status: 'COMPLETED' }],
      ['assistant.delta', { delta: '请先校准系统时间，再清理 VPN 客户端缓存并重新认证。' }],
      ['citation.added', {
        documentId: 'document-1',
        documentTitle: 'VPN 认证失败处理手册',
        version: 1,
        location: 'chunk-1',
        excerpt: '检查日期、时间和时区，清理旧凭据并重新同步 MFA。',
      }],
      ['proposal.created', {
        id: 'proposal-1',
        runId: 'run-1',
        actionType: 'CREATE_TICKET',
        payload: {
          title: 'VPN 认证失败',
          description: '已按知识手册排查，MFA 通过后仍然失败。',
          categoryId: 'network',
          priority: 'HIGH',
        },
        payloadHash: 'a'.repeat(64),
        expiresAt: '2026-07-12T00:15:00Z',
        status: 'PENDING',
      }],
      ['run.waiting_confirmation', { runId: 'run-1' }],
    ]
    const frames = events
      .map(([name, data]) => `event: ${name}\ndata: ${JSON.stringify(data)}\n\n`)
      .join('')
    await route.fulfill({ status: 200, contentType: 'text/event-stream', body: frames })
  })
  await page.route('**/api/v1/agent/action-proposals/proposal-1/confirm', async (route) => {
    expect(route.request().headers()['idempotency-key']).toMatch(/^confirm-/)
    await route.fulfill({
      contentType: 'application/json',
      body: JSON.stringify({
        id: 'proposal-1',
        runId: 'run-1',
        actionType: 'CREATE_TICKET',
        payload: {
          title: 'VPN 认证失败',
          description: '已按知识手册排查，MFA 通过后仍然失败。',
          categoryId: 'network',
          priority: 'HIGH',
        },
        payloadHash: 'a'.repeat(64),
        expiresAt: '2026-07-12T00:15:00Z',
        status: 'EXECUTED',
        executedResourceId: 'ticket-1',
      }),
    })
  })

  await page.goto('/agent')
  await page.getByRole('button', { name: '帮我生成一个网络故障工单提案，先不要创建。' }).click()
  await page.getByRole('button', { name: '发送' }).click()

  await expect(page.getByRole('heading', { name: '工具执行轨迹' })).toBeVisible()
  await expect(page.getByText('检索企业知识')).toBeVisible()
  await expect(page.getByText('VPN 认证失败处理手册')).toBeVisible()
  await expect(page.getByText('版本 1 · chunk-1')).toBeVisible()
  await expect(page.getByRole('heading', { name: '创建工单提案' })).toBeVisible()
  await expect(page.getByText('载荷校验')).toBeVisible()

  await page.getByRole('button', { name: '确认并创建工单' }).click()
  await page.getByRole('button', { name: '确认创建' }).click()

  await expect(page.getByText('工单已创建，重复确认不会产生第二张工单')).toBeVisible()
  await expect(page.getByRole('button', { name: '查看已创建工单' })).toBeVisible()
})

test('Agent 点击历史会话后按时间顺序恢复消息和引用', async ({ page }) => {
  await mockSession(page)
  await page.route('**/api/v1/agent/conversations?*', async (route) => {
    await route.fulfill({
      contentType: 'application/json',
      body: JSON.stringify({
        items: [{
          id: 'conversation-history',
          title: 'VPN 认证历史排查',
          updatedAt: '2026-07-13T12:05:00Z',
          lastRunStatus: 'COMPLETED',
        }],
        page: 0,
        size: 30,
        total: 1,
        totalPages: 1,
      }),
    })
  })
  await page.route('**/api/v1/tickets/categories', async (route) => {
    await route.fulfill({ contentType: 'application/json', body: '[]' })
  })

  let historyRequests = 0
  await page.route(
    '**/api/v1/agent/conversations/conversation-history/messages?page=0&size=100',
    async (route) => {
      historyRequests += 1
      expect(route.request().method()).toBe('GET')
      expect(route.request().headers()['authorization']).toBe('Bearer access-token')
      await route.fulfill({
        contentType: 'application/json',
        body: JSON.stringify({
          // Deliberately return newest first so the UI must render the conversation chronologically.
          items: [
            {
              id: 'message-assistant',
              runId: 'run-history',
              role: 'ASSISTANT',
              content: '请先同步系统时间，然后清理 VPN 旧凭据并重新认证。',
              citations: [{
                documentId: 'document-vpn',
                documentTitle: 'VPN 认证失败处理手册',
                version: 2,
                location: 'chunk-vpn-3',
                excerpt: '系统时间偏差或旧凭据会导致认证失败。',
              }],
              createdAt: '2026-07-13T12:05:00Z',
            },
            {
              id: 'message-user',
              runId: 'run-history',
              role: 'USER',
              content: '我的 VPN 一直提示认证失败，怎么排查？',
              citations: [],
              createdAt: '2026-07-13T12:00:00Z',
            },
          ],
          page: 0,
          size: 100,
          total: 2,
          totalPages: 1,
        }),
      })
    },
  )

  await page.goto('/agent')
  if ((page.viewportSize()?.width ?? 1280) < 900) {
    const historySelector = page.getByRole('combobox', { name: '选择历史会话' })
    await expect(historySelector).toBeVisible()
    await historySelector.selectOption('conversation-history')
  } else {
    const historyConversation = page.getByRole('button', { name: /VPN 认证历史排查/ })
    await expect(historyConversation).toBeVisible()
    await historyConversation.click()
  }

  await expect.poll(() => historyRequests).toBe(1)
  const messageLog = page.getByRole('log', { name: 'Agent 会话消息' })
  const userMessage = messageLog.getByText('我的 VPN 一直提示认证失败，怎么排查？', { exact: true })
  const assistantMessage = messageLog.getByText('请先同步系统时间，然后清理 VPN 旧凭据并重新认证。', { exact: true })
  await expect(userMessage).toBeVisible()
  await expect(assistantMessage).toBeVisible()
  const renderedMessages = await messageLog.getByRole('article').allTextContents()
  const userMessageIndex = renderedMessages.findIndex((text) => text.includes('我的 VPN 一直提示认证失败'))
  const assistantMessageIndex = renderedMessages.findIndex((text) => text.includes('请先同步系统时间'))
  expect(userMessageIndex).toBeGreaterThanOrEqual(0)
  expect(assistantMessageIndex).toBeGreaterThan(userMessageIndex)
  await expect(messageLog.getByText('VPN 认证失败处理手册', { exact: true })).toBeVisible()
  await expect(messageLog.getByText('版本 2 · chunk-vpn-3', { exact: true })).toBeVisible()
  await expect(messageLog.getByText('系统时间偏差或旧凭据会导致认证失败。', { exact: true })).toBeVisible()
})

test('Agent 用 Enter 只发送一次且 Shift+Enter 仅换行', async ({ page }) => {
  await mockSession(page)
  await mockConversationMessages(page, 'conversation-keyboard', [
    {
      id: 'message-keyboard-user',
      runId: 'run-keyboard',
      role: 'USER',
      content: '第一行排查信息\n第二行补充信息',
      citations: [],
      createdAt: '2026-07-12T00:00:00Z',
    },
    {
      id: 'message-keyboard-assistant',
      runId: 'run-keyboard',
      role: 'ASSISTANT',
      content: '已收到你的两行问题。',
      citations: [],
      createdAt: '2026-07-12T00:00:01Z',
    },
  ])
  await page.route('**/api/v1/agent/conversations?*', async (route) => {
    await route.fulfill({
      contentType: 'application/json',
      body: JSON.stringify({ items: [], page: 0, size: 30, total: 0, totalPages: 0 }),
    })
  })
  await page.route('**/api/v1/tickets/categories', async (route) => {
    await route.fulfill({ contentType: 'application/json', body: '[]' })
  })

  const submittedMessages: string[] = []
  await page.route('**/api/v1/agent/runs', async (route) => {
    const payload = await route.request().postDataJSON() as { message: string }
    submittedMessages.push(payload.message)
    await route.fulfill({
      status: 202,
      contentType: 'application/json',
      body: JSON.stringify({ runId: 'run-keyboard', conversationId: 'conversation-keyboard', status: 'QUEUED' }),
    })
  })
  await page.route('**/api/v1/agent/runs/run-keyboard/events', async (route) => {
    const events: Array<[string, Record<string, unknown>]> = [
      ['run.started', { runId: 'run-keyboard' }],
      ['assistant.delta', { delta: '已收到你的两行问题。' }],
      ['run.completed', { runId: 'run-keyboard' }],
    ]
    const frames = events
      .map(([name, data]) => `event: ${name}\ndata: ${JSON.stringify(data)}\n\n`)
      .join('')
    await route.fulfill({ status: 200, contentType: 'text/event-stream', body: frames })
  })

  await page.goto('/agent')
  const composer = page.getByLabel('向 Agent 提问')
  await expect(page.getByText(/Enter 发送 · Shift\s*\+\s*Enter 换行/)).toBeVisible()
  await composer.fill('第一行排查信息')
  await composer.press('Shift+Enter')

  await expect(composer).toHaveValue('第一行排查信息\n')
  expect(submittedMessages).toHaveLength(0)

  await composer.pressSequentially('第二行补充信息')
  await composer.press('Enter')

  await expect.poll(() => submittedMessages).toEqual([
    '第一行排查信息\n第二行补充信息',
  ])
  await expect(page.getByText('已收到你的两行问题。', { exact: true })).toBeVisible()
  await expect(composer).toHaveValue('')
})

test('工程师可以指派、推进状态并把评论写入工单时间线', async ({ page }) => {
  await mockSession(page, engineer)
  let ticket = {
    id: 'ticket-1',
    code: 'IT-20260712-0001',
    title: 'VPN 无法连接',
    description: '客户端提示认证失败',
    status: 'OPEN',
    priority: 'HIGH',
    categoryName: '网络连接',
    requesterName: '演示员工',
    requesterDepartmentName: '总部信息技术部',
    assigneeName: null as string | null,
    slaDueAt: '2026-07-12T02:00:00Z',
    createdAt: '2026-07-12T00:00:00Z',
    updatedAt: '2026-07-12T00:00:00Z',
    resolvedAt: null,
    version: 0,
    activities: [
      { id: 'activity-1', type: 'CREATED', actorName: '演示员工', summary: '工单已创建', occurredAt: '2026-07-12T00:00:00Z' },
    ],
  }
  await page.route('**/api/v1/tickets/ticket-1', async (route) => {
    await route.fulfill({ contentType: 'application/json', body: JSON.stringify(ticket) })
  })
  await page.route('**/api/v1/users/assignees', async (route) => {
    await route.fulfill({
      contentType: 'application/json',
      body: JSON.stringify([
        { id: 'engineer-1', displayName: '服务台工程师', departmentId: 'department-1', departmentName: '总部信息技术部' },
      ]),
    })
  })
  await page.route('**/api/v1/tickets/ticket-1/assignee', async (route) => {
    expect(await route.request().postDataJSON()).toEqual({ assigneeId: 'engineer-1', version: 0 })
    ticket = { ...ticket, status: 'ASSIGNED', assigneeName: '服务台工程师', version: 1 }
    await route.fulfill({ contentType: 'application/json', body: JSON.stringify(ticket) })
  })
  await page.route('**/api/v1/tickets/ticket-1/status', async (route) => {
    expect(await route.request().postDataJSON()).toEqual({
      status: 'IN_PROGRESS',
      version: 1,
      comment: '开始排查客户端日志',
    })
    ticket = { ...ticket, status: 'IN_PROGRESS', version: 2 }
    await route.fulfill({ contentType: 'application/json', body: JSON.stringify(ticket) })
  })
  await page.route('**/api/v1/tickets/ticket-1/comments', async (route) => {
    expect(await route.request().postDataJSON()).toEqual({ body: '已复现问题，继续检查证书。' })
    ticket = {
      ...ticket,
      activities: [
        ...ticket.activities,
        { id: 'activity-2', type: 'COMMENTED', actorName: '服务台工程师', summary: '已复现问题，继续检查证书。', occurredAt: '2026-07-12T00:10:00Z' },
      ],
    }
    await route.fulfill({ status: 204 })
  })

  await page.goto('/tickets/ticket-1')
  await expect(page.getByRole('heading', { name: 'VPN 无法连接' })).toBeVisible()

  await page.getByRole('combobox', { name: '选择服务台工程师' }).click()
  await page.getByRole('option', { name: '服务台工程师 · 总部信息技术部' }).click()
  await page.getByRole('button', { name: '确认指派' }).click()
  await expect(page.getByText('工单已指派给服务台工程师')).toBeVisible()

  const statusSelect = page.locator('.status-workflow .el-select')
  await statusSelect.scrollIntoViewIfNeeded()
  await statusSelect.click()
  await page.getByText('处理中', { exact: true }).click()
  await page.getByLabel('状态变更说明').fill('开始排查客户端日志')
  await page.getByRole('button', { name: '更新状态' }).click()
  await expect(page.getByText('工单状态已更新')).toBeVisible()

  await page.getByLabel('工单评论').fill('已复现问题，继续检查证书。')
  await page.getByRole('button', { name: '提交评论' }).click()
  await expect(page.getByText('已复现问题，继续检查证书。')).toBeVisible()
})

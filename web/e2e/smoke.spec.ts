import { expect, test, type Page } from '@playwright/test'

const employee = {
  id: 'user-1',
  username: 'employee',
  displayName: '演示员工',
  departmentId: 'department-1',
  departmentName: '总部信息技术部',
  roles: ['EMPLOYEE'],
  permissions: ['TICKET_READ_OWN', 'TICKET_CREATE', 'AGENT_USE', 'KNOWLEDGE_READ'],
}

const engineer = {
  ...employee,
  id: 'engineer-1',
  username: 'engineer',
  displayName: '服务台工程师',
  roles: ['ENGINEER'],
  permissions: ['TICKET_MANAGE', 'TICKET_READ_DEPARTMENT', 'KNOWLEDGE_READ', 'KNOWLEDGE_MANAGE', 'AGENT_USE'],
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
}

async function mockDashboard(page: Page, workspaceMode: 'EMPLOYEE' | 'ENGINEER' | 'ADMIN'): Promise<void> {
  const scopeLabel = workspaceMode === 'ADMIN'
    ? '全组织范围'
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

test('Agent 展示检索引用并在人工确认后执行冻结工单提案', async ({ page }) => {
  await mockSession(page)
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

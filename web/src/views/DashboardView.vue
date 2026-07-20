<script setup lang="ts">
import { computed, onMounted, ref, type Component } from 'vue'
import { useRouter } from 'vue-router'
import {
  ChatLineRound,
  CircleCheck,
  Clock,
  Collection,
  DataAnalysis,
  DocumentChecked,
  OfficeBuilding,
  Tickets,
  UserFilled,
} from '@element-plus/icons-vue'

import { dashboardApi } from '@/api/dashboard'
import { getErrorMessage } from '@/api/http'
import type { DashboardSummary } from '@/api/types'
import MetricCard from '@/components/MetricCard.vue'
import PageHeader from '@/components/PageHeader.vue'
import StatusBadge from '@/components/StatusBadge.vue'
import { useSessionStore } from '@/stores/session'
import { workspaceModeFor, workspaceRoleLabel, workspaceScopeLabel, type WorkspaceMode } from '@/auth/access-control'
import { formatDateTime, formatPercent, formatShortDate, priorityLabel } from '@/utils/format'

const router = useRouter()
const session = useSessionStore()
const loading = ref(true)
const errorMessage = ref('')
const summary = ref<DashboardSummary | null>(null)

interface MetricDefinition {
  label: string
  value: string
  detail: string
  icon: Component
  tone: 'default' | 'warning' | 'success'
}

interface QuickAction {
  label: string
  description: string
  routeName: string
  icon: Component
}

interface WorkspacePresentation {
  title: string
  description: string
  primaryLabel: string
  primaryRoute: string
  trendTitle: string
  recentTitle: string
}

const workspaceMode = computed<WorkspaceMode>(() => {
  const identityMode = workspaceModeFor(session.user)
  return identityMode === 'APPROVER' ? identityMode : (summary.value?.workspaceMode ?? identityMode)
})
const presentation = computed<WorkspacePresentation>(() => {
  const values: Record<WorkspaceMode, WorkspacePresentation> = {
    EMPLOYEE: {
      title: '我的服务工作台',
      description: '跟踪本人请求、SLA 进度，并通过知识与 Agent 快速完成自助排障。',
      primaryLabel: '浏览服务目录',
      primaryRoute: 'service-catalog',
      trendTitle: '我的近 7 天工单趋势',
      recentTitle: '我最近更新的工单',
    },
    APPROVER: {
      title: '服务审批工作台',
      description: '核对待我审批的服务需求，同时跟踪本人申请与工单。',
      primaryLabel: '进入待我审批',
      primaryRoute: 'service-requests',
      trendTitle: '我的近 7 天工单趋势',
      recentTitle: '我最近更新的工单',
    },
    ENGINEER: {
      title: '工程师工作台',
      description: '聚焦部门待办、个人负载与 SLA 风险，形成可执行的服务处理队列。',
      primaryLabel: '进入部门工单队列',
      primaryRoute: 'tickets',
      trendTitle: '部门近 7 天处理趋势',
      recentTitle: '部门最近更新的工单',
    },
    LEAD_ENGINEER: {
      title: '首席服务台工程师工作台',
      description: '统筹全组织工单队列、跨部门服务负载与 SLA 风险，推动关键问题及时闭环。',
      primaryLabel: '进入全组织工单队列',
      primaryRoute: 'tickets',
      trendTitle: '全组织近 7 天处理趋势',
      recentTitle: '全组织最近更新的工单',
    },
    ADMIN: {
      title: '全局运营与治理总览',
      description: '从全组织视角观察服务质量、知识覆盖、Agent 运行与治理风险。',
      primaryLabel: '管理用户与权限',
      primaryRoute: 'admin-users',
      trendTitle: '全组织近 7 天工单趋势',
      recentTitle: '全局最近更新的工单',
    },
  }
  return values[workspaceMode.value]
})

const metrics = computed<MetricDefinition[]>(() => {
  const current = summary.value
  if (!current) return []
  if (workspaceMode.value === 'ENGINEER' || workspaceMode.value === 'LEAD_ENGINEER') {
    const isLeadEngineer = workspaceMode.value === 'LEAD_ENGINEER'
    return [
      {
        label: isLeadEngineer ? '全组织未分配' : '部门未分配',
        value: current.unassignedTickets.toLocaleString('zh-CN'),
        detail: '等待服务台工程师领取或指派',
        icon: Tickets,
        tone: 'warning',
      },
      { label: '指派给我', value: current.assignedToMeTickets.toLocaleString('zh-CN'), detail: '当前由我负责处理的工单', icon: UserFilled, tone: 'default' },
      { label: '等待申请人', value: current.waitingRequesterTickets.toLocaleString('zh-CN'), detail: '已请求补充信息或验证结果', icon: Clock, tone: 'warning' },
      {
        label: '近 7 天已解决',
        value: current.resolvedLast7Days.toLocaleString('zh-CN'),
        detail: isLeadEngineer ? '全组织完成的服务闭环' : '当前部门完成的服务闭环',
        icon: CircleCheck,
        tone: 'success',
      },
    ]
  }
  return [
    {
      label: workspaceMode.value === 'ADMIN' ? '全局待处理工单' : '我的待处理工单',
      value: current.openTickets.toLocaleString('zh-CN'),
      detail: workspaceMode.value === 'ADMIN' ? '全组织仍需服务团队处理' : '本人仍在处理流程中的请求',
      icon: Tickets,
      tone: 'default',
    },
    {
      label: 'SLA 风险',
      value: current.slaAtRiskTickets.toLocaleString('zh-CN'),
      detail: workspaceMode.value === 'ADMIN' ? '全组织即将或已经超时' : '需要关注的本人请求',
      icon: Clock,
      tone: 'warning',
    },
    { label: '可访问知识', value: current.publishedDocuments.toLocaleString('zh-CN'), detail: '已发布且符合当前权限范围', icon: DocumentChecked, tone: 'success' },
    {
      label: workspaceMode.value === 'ADMIN' ? '全局 Agent 成功率' : '我的 Agent 成功率',
      value: formatPercent(current.agentSuccessRate),
      detail: '近 7 天完成且未失败的运行',
      icon: ChatLineRound,
      tone: 'success',
    },
  ]
})

const quickActions = computed<QuickAction[]>(() => {
  const actions: Record<WorkspaceMode, QuickAction[]> = {
    EMPLOYEE: [
      { label: '选择标准服务', description: '从场景模板快速发起请求', routeName: 'service-catalog', icon: Collection },
      { label: '询问 Agent', description: '先通过企业知识自助排障', routeName: 'agent', icon: ChatLineRound },
      { label: '浏览知识中心', description: '查看当前身份可访问的文档', routeName: 'knowledge', icon: DocumentChecked },
    ],
    APPROVER: [
      { label: '处理待审申请', description: '核对业务必要性并作出决策', routeName: 'service-requests', icon: Collection },
      { label: '查看我的申请', description: '跟踪审批和履约进度', routeName: 'service-requests', icon: Tickets },
      { label: '询问 Agent', description: '检索可信知识辅助决策', routeName: 'agent', icon: ChatLineRound },
    ],
    ENGINEER: [
      { label: '处理部门队列', description: '领取未分配和 SLA 风险工单', routeName: 'tickets', icon: Tickets },
      { label: '维护知识', description: '沉淀处理经验并发布索引', routeName: 'knowledge', icon: DocumentChecked },
      { label: '使用工程师 Copilot', description: '检索部门工单和企业知识', routeName: 'agent', icon: ChatLineRound },
    ],
    LEAD_ENGINEER: [
      { label: '统筹全组织队列', description: '处理跨部门未分配和 SLA 风险工单', routeName: 'tickets', icon: Tickets },
      { label: '维护知识', description: '沉淀跨部门处理经验并发布索引', routeName: 'knowledge', icon: DocumentChecked },
      { label: '使用首席工程师 Copilot', description: '检索全组织工单和企业知识', routeName: 'agent', icon: ChatLineRound },
    ],
    ADMIN: [
      { label: '用户与权限', description: '核对身份、角色和授权范围', routeName: 'admin-users', icon: UserFilled },
      { label: '审计业务轨迹', description: '查询用户、Agent 与系统动作', routeName: 'audit', icon: DataAnalysis },
      { label: '治理知识库', description: '关注发布版本与索引状态', routeName: 'knowledge', icon: DocumentChecked },
    ],
  }
  return actions[workspaceMode.value]
})

const trendMax = computed(() => {
  if (!summary.value) return 1
  return Math.max(1, ...summary.value.dailyTrend.flatMap((item) => [item.created, item.resolved]))
})

async function load(): Promise<void> {
  loading.value = true
  errorMessage.value = ''
  try {
    summary.value = await dashboardApi.summary()
  } catch (error: unknown) {
    errorMessage.value = getErrorMessage(error)
  } finally {
    loading.value = false
  }
}

onMounted(load)
</script>

<template>
  <div class="page page-stack">
    <PageHeader :title="presentation.title" :description="presentation.description">
      <template #actions>
        <el-button type="primary" @click="router.push({ name: presentation.primaryRoute })">
          {{ presentation.primaryLabel }}
        </el-button>
      </template>
    </PageHeader>

    <section v-if="summary" class="workspace-scope surface-card" aria-label="当前工作台数据范围">
      <span class="workspace-scope__icon"><el-icon aria-hidden="true"><OfficeBuilding /></el-icon></span>
      <div>
        <strong>{{ workspaceRoleLabel(workspaceMode) }}工作区</strong>
        <p>{{ workspaceMode === 'APPROVER' ? workspaceScopeLabel(session.user) : summary.scopeLabel }} · 所有指标和列表均由服务端按当前身份裁剪。</p>
      </div>
    </section>

    <div v-if="errorMessage" class="error-panel" role="alert">
      <span>{{ errorMessage }}</span>
      <el-button @click="load">重新加载</el-button>
    </div>

    <template v-if="loading">
      <div class="metric-grid" aria-label="正在加载运营指标">
        <el-skeleton v-for="index in 4" :key="index" class="surface-card loading-region" animated />
      </div>
      <el-skeleton class="surface-card loading-region" :rows="6" animated />
    </template>

    <template v-else-if="summary">
      <section class="metric-grid" aria-label="核心服务指标">
        <MetricCard
          v-for="metric in metrics"
          :key="metric.label"
          :label="metric.label"
          :value="metric.value"
          :detail="metric.detail"
          :icon="metric.icon"
          :tone="metric.tone"
        />
      </section>

      <section class="dashboard-grid">
        <article class="surface-card trend-panel">
          <div class="panel-heading">
            <div>
              <h2>{{ presentation.trendTitle }}</h2>
              <p>创建与解决数量，按自然日统计</p>
            </div>
            <div class="chart-legend" aria-label="图例">
              <span><i class="legend-created" />创建</span>
              <span><i class="legend-resolved" />解决</span>
            </div>
          </div>
          <div
            class="trend-chart"
            role="img"
            :aria-label="`近 7 天共创建 ${summary.dailyTrend.reduce((total, item) => total + item.created, 0)} 个工单，解决 ${summary.dailyTrend.reduce((total, item) => total + item.resolved, 0)} 个工单`"
          >
            <div v-for="item in summary.dailyTrend" :key="item.date" class="trend-column">
              <div class="trend-column__bars">
                <span
                  class="trend-bar trend-bar--created"
                  :style="{ height: `${Math.max(4, (item.created / trendMax) * 100)}%` }"
                  :title="`${item.created} 个创建工单`"
                />
                <span
                  class="trend-bar trend-bar--resolved"
                  :style="{ height: `${Math.max(4, (item.resolved / trendMax) * 100)}%` }"
                  :title="`${item.resolved} 个解决工单`"
                />
              </div>
              <span>{{ formatShortDate(item.date) }}</span>
            </div>
          </div>
          <table class="sr-only">
            <caption>近 7 天工单创建与解决数量</caption>
            <thead><tr><th>日期</th><th>创建</th><th>解决</th></tr></thead>
            <tbody>
              <tr v-for="item in summary.dailyTrend" :key="item.date">
                <td>{{ item.date }}</td><td>{{ item.created }}</td><td>{{ item.resolved }}</td>
              </tr>
            </tbody>
          </table>
        </article>

        <article class="surface-card quick-actions">
          <div class="panel-heading"><div><h2>快捷操作</h2><p>从常用服务入口开始</p></div></div>
          <button
            v-for="action in quickActions"
            :key="action.routeName"
            type="button"
            @click="router.push({ name: action.routeName })"
          >
            <el-icon aria-hidden="true"><component :is="action.icon" /></el-icon>
            <span><strong>{{ action.label }}</strong><small>{{ action.description }}</small></span>
          </button>
        </article>
      </section>

      <section class="surface-card recent-panel">
        <div class="panel-heading panel-heading--padded">
          <div><h2>{{ presentation.recentTitle }}</h2><p>优先关注状态与 SLA 截止时间</p></div>
          <el-button text @click="router.push({ name: 'tickets' })">查看全部</el-button>
        </div>
        <el-table :data="summary.recentTickets" empty-text="暂无最近工单">
          <el-table-column label="工单" min-width="280">
            <template #default="scope">
              <button
                class="ticket-link"
                type="button"
                @click="router.push({ name: 'ticket-detail', params: { id: scope.row.id } })"
              >
                <span class="mono">{{ scope.row.code }}</span>
                <strong>{{ scope.row.title }}</strong>
              </button>
            </template>
          </el-table-column>
          <el-table-column label="状态" width="120">
            <template #default="scope"><StatusBadge :status="scope.row.status" /></template>
          </el-table-column>
          <el-table-column label="优先级" width="90">
            <template #default="scope">{{ priorityLabel(scope.row.priority) }}</template>
          </el-table-column>
          <el-table-column label="SLA 截止" min-width="160">
            <template #default="scope"><span class="table-number">{{ formatDateTime(scope.row.slaDueAt) }}</span></template>
          </el-table-column>
        </el-table>
      </section>
    </template>
  </div>
</template>

<style scoped>
.workspace-scope {
  display: flex;
  min-height: 72px;
  padding: 14px 16px;
  gap: 12px;
  align-items: center;
}

.workspace-scope__icon {
  display: grid;
  width: 40px;
  height: 40px;
  flex: 0 0 auto;
  color: var(--color-accent);
  background: var(--color-info-soft);
  border-radius: 9px;
  place-items: center;
}

.workspace-scope strong {
  font-size: 14px;
}

.workspace-scope p {
  margin: 2px 0 0;
  color: var(--color-text-muted);
  font-size: 12px;
}

.metric-grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 16px;
}

.dashboard-grid {
  display: grid;
  grid-template-columns: minmax(0, 2fr) minmax(280px, 1fr);
  gap: 16px;
}

.trend-panel,
.quick-actions {
  padding: 20px;
}

.panel-heading {
  display: flex;
  gap: 16px;
  align-items: flex-start;
  justify-content: space-between;
}

.panel-heading--padded {
  padding: 20px;
}

.panel-heading h2 {
  margin: 0;
  font-size: 17px;
}

.panel-heading p {
  margin: 3px 0 0;
  color: var(--color-text-muted);
  font-size: 13px;
}

.chart-legend {
  display: flex;
  gap: 14px;
  color: var(--color-text-muted);
  font-size: 12px;
}

.chart-legend span {
  display: inline-flex;
  gap: 6px;
  align-items: center;
}

.chart-legend i {
  width: 9px;
  height: 9px;
  border-radius: 2px;
}

.legend-created {
  background: var(--color-accent);
}

.legend-resolved {
  background: var(--color-success);
}

.trend-chart {
  display: grid;
  grid-template-columns: repeat(7, 1fr);
  height: 240px;
  padding-top: 24px;
  margin-top: 18px;
  gap: 12px;
  border-bottom: 1px solid var(--color-border);
}

.trend-column {
  display: grid;
  min-width: 0;
  color: var(--color-text-muted);
  font-size: 11px;
  text-align: center;
  grid-template-rows: 1fr 28px;
}

.trend-column__bars {
  display: flex;
  height: 100%;
  gap: 4px;
  align-items: end;
  justify-content: center;
}

.trend-bar {
  width: min(16px, 36%);
  min-height: 4px;
  border-radius: 3px 3px 0 0;
}

.trend-bar--created {
  background: var(--color-accent);
}

.trend-bar--resolved {
  background: var(--color-success);
}

.trend-column > span {
  padding-top: 8px;
}

.quick-actions {
  display: flex;
  flex-direction: column;
}

.quick-actions button {
  display: flex;
  min-height: 64px;
  padding: 12px;
  margin-top: 12px;
  gap: 12px;
  align-items: center;
  color: var(--color-foreground);
  text-align: left;
  background: var(--color-surface-muted);
  border: 1px solid var(--color-border);
  border-radius: 8px;
  cursor: pointer;
  transition: border-color var(--motion-fast) ease;
}

.quick-actions button:hover {
  border-color: var(--color-accent);
}

.quick-actions .el-icon {
  flex: 0 0 auto;
  color: var(--color-accent);
}

.quick-actions button span {
  display: grid;
}

.quick-actions small {
  color: var(--color-text-muted);
}

.recent-panel {
  overflow: hidden;
}

.ticket-link {
  display: grid;
  padding: 6px 0;
  color: inherit;
  text-align: left;
  background: transparent;
  border: 0;
  cursor: pointer;
}

.ticket-link .mono {
  color: var(--color-text-muted);
  font-size: 11px;
}

.ticket-link strong {
  font-weight: 600;
}

.ticket-link:hover strong {
  color: var(--color-accent);
}

@media (max-width: 1199px) {
  .metric-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}

@media (max-width: 899px) {
  .dashboard-grid {
    grid-template-columns: 1fr;
  }
}

@media (max-width: 599px) {
  .metric-grid {
    grid-template-columns: 1fr;
  }

  .trend-panel {
    overflow-x: auto;
  }

  .trend-chart {
    min-width: 520px;
  }

  .chart-legend {
    flex-direction: column;
    gap: 4px;
  }
}
</style>

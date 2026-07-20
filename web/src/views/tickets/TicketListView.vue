<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { Plus, Search } from '@element-plus/icons-vue'

import { getErrorMessage } from '@/api/http'
import { ticketApi, type TicketListQuery, type TicketQueue } from '@/api/tickets'
import type { TicketStatus, TicketSummary } from '@/api/types'
import EmptyState from '@/components/EmptyState.vue'
import PageHeader from '@/components/PageHeader.vue'
import StatusBadge from '@/components/StatusBadge.vue'
import { formatDateTime, priorityLabel } from '@/utils/format'
import { useSessionStore } from '@/stores/session'
import { canCreateTicket, workspaceModeFor, workspaceScopeLabel } from '@/auth/access-control'

const router = useRouter()
const session = useSessionStore()
const tickets = ref<TicketSummary[]>([])
const loading = ref(true)
const errorMessage = ref('')
const keyword = ref('')
const status = ref<TicketStatus | ''>('')
const page = ref(1)
const pageSize = ref(10)
const total = ref(0)
const workspaceMode = computed(() => workspaceModeFor(session.user))
const canCreate = computed(() => canCreateTicket(session.user))
const queue = ref<TicketQueue>(workspaceMode.value === 'EMPLOYEE' || workspaceMode.value === 'APPROVER' ? 'REQUESTED_BY_ME' : 'ALL')

const presentation = computed(() => {
  if (workspaceMode.value === 'ADMIN') {
    return { title: '全局工单', description: '查看全组织服务请求，识别跨部门积压与 SLA 风险。' }
  }
  if (workspaceMode.value === 'LEAD_ENGINEER') {
    return { title: '全组织工单队列', description: '领取、指派并推进任意部门的服务请求，统筹跨部门积压与 SLA 风险。' }
  }
  if (workspaceMode.value === 'ENGINEER') {
    return { title: '部门工单队列', description: '领取、指派并推进当前部门可见的服务请求。' }
  }
  return { title: '我的工单', description: '跟踪本人提交的请求、负责人和 SLA 进度。' }
})

const queueOptions = computed<{ label: string; value: TicketQueue }[]>(() => {
  if (workspaceMode.value === 'EMPLOYEE' || workspaceMode.value === 'APPROVER') return []
  return [
    {
      label: workspaceMode.value === 'ADMIN' || workspaceMode.value === 'LEAD_ENGINEER'
        ? '全部组织工单'
        : '全部部门工单',
      value: 'ALL',
    },
    { label: '指派给我', value: 'ASSIGNED_TO_ME' },
    { label: '等待分配', value: 'UNASSIGNED' },
    { label: 'SLA 风险', value: 'SLA_RISK' },
  ]
})

async function load(): Promise<void> {
  loading.value = true
  errorMessage.value = ''
  const query: TicketListQuery = { page: page.value - 1, size: pageSize.value, queue: queue.value }
  if (keyword.value.trim()) query.keyword = keyword.value.trim()
  if (status.value) query.status = status.value

  try {
    const result = await ticketApi.list(query)
    tickets.value = result.items
    total.value = result.total
  } catch (error: unknown) {
    errorMessage.value = getErrorMessage(error)
  } finally {
    loading.value = false
  }
}

function search(): void {
  page.value = 1
  void load()
}

function changePage(nextPage: number): void {
  page.value = nextPage
  void load()
}

function openTicket(id: string): void {
  void router.push({ name: 'ticket-detail', params: { id } })
}

onMounted(load)
</script>

<template>
  <div class="page page-stack">
    <PageHeader :title="presentation.title" :description="presentation.description">
      <template #actions>
        <el-button v-if="canCreate" type="primary" :icon="Plus" @click="router.push({ name: 'ticket-create' })">
          新建工单
        </el-button>
      </template>
    </PageHeader>

    <div class="queue-context surface-card">
      <strong>{{ workspaceScopeLabel(session.user) }}</strong>
      <span>队列范围由服务端根据当前用户、部门和角色生成，不能在浏览器中扩大。</span>
    </div>

    <section class="surface-card" aria-label="工单筛选和结果">
      <div class="filter-bar">
        <el-input
          v-model="keyword"
          class="filter-bar__grow"
          clearable
          aria-label="搜索工单"
          placeholder="搜索工单编号或标题"
          :prefix-icon="Search"
          @keyup.enter="search"
          @clear="search"
        />
        <el-select
          v-if="queueOptions.length > 0"
          v-model="queue"
          aria-label="按工作队列筛选"
          placeholder="全部工作队列"
          @change="search"
        >
          <el-option v-for="option in queueOptions" :key="option.value" :label="option.label" :value="option.value" />
        </el-select>
        <el-select v-model="status" aria-label="按状态筛选" placeholder="全部状态" clearable @change="search">
          <el-option label="待处理" value="OPEN" />
          <el-option label="已分配" value="ASSIGNED" />
          <el-option label="处理中" value="IN_PROGRESS" />
          <el-option label="等待申请人" value="WAITING_REQUESTER" />
          <el-option label="已解决" value="RESOLVED" />
          <el-option label="已关闭" value="CLOSED" />
          <el-option label="已取消" value="CANCELLED" />
        </el-select>
        <el-button :icon="Search" @click="search">查询</el-button>
      </div>

      <div v-if="errorMessage" class="error-panel list-error" role="alert">
        <span>{{ errorMessage }}</span>
        <el-button @click="load">重试</el-button>
      </div>

      <div v-if="loading" class="loading-region">
        <el-skeleton :rows="7" animated />
      </div>

      <template v-else-if="tickets.length > 0">
        <el-table class="desktop-ticket-table" :data="tickets" @row-click="(row: TicketSummary) => openTicket(row.id)">
          <el-table-column label="工单" min-width="290">
            <template #default="scope">
              <div class="ticket-title">
                <span class="mono">{{ scope.row.code }}</span>
                <strong>{{ scope.row.title }}</strong>
                <small>{{ scope.row.categoryName }}</small>
              </div>
            </template>
          </el-table-column>
          <el-table-column label="状态" width="120">
            <template #default="scope"><StatusBadge :status="scope.row.status" /></template>
          </el-table-column>
          <el-table-column label="优先级" width="90">
            <template #default="scope">{{ priorityLabel(scope.row.priority) }}</template>
          </el-table-column>
          <el-table-column v-if="workspaceMode !== 'EMPLOYEE'" label="申请人" min-width="130" prop="requesterName" />
          <el-table-column label="负责人" min-width="130">
            <template #default="scope">{{ scope.row.assigneeName ?? '待分配' }}</template>
          </el-table-column>
          <el-table-column label="SLA 截止" min-width="165">
            <template #default="scope"><span class="table-number">{{ formatDateTime(scope.row.slaDueAt) }}</span></template>
          </el-table-column>
          <el-table-column label="更新时间" min-width="165">
            <template #default="scope"><span class="table-number">{{ formatDateTime(scope.row.updatedAt) }}</span></template>
          </el-table-column>
        </el-table>

        <div class="mobile-ticket-list">
          <button v-for="ticket in tickets" :key="ticket.id" type="button" @click="openTicket(ticket.id)">
            <span class="mobile-ticket-list__top">
              <span class="mono">{{ ticket.code }}</span>
              <StatusBadge :status="ticket.status" />
            </span>
            <strong>{{ ticket.title }}</strong>
            <span class="mobile-ticket-list__meta">
              <span>{{ ticket.categoryName }} · {{ priorityLabel(ticket.priority) }}优先级</span>
              <span v-if="workspaceMode !== 'EMPLOYEE'">申请人 {{ ticket.requesterName }}</span>
              <span>SLA {{ formatDateTime(ticket.slaDueAt) }}</span>
            </span>
          </button>
        </div>

        <div class="table-footer">
          <el-pagination
            background
            layout="prev, pager, next"
            :current-page="page"
            :page-size="pageSize"
            :total="total"
            @current-change="changePage"
          />
        </div>
      </template>

      <EmptyState
        v-else
        title="没有匹配的工单"
        description="调整筛选条件，或提交一个新工单开始跟踪问题。"
      >
        <el-button v-if="canCreate" type="primary" @click="router.push({ name: 'ticket-create' })">新建工单</el-button>
      </EmptyState>
    </section>
  </div>
</template>

<style scoped>
.queue-context {
  display: flex;
  min-height: 52px;
  padding: 12px 16px;
  gap: 8px 16px;
  align-items: center;
  flex-wrap: wrap;
}

.queue-context strong {
  color: var(--color-accent);
  font-size: 13px;
}

.queue-context span {
  color: var(--color-text-muted);
  font-size: 12px;
}

.list-error {
  margin: 0 16px 16px;
}

.desktop-ticket-table :deep(.el-table__row) {
  cursor: pointer;
}

.ticket-title {
  display: grid;
  padding: 5px 0;
}

.ticket-title .mono {
  color: var(--color-text-muted);
  font-size: 11px;
}

.ticket-title strong {
  margin: 2px 0;
}

.ticket-title small {
  color: var(--color-text-muted);
}

.mobile-ticket-list {
  display: none;
}

@media (max-width: 767px) {
  .desktop-ticket-table {
    display: none;
  }

  .mobile-ticket-list {
    display: grid;
    padding: 0 12px 12px;
    gap: 10px;
  }

  .mobile-ticket-list button {
    display: grid;
    width: 100%;
    min-height: 112px;
    padding: 14px;
    gap: 8px;
    color: var(--color-foreground);
    text-align: left;
    background: var(--color-surface);
    border: 1px solid var(--color-border);
    border-radius: 8px;
  }

  .mobile-ticket-list__top {
    display: flex;
    align-items: center;
    justify-content: space-between;
  }

  .mobile-ticket-list__top .mono {
    color: var(--color-text-muted);
    font-size: 12px;
  }

  .mobile-ticket-list__meta {
    display: grid;
    color: var(--color-text-muted);
    font-size: 12px;
  }
}
</style>

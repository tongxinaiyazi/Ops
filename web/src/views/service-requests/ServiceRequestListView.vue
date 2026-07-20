<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { Plus, Refresh, Tickets } from '@element-plus/icons-vue'

import { getErrorMessage } from '@/api/http'
import {
  serviceRequestApi,
  type ServiceRequestListQuery,
  type ServiceRequestQueue,
} from '@/api/service-requests'
import type { ServiceRequestStatus, ServiceRequestSummary } from '@/api/types'
import {
  canApproveServiceRequest,
  canCreateServiceRequest,
  canFulfillServiceRequest,
  canReadOwnServiceRequests,
} from '@/auth/access-control'
import EmptyState from '@/components/EmptyState.vue'
import PageHeader from '@/components/PageHeader.vue'
import ServiceRequestStatusBadge from '@/components/ServiceRequestStatusBadge.vue'
import { defaultServiceRequestQueue } from '@/features/service-requests/queues'
import { useSessionStore } from '@/stores/session'
import { formatDateTime } from '@/utils/format'

interface QueueOption {
  value: ServiceRequestQueue
  label: string
  description: string
}

const route = useRoute()
const router = useRouter()
const session = useSessionStore()
const requests = ref<ServiceRequestSummary[]>([])
const loading = ref(true)
const errorMessage = ref('')
const activeQueue = ref<ServiceRequestQueue>('MY')
const status = ref<ServiceRequestStatus | ''>('')
const page = ref(1)
const pageSize = ref(10)
const total = ref(0)

const canCreate = computed(() => canCreateServiceRequest(session.user))
const queueOptions = computed<QueueOption[]>(() => {
  const options: QueueOption[] = []
  if (canReadOwnServiceRequests(session.user)) {
    options.push({ value: 'MY', label: '我的申请', description: '跟踪我发起的审批与交付进度' })
  }
  if (canApproveServiceRequest(session.user)) {
    options.push({ value: 'APPROVAL', label: '待我审批', description: '核对业务必要性并作出决策' })
  }
  if (canFulfillServiceRequest(session.user)) {
    options.push({ value: 'FULFILLMENT', label: '履约队列', description: '领取已通过申请并完成交付' })
  }
  return options
})
const activeQueueContext = computed(() => queueOptions.value.find((option) => option.value === activeQueue.value))

const statusOptions: { value: ServiceRequestStatus; label: string }[] = [
  { value: 'PENDING_APPROVAL', label: '待审批' },
  { value: 'APPROVED', label: '已通过' },
  { value: 'REJECTED', label: '已驳回' },
  { value: 'FULFILLING', label: '履约中' },
  { value: 'COMPLETED', label: '已完成' },
  { value: 'CANCELLED', label: '已取消' },
]

function isQueue(value: unknown): value is ServiceRequestQueue {
  return value === 'MY' || value === 'APPROVAL' || value === 'FULFILLMENT'
}

function initializeQueue(): void {
  const requested = route.query.queue
  if (isQueue(requested) && queueOptions.value.some((option) => option.value === requested)) {
    activeQueue.value = requested
    return
  }
  const preferred = defaultServiceRequestQueue({
    canApprove: canApproveServiceRequest(session.user),
    canFulfill: canFulfillServiceRequest(session.user),
  })
  activeQueue.value = queueOptions.value.some((option) => option.value === preferred)
    ? preferred
    : (queueOptions.value[0]?.value ?? 'MY')
}

async function load(): Promise<void> {
  if (!queueOptions.value.some((option) => option.value === activeQueue.value)) return
  loading.value = true
  errorMessage.value = ''
  const query: ServiceRequestListQuery = {
    page: page.value - 1,
    size: pageSize.value,
    queue: activeQueue.value,
  }
  if (status.value) query.status = status.value

  try {
    const result = await serviceRequestApi.list(query)
    requests.value = result.items
    total.value = result.total
  } catch (error: unknown) {
    errorMessage.value = getErrorMessage(error)
  } finally {
    loading.value = false
  }
}

async function selectQueue(queue: ServiceRequestQueue): Promise<void> {
  if (activeQueue.value === queue) return
  activeQueue.value = queue
  status.value = ''
  page.value = 1
  await router.replace({ query: { queue } })
  await load()
}

async function applyFilter(): Promise<void> {
  page.value = 1
  const query: Record<string, string> = { queue: activeQueue.value }
  if (status.value) query.status = status.value
  await router.replace({ query })
  await load()
}

function changePage(nextPage: number): void {
  page.value = nextPage
  void load()
}

async function openRequest(request: ServiceRequestSummary): Promise<void> {
  await router.push({
    name: 'service-request-detail',
    params: { id: request.id },
    query: { fromQueue: activeQueue.value },
  })
}

onMounted(() => {
  initializeQueue()
  if (typeof route.query.status === 'string' && statusOptions.some((option) => option.value === route.query.status)) {
    status.value = route.query.status as ServiceRequestStatus
  }
  void load()
})
</script>

<template>
  <div class="page page-stack">
    <PageHeader title="服务申请中心" description="一处跟踪申请、完成审批并推进服务交付，所有可见范围均由服务端裁剪。">
      <template #actions>
        <el-button :icon="Refresh" :loading="loading" @click="load">刷新</el-button>
        <el-button v-if="canCreate" type="primary" :icon="Plus" @click="router.push({ name: 'service-catalog' })">发起申请</el-button>
      </template>
    </PageHeader>

    <section v-if="queueOptions.length > 0" class="queue-tabs surface-card" aria-label="服务申请队列">
      <div role="tablist" aria-label="选择服务申请队列">
        <button
          v-for="option in queueOptions"
          :key="option.value"
          type="button"
          role="tab"
          :aria-selected="activeQueue === option.value"
          :class="{ 'queue-tab--active': activeQueue === option.value }"
          @click="selectQueue(option.value)"
        >
          <strong>{{ option.label }}</strong>
          <span>{{ option.description }}</span>
        </button>
      </div>
      <p><el-icon aria-hidden="true"><Tickets /></el-icon>{{ activeQueueContext?.description }}</p>
    </section>

    <section class="surface-card" aria-label="服务申请筛选与结果">
      <div class="filter-bar">
        <el-select v-model="status" clearable aria-label="按申请状态筛选" placeholder="全部状态" @change="applyFilter">
          <el-option v-for="option in statusOptions" :key="option.value" :label="option.label" :value="option.value" />
        </el-select>
        <span class="filter-summary">共 {{ total }} 条申请</span>
      </div>

      <div v-if="errorMessage" class="error-panel list-error" role="alert">
        <span>{{ errorMessage }}</span>
        <el-button @click="load">重试</el-button>
      </div>

      <div v-if="loading" class="loading-region" aria-label="正在加载服务申请">
        <el-skeleton :rows="7" animated />
      </div>

      <template v-else-if="requests.length > 0">
        <el-table class="desktop-request-table" :data="requests" @row-click="openRequest">
          <el-table-column label="服务申请" min-width="300">
            <template #default="scope">
              <div class="request-title">
                <span class="mono">{{ scope.row.requestNo }}</span>
                <strong>{{ scope.row.subject }}</strong>
                <small>{{ scope.row.catalogItemName }}</small>
              </div>
            </template>
          </el-table-column>
          <el-table-column label="状态" width="125">
            <template #default="scope"><ServiceRequestStatusBadge :status="scope.row.status" /></template>
          </el-table-column>
          <el-table-column v-if="activeQueue !== 'MY'" label="申请人" min-width="150">
            <template #default="scope"><strong>{{ scope.row.requesterName }}</strong><br><small>{{ scope.row.requesterDepartmentName }}</small></template>
          </el-table-column>
          <el-table-column label="当前责任人" min-width="140">
            <template #default="scope">{{ scope.row.fulfillmentAssigneeName ?? scope.row.approverName ?? '待分配' }}</template>
          </el-table-column>
          <el-table-column label="期望日期" min-width="130">
            <template #default="scope"><span class="table-number">{{ scope.row.neededBy ?? '未指定' }}</span></template>
          </el-table-column>
          <el-table-column label="最近更新" min-width="170">
            <template #default="scope"><span class="table-number">{{ formatDateTime(scope.row.updatedAt) }}</span></template>
          </el-table-column>
        </el-table>

        <div class="mobile-request-list">
          <button v-for="item in requests" :key="item.id" type="button" @click="openRequest(item)">
            <span class="mobile-request-list__top">
              <span class="mono">{{ item.requestNo }}</span>
              <ServiceRequestStatusBadge :status="item.status" />
            </span>
            <strong>{{ item.subject }}</strong>
            <span>{{ item.catalogItemName }}</span>
            <small v-if="activeQueue !== 'MY'">{{ item.requesterName }} · {{ item.requesterDepartmentName }}</small>
            <small>更新于 {{ formatDateTime(item.updatedAt) }}</small>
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

      <EmptyState v-else title="当前队列没有申请" :description="activeQueueContext?.description ?? '当前没有可见申请。'">
        <el-button v-if="canCreate && activeQueue === 'MY'" type="primary" @click="router.push({ name: 'service-catalog' })">从服务目录发起</el-button>
      </EmptyState>
    </section>
  </div>
</template>

<style scoped>
.queue-tabs {
  padding: 16px;
}

.queue-tabs > div {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 10px;
}

.queue-tabs button {
  display: grid;
  min-height: 76px;
  padding: 12px 14px;
  gap: 2px;
  color: var(--color-secondary);
  text-align: left;
  background: var(--color-surface);
  border: 1px solid var(--color-border);
  border-radius: 8px;
  cursor: pointer;
  transition: border-color var(--motion-fast) ease, background var(--motion-fast) ease;
}

.queue-tabs button:hover,
.queue-tabs button:focus-visible {
  border-color: var(--color-accent);
}

.queue-tabs button strong { color: var(--color-foreground); }
.queue-tabs button span { color: var(--color-text-muted); font-size: 12px; line-height: 1.45; }
.queue-tabs .queue-tab--active { background: var(--color-info-soft); border-color: var(--color-accent); }
.queue-tabs .queue-tab--active strong { color: var(--color-accent); }
.queue-tabs > p { display: flex; margin: 14px 0 0; gap: 7px; align-items: center; color: var(--color-text-muted); font-size: 12px; }

.filter-summary { margin-left: auto; color: var(--color-text-muted); font-size: 12px; }
.list-error { margin: 0 16px 16px; }
.desktop-request-table :deep(.el-table__row) { cursor: pointer; }
.request-title { display: grid; padding: 5px 0; }
.request-title .mono { color: var(--color-text-muted); font-size: 11px; }
.request-title strong { margin: 2px 0; }
.request-title small,
.desktop-request-table small { color: var(--color-text-muted); }
.mobile-request-list { display: none; }

@media (max-width: 899px) {
  .queue-tabs > div { grid-template-columns: 1fr; }
}

@media (max-width: 767px) {
  .desktop-request-table { display: none; }
  .mobile-request-list { display: grid; padding: 0 12px 12px; gap: 10px; }
  .mobile-request-list button {
    display: grid;
    width: 100%;
    min-height: 150px;
    padding: 14px;
    gap: 7px;
    color: var(--color-secondary);
    text-align: left;
    background: var(--color-surface);
    border: 1px solid var(--color-border);
    border-radius: 8px;
    cursor: pointer;
  }
  .mobile-request-list button > strong { color: var(--color-foreground); }
  .mobile-request-list button > small { color: var(--color-text-muted); }
  .mobile-request-list__top { display: flex; gap: 8px; align-items: center; justify-content: space-between; }
  .mobile-request-list__top .mono { color: var(--color-text-muted); font-size: 12px; }
  .filter-summary { margin-left: 0; }
}
</style>

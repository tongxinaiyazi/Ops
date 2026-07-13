<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { Refresh, Search } from '@element-plus/icons-vue'

import { auditApi, type AuditQuery } from '@/api/audit'
import { getErrorMessage } from '@/api/http'
import type { AuditEvent } from '@/api/types'
import EmptyState from '@/components/EmptyState.vue'
import PageHeader from '@/components/PageHeader.vue'
import StatusBadge from '@/components/StatusBadge.vue'
import { useSessionStore } from '@/stores/session'
import { formatDateTime } from '@/utils/format'
import { hasPermission } from '@/auth/access-control'

const session = useSessionStore()
const events = ref<AuditEvent[]>([])
const loading = ref(false)
const errorMessage = ref('')
const keyword = ref('')
const outcome = ref<AuditEvent['result'] | ''>('')
const category = ref('')
const page = ref(1)
const pageSize = ref(20)
const total = ref(0)

const canReadAudit = computed(
  () => hasPermission(session.user, 'AUDIT_READ'),
)

async function load(): Promise<void> {
  if (!canReadAudit.value) return
  loading.value = true
  errorMessage.value = ''
  const query: AuditQuery = { page: page.value - 1, size: pageSize.value }
  if (keyword.value.trim()) query.keyword = keyword.value.trim()
  if (outcome.value) query.result = outcome.value
  if (category.value) query.category = category.value
  try {
    const result = await auditApi.list(query)
    events.value = result.items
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

function actorTypeLabel(type: AuditEvent['actorType']): string {
  const labels: Record<AuditEvent['actorType'], string> = {
    USER: '用户',
    AGENT: 'Agent',
    SYSTEM: '系统',
  }
  return labels[type]
}

function actionLabel(action: string): string {
  const labels: Record<string, string> = {
    TICKET_CREATED: '创建工单',
    TICKET_STATUS_CHANGED: '更新工单状态',
    TICKET_ASSIGNED: '指派工单',
    TICKET_COMMENT_ADDED: '添加工单评论',
    KNOWLEDGE_DOCUMENT_CREATED: '创建知识文档',
    KNOWLEDGE_INDEX_REQUESTED: '提交知识索引',
    KNOWLEDGE_INDEX_COMPLETED: '完成知识索引',
    KNOWLEDGE_INDEX_FAILED: '知识索引失败',
    KNOWLEDGE_INDEX_RETRY_SCHEDULED: '重试知识索引',
    AGENT_RUN_STARTED: '启动 Agent 运行',
    AGENT_RUN_COMPLETED: '完成 Agent 运行',
    AGENT_RUN_FAILED: 'Agent 运行失败',
    AGENT_PROPOSAL_CREATED: '创建 Agent 提案',
    AGENT_PROPOSAL_EXECUTED: '执行 Agent 提案',
    AUDIT_EVENTS_READ: '读取审计事件',
  }
  return labels[action] ?? action
}

function resourceLabel(event: AuditEvent): string {
  if (!event.resourceType) return '—'
  return event.resourceId ? `${event.resourceType} · ${event.resourceId.slice(0, 8)}` : event.resourceType
}

onMounted(load)
</script>

<template>
  <div class="page page-stack">
    <PageHeader title="审计日志" description="查询脱敏后的用户、系统与 Agent 业务轨迹。审计记录只追加、不物理删除。">
      <template #actions>
        <el-button v-if="canReadAudit" :icon="Refresh" :loading="loading" @click="load">刷新</el-button>
      </template>
    </PageHeader>

    <section v-if="!canReadAudit" class="surface-card">
      <EmptyState title="没有审计读取权限" description="审计数据仅对管理员或具备 AUDIT_READ 权限的人员开放。" />
    </section>

    <section v-else class="surface-card" aria-label="审计事件筛选和结果">
      <form class="filter-bar" @submit.prevent="search">
        <el-input
          v-model="keyword"
          class="filter-bar__grow"
          clearable
          aria-label="搜索审计事件"
          placeholder="搜索操作、资源 ID 或执行主体"
          :prefix-icon="Search"
          @clear="search"
        />
        <el-select v-model="category" clearable aria-label="按审计类别筛选" placeholder="全部类别">
          <el-option label="工单" value="TICKET" />
          <el-option label="知识" value="KNOWLEDGE" />
          <el-option label="Agent" value="AGENT" />
          <el-option label="审计" value="AUDIT" />
          <el-option label="认证" value="AUTH" />
        </el-select>
        <el-select v-model="outcome" clearable aria-label="按执行结果筛选" placeholder="全部结果">
          <el-option label="成功" value="SUCCESS" />
          <el-option label="已拒绝" value="DENIED" />
          <el-option label="失败" value="FAILED" />
        </el-select>
        <el-button native-type="submit" :icon="Search">查询</el-button>
      </form>

      <div v-if="errorMessage" class="error-panel audit-error" role="alert">
        <span>{{ errorMessage }}</span>
        <el-button @click="load">重试</el-button>
      </div>

      <div v-if="loading" class="loading-region" aria-label="正在加载审计事件">
        <el-skeleton :rows="8" animated />
      </div>

      <template v-else-if="events.length > 0">
        <el-table class="desktop-audit-table" :data="events" row-key="id">
          <el-table-column label="时间" min-width="176">
            <template #default="scope"><span class="table-number">{{ formatDateTime(scope.row.occurredAt) }}</span></template>
          </el-table-column>
          <el-table-column label="执行主体" min-width="150">
            <template #default="scope">
              <div class="actor-cell"><strong>{{ scope.row.actorName }}</strong><span>{{ actorTypeLabel(scope.row.actorType) }}</span></div>
            </template>
          </el-table-column>
          <el-table-column label="操作" min-width="180">
            <template #default="scope"><span>{{ actionLabel(scope.row.action) }}</span></template>
          </el-table-column>
          <el-table-column label="资源" min-width="190">
            <template #default="scope"><span class="mono resource-cell" :title="scope.row.resourceId">{{ resourceLabel(scope.row) }}</span></template>
          </el-table-column>
          <el-table-column label="结果" width="108">
            <template #default="scope"><StatusBadge :status="scope.row.result" /></template>
          </el-table-column>
          <el-table-column label="摘要" min-width="240" prop="summary" show-overflow-tooltip />
          <el-table-column label="Trace ID" min-width="150">
            <template #default="scope"><span class="mono trace-id" :title="scope.row.traceId">{{ scope.row.traceId.slice(0, 12) }}…</span></template>
          </el-table-column>
        </el-table>

        <div class="mobile-audit-list">
          <article v-for="event in events" :key="event.id" class="audit-card">
            <header><StatusBadge :status="event.result" /><time>{{ formatDateTime(event.occurredAt) }}</time></header>
            <h2>{{ actionLabel(event.action) }}</h2>
            <p>{{ event.summary }}</p>
            <dl>
              <div><dt>主体</dt><dd>{{ event.actorName }} · {{ actorTypeLabel(event.actorType) }}</dd></div>
              <div><dt>资源</dt><dd class="mono">{{ resourceLabel(event) }}</dd></div>
              <div><dt>Trace</dt><dd class="mono">{{ event.traceId.slice(0, 16) }}…</dd></div>
            </dl>
          </article>
        </div>

        <div class="table-footer">
          <span class="result-count">共 {{ total }} 条不可变审计记录</span>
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

      <EmptyState v-else title="没有匹配的审计事件" description="调整筛选条件后重试。" />
    </section>
  </div>
</template>

<style scoped>
.audit-error { margin: 0 16px 16px; }
.actor-cell { display: grid; }
.actor-cell strong { font-size: 13px; }
.actor-cell span { color: var(--color-text-muted); font-size: 11px; }
.resource-cell,
.trace-id { display: inline-block; max-width: 100%; overflow: hidden; font-size: 12px; text-overflow: ellipsis; white-space: nowrap; }
.mobile-audit-list { display: none; }
.result-count { margin-right: auto; color: var(--color-text-muted); font-size: 12px; }

@media (max-width: 767px) {
  .desktop-audit-table { display: none; }
  .mobile-audit-list { display: grid; padding: 0 12px 12px; gap: 12px; }
  .audit-card { padding: 15px; border: 1px solid var(--color-border); border-radius: var(--radius-md); }
  .audit-card header { display: flex; align-items: center; justify-content: space-between; }
  .audit-card time { color: var(--color-text-muted); font-size: 11px; }
  .audit-card h2 { margin: 12px 0 4px; font-size: 16px; }
  .audit-card p { margin: 0 0 12px; color: var(--color-secondary); }
  .audit-card dl { display: grid; margin: 0; gap: 6px; }
  .audit-card dl div { display: grid; grid-template-columns: 56px minmax(0, 1fr); gap: 8px; }
  .audit-card dt { color: var(--color-text-muted); }
  .audit-card dd { margin: 0; overflow-wrap: anywhere; }
  .table-footer { gap: 10px; flex-direction: column; }
  .result-count { margin: 0; }
}
</style>

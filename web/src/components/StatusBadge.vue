<script setup lang="ts">
import { computed } from 'vue'

const props = defineProps<{ status: string }>()

const statusMap: Record<string, { label: string; tone: string }> = {
  OPEN: { label: '待处理', tone: 'info' },
  ASSIGNED: { label: '已分配', tone: 'primary' },
  IN_PROGRESS: { label: '处理中', tone: 'primary' },
  WAITING_REQUESTER: { label: '等待申请人', tone: 'warning' },
  RESOLVED: { label: '已解决', tone: 'success' },
  CLOSED: { label: '已关闭', tone: 'neutral' },
  CANCELLED: { label: '已取消', tone: 'neutral' },
  DRAFT: { label: '草稿', tone: 'neutral' },
  REVIEWING: { label: '审核中', tone: 'warning' },
  PUBLISHED: { label: '已发布', tone: 'success' },
  ARCHIVED: { label: '已归档', tone: 'neutral' },
  SUCCESS: { label: '成功', tone: 'success' },
  DENIED: { label: '已拒绝', tone: 'warning' },
  FAILED: { label: '失败', tone: 'danger' },
  RUNNING: { label: '运行中', tone: 'primary' },
  COMPLETED: { label: '已完成', tone: 'success' },
  WAITING_CONFIRMATION: { label: '等待确认', tone: 'warning' },
  QUEUED: { label: '排队中', tone: 'neutral' },
  TIMED_OUT: { label: '已超时', tone: 'danger' },
  PENDING: { label: '待确认', tone: 'warning' },
  EXECUTED: { label: '已执行', tone: 'success' },
  REJECTED: { label: '已拒绝', tone: 'neutral' },
  EXPIRED: { label: '已过期', tone: 'danger' },
  ACTIVE: { label: '正常', tone: 'success' },
  LOCKED: { label: '已锁定', tone: 'warning' },
  DISABLED: { label: '已停用', tone: 'neutral' },
}

const config = computed(() => statusMap[props.status] ?? { label: props.status, tone: 'neutral' })
</script>

<template>
  <span class="status-badge" :class="`status-badge--${config.tone}`">
    <span class="status-badge__dot" aria-hidden="true" />
    {{ config.label }}
  </span>
</template>

<style scoped>
.status-badge {
  display: inline-flex;
  gap: 6px;
  align-items: center;
  min-height: 26px;
  padding: 2px 9px;
  color: var(--badge-color, var(--color-secondary));
  font-size: 13px;
  font-weight: 600;
  white-space: nowrap;
  background: var(--badge-bg, var(--color-surface-muted));
  border: 1px solid color-mix(in srgb, var(--badge-color, var(--color-secondary)) 24%, transparent);
  border-radius: 999px;
}

.status-badge__dot {
  width: 7px;
  height: 7px;
  background: currentcolor;
  border-radius: 50%;
}

.status-badge--primary,
.status-badge--info {
  --badge-color: var(--color-accent);
  --badge-bg: var(--color-info-soft);
}

.status-badge--success {
  --badge-color: var(--color-success);
  --badge-bg: var(--color-success-soft);
}

.status-badge--warning {
  --badge-color: var(--color-warning);
  --badge-bg: var(--color-warning-soft);
}

.status-badge--danger {
  --badge-color: var(--color-destructive);
  --badge-bg: var(--color-destructive-soft);
}
</style>

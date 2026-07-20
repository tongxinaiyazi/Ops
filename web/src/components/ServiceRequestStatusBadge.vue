<script setup lang="ts">
import { computed } from 'vue'

import type { ServiceRequestStatus } from '@/api/types'
import { serviceRequestStatusMeta } from '@/features/service-requests/presentation'

const props = defineProps<{ status: ServiceRequestStatus }>()
const metadata = computed(() => serviceRequestStatusMeta(props.status))
</script>

<template>
  <span class="request-status" :class="`request-status--${metadata.tone}`" role="status">
    <span class="request-status__dot" aria-hidden="true" />
    {{ metadata.label }}
  </span>
</template>

<style scoped>
.request-status {
  display: inline-flex;
  min-height: 28px;
  padding: 4px 9px;
  gap: 7px;
  align-items: center;
  color: var(--color-secondary);
  font-size: 12px;
  font-weight: 600;
  background: var(--color-surface-muted);
  border: 1px solid var(--color-border);
  border-radius: 999px;
  white-space: nowrap;
}

.request-status__dot {
  width: 7px;
  height: 7px;
  background: currentColor;
  border-radius: 50%;
}

.request-status--warning {
  color: var(--color-warning);
  background: var(--color-warning-soft);
}

.request-status--danger {
  color: var(--color-destructive);
  background: var(--color-destructive-soft);
}

.request-status--success {
  color: var(--color-success);
  background: var(--color-success-soft);
}

.request-status--primary,
.request-status--info {
  color: var(--color-accent);
  background: var(--color-info-soft);
}
</style>

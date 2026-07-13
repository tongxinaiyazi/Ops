<script setup lang="ts">
import type { Component } from 'vue'

withDefaults(
  defineProps<{
    label: string
    value: string
    detail: string
    icon: Component
    tone?: 'default' | 'warning' | 'success'
  }>(),
  { tone: 'default' },
)
</script>

<template>
  <article class="metric-card surface-card" :class="`metric-card--${tone}`">
    <div class="metric-card__heading">
      <span>{{ label }}</span>
      <el-icon :size="20" aria-hidden="true"><component :is="icon" /></el-icon>
    </div>
    <strong class="metric-card__value">{{ value }}</strong>
    <p>{{ detail }}</p>
  </article>
</template>

<style scoped>
.metric-card {
  min-height: 154px;
  padding: 20px;
}

.metric-card__heading {
  display: flex;
  align-items: center;
  justify-content: space-between;
  color: var(--color-text-muted);
  font-size: 14px;
  font-weight: 600;
}

.metric-card__heading .el-icon {
  display: grid;
  width: 36px;
  height: 36px;
  color: var(--metric-tone, var(--color-accent));
  background: color-mix(in srgb, var(--metric-tone, var(--color-accent)) 12%, transparent);
  border-radius: 9px;
  place-items: center;
}

.metric-card__value {
  display: block;
  margin-top: 12px;
  font-family: var(--font-mono);
  font-size: 30px;
  line-height: 1.2;
  font-variant-numeric: tabular-nums;
}

p {
  margin: 8px 0 0;
  color: var(--color-text-muted);
  font-size: 13px;
}

.metric-card--warning {
  --metric-tone: var(--color-warning);
}

.metric-card--success {
  --metric-tone: var(--color-success);
}
</style>

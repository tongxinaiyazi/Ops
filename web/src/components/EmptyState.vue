<script setup lang="ts">
import { DocumentRemove } from '@element-plus/icons-vue'

defineProps<{
  title: string
  description: string
}>()
</script>

<template>
  <div class="empty-state" role="status">
    <el-icon :size="36" aria-hidden="true"><DocumentRemove /></el-icon>
    <strong>{{ title }}</strong>
    <p>{{ description }}</p>
    <slot />
  </div>
</template>

<style scoped>
.empty-state {
  display: grid;
  justify-items: center;
  min-height: 220px;
  padding: 40px 24px;
  color: var(--color-text-muted);
  text-align: center;
}

strong {
  margin-top: 12px;
  color: var(--color-foreground);
  font-size: 17px;
}

p {
  max-width: 48ch;
  margin: 6px 0 16px;
}
</style>

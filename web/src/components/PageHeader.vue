<script setup lang="ts">
defineProps<{
  title: string
  description: string
}>()
</script>

<template>
  <header class="page-header">
    <div>
      <h1>{{ title }}</h1>
      <p>{{ description }}</p>
    </div>
    <div v-if="$slots.actions" class="page-header__actions">
      <slot name="actions" />
    </div>
  </header>
</template>

<style scoped>
.page-header {
  display: flex;
  gap: 24px;
  align-items: flex-start;
  justify-content: space-between;
}

h1 {
  margin: 0;
  font-size: clamp(24px, 3vw, 32px);
  line-height: 1.25;
  letter-spacing: -0.02em;
}

p {
  max-width: 68ch;
  margin: 8px 0 0;
  color: var(--color-text-muted);
}

.page-header__actions {
  display: flex;
  flex: 0 0 auto;
  gap: 8px;
}

@media (max-width: 767px) {
  .page-header {
    flex-direction: column;
  }

  .page-header__actions,
  .page-header__actions :deep(.el-button) {
    width: 100%;
  }
}
</style>

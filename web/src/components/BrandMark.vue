<script setup lang="ts">
withDefaults(
  defineProps<{
    compact?: boolean
    inverse?: boolean
  }>(),
  { compact: false, inverse: false },
)
</script>

<template>
  <div class="brand-mark" :class="{ 'brand-mark--inverse': inverse }">
    <svg
      class="brand-mark__symbol"
      viewBox="0 0 40 40"
      width="40"
      height="40"
      aria-hidden="true"
      focusable="false"
    >
      <rect x="2" y="2" width="36" height="36" rx="10" fill="currentColor" />
      <path d="M11 14h18v4H11zm0 8h11v4H11zm15 0h3v4h-3z" fill="var(--brand-cutout)" />
    </svg>
    <span v-if="!compact" class="brand-mark__text">
      <strong>智维云</strong>
      <small>AgentOps</small>
    </span>
  </div>
</template>

<style scoped>
.brand-mark {
  --brand-cutout: var(--color-on-primary);
  display: inline-flex;
  gap: 12px;
  align-items: center;
  color: var(--color-primary);
}

.brand-mark--inverse {
  --brand-cutout: #0f172a;
  color: #f8fafc;
}

.brand-mark__symbol {
  flex: 0 0 40px;
}

.brand-mark__text {
  display: grid;
  line-height: 1.1;
}

.brand-mark__text strong {
  font-size: 17px;
  letter-spacing: 0.04em;
}

.brand-mark__text small {
  margin-top: 4px;
  font-family: var(--font-mono);
  font-size: 11px;
  letter-spacing: 0.08em;
  opacity: 0.72;
}
</style>

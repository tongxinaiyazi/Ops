<script setup lang="ts">
import { useRouter } from 'vue-router'
import { Warning } from '@element-plus/icons-vue'

const router = useRouter()
</script>

<template>
  <main class="not-found">
    <el-icon :size="48" aria-hidden="true"><Warning /></el-icon>
    <p class="mono">404</p>
    <h1>页面不存在</h1>
    <p>你访问的页面可能已移动，或当前账号没有可见入口。</p>
    <el-button type="primary" @click="router.replace({ name: 'dashboard' })">返回工作台</el-button>
  </main>
</template>

<style scoped>
.not-found {
  display: grid;
  min-height: 100dvh;
  padding: 32px;
  color: var(--color-text-muted);
  text-align: center;
  place-content: center;
  justify-items: center;
}

.not-found .el-icon {
  color: var(--color-accent);
}

.not-found .mono {
  margin: 18px 0 0;
  color: var(--color-accent);
  font-size: 14px;
}

h1 {
  margin: 4px 0 0;
  color: var(--color-foreground);
  font-size: 32px;
}

.not-found > p:not(.mono) {
  margin: 8px 0 24px;
}
</style>

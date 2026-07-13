<script setup lang="ts">
import { computed } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { Back, Lock } from '@element-plus/icons-vue'

import EmptyState from '@/components/EmptyState.vue'
import { useSessionStore } from '@/stores/session'
import { workspaceRoleLabel, workspaceModeFor } from '@/auth/access-control'

const route = useRoute()
const router = useRouter()
const session = useSessionStore()
const roleLabel = computed(() => workspaceRoleLabel(workspaceModeFor(session.user)))
const requestedPath = computed(() => typeof route.query.from === 'string' ? route.query.from : '')
</script>

<template>
  <div class="page forbidden-page">
    <section class="surface-card forbidden-card" aria-labelledby="forbidden-title">
      <h1 id="forbidden-title" class="sr-only">无权访问此页面</h1>
      <span class="forbidden-card__icon"><el-icon :size="28" aria-hidden="true"><Lock /></el-icon></span>
      <EmptyState
        title="无权访问此页面"
        :description="`当前身份“${roleLabel}”没有访问该功能的权限。前端限制只用于改善体验，服务端仍会独立执行授权校验。`"
      >
        <el-button type="primary" :icon="Back" @click="router.replace({ name: 'dashboard' })">
          返回我的工作台
        </el-button>
      </EmptyState>
      <p v-if="requestedPath" class="requested-path mono">请求路径：{{ requestedPath }}</p>
    </section>
  </div>
</template>

<style scoped>
.forbidden-page {
  display: grid;
  min-height: calc(100dvh - var(--topbar-height) - 56px);
  place-items: center;
}

.forbidden-card {
  width: min(100%, 640px);
  padding: clamp(24px, 5vw, 48px);
  text-align: center;
}

.forbidden-card__icon {
  display: grid;
  width: 56px;
  height: 56px;
  margin: 0 auto 8px;
  color: var(--color-warning);
  background: var(--color-warning-soft);
  border-radius: var(--radius-md);
  place-items: center;
}

.requested-path {
  margin: 16px 0 0;
  color: var(--color-text-muted);
  font-size: 12px;
  overflow-wrap: anywhere;
}
</style>

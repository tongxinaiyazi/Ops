<script setup lang="ts">
import { computed, onMounted, ref, type Component } from 'vue'
import { useRouter } from 'vue-router'
import {
  Box,
  Connection,
  DataAnalysis,
  Key,
  Lock,
  Message,
  Monitor,
  MoreFilled,
  OfficeBuilding,
  Plus,
  Search,
  Tools,
  UserFilled,
  WarningFilled,
} from '@element-plus/icons-vue'

import { getErrorMessage } from '@/api/http'
import { ticketApi } from '@/api/tickets'
import type { TicketCategory } from '@/api/types'
import PageHeader from '@/components/PageHeader.vue'
import EmptyState from '@/components/EmptyState.vue'
import {
  serviceScenarios,
  type ServiceScenario,
  type ServiceScenarioKey,
} from '@/features/service-catalog/scenarios'

const router = useRouter()
const categories = ref<TicketCategory[]>([])
const loading = ref(true)
const errorMessage = ref('')
const keyword = ref('')

const icons: Record<ServiceScenarioKey, Component> = {
  'account-help': Key,
  'device-issue': Monitor,
  'network-issue': Connection,
  'software-request': Box,
  'email-collaboration': Message,
  'security-incident': WarningFilled,
  'employee-lifecycle': UserFilled,
  'business-system': OfficeBuilding,
  'access-request': Lock,
  'developer-platform': Tools,
  'data-service': DataAnalysis,
  'other-support': MoreFilled,
}

const filteredScenarios = computed(() => {
  const query = keyword.value.trim().toLocaleLowerCase('zh-CN')
  if (!query) return serviceScenarios
  return serviceScenarios.filter((scenario) =>
    `${scenario.title} ${scenario.summary}`.toLocaleLowerCase('zh-CN').includes(query),
  )
})

function categoryFor(scenario: ServiceScenario): TicketCategory | undefined {
  return categories.value.find((category) => category.code === scenario.categoryCode)
}

function durationLabel(minutes: number | undefined): string {
  if (!minutes) return '按分类 SLA 跟进'
  if (minutes < 60) return `目标 ${String(minutes)} 分钟`
  if (minutes < 1440) return `目标 ${String(Math.round(minutes / 60))} 小时`
  return `目标 ${String(Math.round(minutes / 1440))} 天`
}

async function load(): Promise<void> {
  loading.value = true
  errorMessage.value = ''
  try {
    categories.value = await ticketApi.categories()
  } catch (error: unknown) {
    errorMessage.value = getErrorMessage(error)
  } finally {
    loading.value = false
  }
}

async function chooseScenario(scenario: ServiceScenario): Promise<void> {
  const category = categoryFor(scenario)
  await router.push({
    name: 'ticket-create',
    query: {
      scenario: scenario.key,
      category: category?.id ?? scenario.categoryCode,
    },
  })
}

onMounted(load)
</script>

<template>
  <div class="page page-stack">
    <PageHeader title="企业 IT 服务目录" description="选择标准服务场景，系统会预填必要信息并按分类 SLA 交由服务团队处理。">
      <template #actions>
        <el-button :icon="Plus" @click="router.push({ name: 'ticket-create' })">直接新建工单</el-button>
      </template>
    </PageHeader>

    <el-alert
      title="服务目录不会收集密码、Token 或 MFA 验证码"
      description="只填写定位问题所需的最少信息；提交后仍可在工单时间线中补充经过脱敏的上下文。"
      type="info"
      show-icon
      :closable="false"
    />

    <section class="catalog-toolbar surface-card" aria-label="搜索服务场景">
      <el-input
        v-model="keyword"
        clearable
        aria-label="搜索服务目录"
        placeholder="搜索账号、设备、网络或软件服务"
        :prefix-icon="Search"
      />
      <span>共 {{ filteredScenarios.length }} 个标准场景</span>
    </section>

    <div v-if="errorMessage" class="error-panel" role="alert">
      <span>{{ errorMessage }}</span>
      <el-button @click="load">重新加载分类</el-button>
    </div>

    <div v-if="loading" class="catalog-grid" aria-label="正在加载服务目录">
      <el-skeleton v-for="index in 5" :key="index" class="surface-card catalog-skeleton" animated />
    </div>

    <section v-else-if="filteredScenarios.length > 0" class="catalog-grid" aria-label="标准服务场景">
      <article v-for="scenario in filteredScenarios" :key="scenario.key" class="service-card surface-card">
        <div class="service-card__heading">
          <span class="service-card__icon"><el-icon :size="22" aria-hidden="true"><component :is="icons[scenario.key]" /></el-icon></span>
          <span class="service-card__sla">{{ durationLabel(categoryFor(scenario)?.targetMinutes) }}</span>
        </div>
        <h2>{{ scenario.title }}</h2>
        <p>{{ categoryFor(scenario)?.description || scenario.summary }}</p>
        <small>{{ scenario.guidance }}</small>
        <el-button type="primary" plain @click="chooseScenario(scenario)">
          使用此模板
        </el-button>
      </article>
    </section>

    <EmptyState v-else title="没有匹配的服务场景" description="尝试搜索账号、网络、设备或软件，也可以直接新建工单。">
      <el-button type="primary" @click="router.push({ name: 'ticket-create' })">直接新建工单</el-button>
    </EmptyState>
  </div>
</template>

<style scoped>
.catalog-toolbar {
  display: flex;
  min-height: 72px;
  padding: 14px 16px;
  gap: 16px;
  align-items: center;
}

.catalog-toolbar :deep(.el-input) {
  max-width: 520px;
}

.catalog-toolbar > span {
  margin-left: auto;
  color: var(--color-text-muted);
  font-size: 12px;
}

.catalog-grid {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 16px;
}

.catalog-skeleton {
  min-height: 240px;
  padding: 20px;
}

.service-card {
  display: flex;
  min-height: 280px;
  padding: 20px;
  flex-direction: column;
}

.service-card__heading {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.service-card__icon {
  display: grid;
  width: 44px;
  height: 44px;
  color: var(--color-accent);
  background: var(--color-info-soft);
  border-radius: 10px;
  place-items: center;
}

.service-card__sla {
  color: var(--color-success);
  font-size: 12px;
  font-weight: 600;
}

.service-card h2 {
  margin: 18px 0 8px;
  font-size: 18px;
}

.service-card p {
  margin: 0;
  color: var(--color-secondary);
}

.service-card small {
  margin: 12px 0 20px;
  color: var(--color-text-muted);
  line-height: 1.5;
}

.service-card :deep(.el-button) {
  width: 100%;
  min-height: 44px;
  margin-top: auto;
}

@media (max-width: 1023px) {
  .catalog-grid { grid-template-columns: repeat(2, minmax(0, 1fr)); }
}

@media (max-width: 639px) {
  .catalog-toolbar { align-items: stretch; flex-direction: column; }
  .catalog-toolbar :deep(.el-input) { max-width: none; }
  .catalog-toolbar > span { margin-left: 0; }
  .catalog-grid { grid-template-columns: 1fr; }
  .service-card { min-height: 260px; }
}
</style>

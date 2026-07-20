<script setup lang="ts">
import { computed, onMounted, ref, type Component } from 'vue'
import { useRouter } from 'vue-router'
import {
  Box,
  Collection,
  Key,
  Monitor,
  OfficeBuilding,
  Plus,
  Search,
  Tickets,
  UserFilled,
} from '@element-plus/icons-vue'

import { getErrorMessage } from '@/api/http'
import { serviceCatalogApi } from '@/api/service-requests'
import type { ServiceCatalogItem } from '@/api/types'
import {
  canCreateServiceRequest,
  canCreateTicket,
  canReadOwnServiceRequests,
} from '@/auth/access-control'
import EmptyState from '@/components/EmptyState.vue'
import PageHeader from '@/components/PageHeader.vue'
import { useSessionStore } from '@/stores/session'

const router = useRouter()
const session = useSessionStore()
const items = ref<ServiceCatalogItem[]>([])
const loading = ref(true)
const errorMessage = ref('')
const keyword = ref('')
const category = ref('')

const canCreate = computed(() => canCreateServiceRequest(session.user))
const canReadRequests = computed(() => canReadOwnServiceRequests(session.user))
const canCreateIncident = computed(() => canCreateTicket(session.user))
const categories = computed(() => [...new Set(items.value.map((item) => item.category))].sort((left, right) => left.localeCompare(right, 'zh-CN')))
const filteredItems = computed(() => {
  const query = keyword.value.trim().toLocaleLowerCase('zh-CN')
  return items.value.filter((item) => {
    const matchesCategory = !category.value || item.category === category.value
    const matchesKeyword = !query || `${item.name} ${item.description} ${item.code}`.toLocaleLowerCase('zh-CN').includes(query)
    return item.enabled && matchesCategory && matchesKeyword
  })
})

function iconFor(item: ServiceCatalogItem): Component {
  const identifier = `${item.code} ${item.category}`.toUpperCase()
  if (identifier.includes('ACCESS') || identifier.includes('PERMISSION')) return Key
  if (identifier.includes('DEVICE') || identifier.includes('HARDWARE')) return Monitor
  if (identifier.includes('ONBOARD') || identifier.includes('EMPLOYEE')) return UserFilled
  if (identifier.includes('SOFTWARE') || identifier.includes('LICENSE')) return Box
  if (identifier.includes('BUSINESS')) return OfficeBuilding
  return Collection
}

function durationLabel(hours: number): string {
  if (hours <= 0) return '按服务级别跟进'
  if (hours < 24) return `目标 ${String(hours)} 小时`
  const days = Math.ceil(hours / 24)
  return `目标 ${String(days)} 天`
}

async function load(): Promise<void> {
  loading.value = true
  errorMessage.value = ''
  try {
    items.value = await serviceCatalogApi.list()
  } catch (error: unknown) {
    errorMessage.value = getErrorMessage(error)
  } finally {
    loading.value = false
  }
}

async function createRequest(item: ServiceCatalogItem): Promise<void> {
  await router.push({ name: 'service-request-create', params: { catalogItemId: item.id } })
}

onMounted(load)
</script>

<template>
  <div class="page page-stack">
    <PageHeader title="企业 IT 服务目录" description="从标准服务中发起可审批、可追踪的申请；故障与安全事件仍应直接提交工单。">
      <template #actions>
        <el-button v-if="canReadRequests" :icon="Tickets" @click="router.push({ name: 'service-requests' })">我的申请</el-button>
        <el-button v-if="canCreateIncident" :icon="Plus" @click="router.push({ name: 'ticket-create' })">报告故障</el-button>
      </template>
    </PageHeader>

    <el-alert
      title="服务申请与故障工单各有职责"
      description="软件许可、权限、设备与入职准备使用服务申请；系统无法使用、网络中断或安全事件请直接报告故障。请勿填写密码、Token 或 MFA 验证码。"
      type="info"
      show-icon
      :closable="false"
    />

    <section class="catalog-toolbar surface-card" aria-label="筛选服务目录">
      <el-input
        v-model="keyword"
        clearable
        aria-label="搜索服务目录"
        placeholder="搜索许可、权限、设备或入职服务"
        :prefix-icon="Search"
      />
      <el-select v-model="category" clearable aria-label="按服务类别筛选" placeholder="全部类别">
        <el-option v-for="option in categories" :key="option" :label="option" :value="option" />
      </el-select>
      <span>共 {{ filteredItems.length }} 项可用服务</span>
    </section>

    <div v-if="errorMessage" class="error-panel" role="alert">
      <span>{{ errorMessage }}</span>
      <el-button @click="load">重新加载</el-button>
    </div>

    <div v-if="loading" class="catalog-grid" aria-label="正在加载服务目录">
      <div v-for="index in 4" :key="index" class="surface-card catalog-skeleton">
        <el-skeleton :rows="5" animated />
      </div>
    </div>

    <section v-else-if="filteredItems.length > 0" class="catalog-grid" aria-label="标准服务项">
      <article v-for="item in filteredItems" :key="item.id" class="service-card surface-card">
        <div class="service-card__heading">
          <span class="service-card__icon"><el-icon :size="22" aria-hidden="true"><component :is="iconFor(item)" /></el-icon></span>
          <span class="service-card__sla">{{ durationLabel(item.targetHours) }}</span>
        </div>
        <div class="service-card__labels">
          <el-tag size="small" effect="plain">{{ item.category }}</el-tag>
          <el-tag v-if="item.approvalRequired" size="small" type="warning" effect="plain">需人工审批</el-tag>
          <el-tag v-else size="small" type="success" effect="plain">无需审批</el-tag>
        </div>
        <h2>{{ item.name }}</h2>
        <p>{{ item.description }}</p>
        <small>服务编码 <span class="mono">{{ item.code }}</span></small>
        <el-button v-if="canCreate" type="primary" plain @click="createRequest(item)">发起申请</el-button>
        <el-button v-else disabled>当前身份仅可查看</el-button>
      </article>
    </section>

    <EmptyState v-else title="没有匹配的标准服务" description="调整关键词或类别；如果正在发生故障，请直接提交工单。">
      <el-button v-if="canCreateIncident" type="primary" @click="router.push({ name: 'ticket-create' })">报告故障</el-button>
    </EmptyState>
  </div>
</template>

<style scoped>
.catalog-toolbar {
  display: grid;
  grid-template-columns: minmax(260px, 1fr) minmax(180px, 260px) auto;
  min-height: 72px;
  padding: 14px 16px;
  gap: 12px;
  align-items: center;
}

.catalog-toolbar > span {
  color: var(--color-text-muted);
  font-size: 12px;
  text-align: right;
}

.catalog-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 16px;
}

.catalog-skeleton {
  min-height: 260px;
  padding: 24px;
}

.service-card {
  display: flex;
  min-height: 310px;
  padding: 24px;
  flex-direction: column;
}

.service-card__heading,
.service-card__labels {
  display: flex;
  gap: 8px;
  align-items: center;
  justify-content: space-between;
}

.service-card__labels {
  margin-top: 18px;
  justify-content: flex-start;
  flex-wrap: wrap;
}

.service-card__icon {
  display: grid;
  width: 48px;
  height: 48px;
  color: var(--color-accent);
  background: var(--color-info-soft);
  border: 1px solid color-mix(in srgb, var(--color-accent) 20%, var(--color-border));
  border-radius: 12px;
  place-items: center;
}

.service-card__sla {
  color: var(--color-success);
  font-size: 12px;
  font-weight: 600;
}

.service-card h2 {
  margin: 16px 0 8px;
  font-size: 20px;
  line-height: 1.35;
}

.service-card p {
  margin: 0;
  color: var(--color-secondary);
  line-height: 1.7;
}

.service-card small {
  margin: 14px 0 20px;
  color: var(--color-text-muted);
}

.service-card :deep(.el-button) {
  width: 100%;
  min-height: 44px;
  margin-top: auto;
  margin-left: 0;
}

@media (max-width: 899px) {
  .catalog-toolbar { grid-template-columns: 1fr 220px; }
  .catalog-toolbar > span { grid-column: 1 / -1; text-align: left; }
}

@media (max-width: 699px) {
  .catalog-toolbar,
  .catalog-grid { grid-template-columns: 1fr; }
  .catalog-toolbar > span { grid-column: auto; }
  .service-card { min-height: 290px; padding: 20px; }
}
</style>

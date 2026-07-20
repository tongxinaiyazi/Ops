<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { Refresh, Search, UserFilled } from '@element-plus/icons-vue'

import { getErrorMessage } from '@/api/http'
import type { UserDirectoryItem, UserStatus } from '@/api/types'
import { userApi, type UserDirectoryQuery } from '@/api/users'
import EmptyState from '@/components/EmptyState.vue'
import PageHeader from '@/components/PageHeader.vue'
import StatusBadge from '@/components/StatusBadge.vue'
import { formatDateTime } from '@/utils/format'

const users = ref<UserDirectoryItem[]>([])
const loading = ref(true)
const errorMessage = ref('')
const keyword = ref('')
const status = ref<UserStatus | ''>('')
const role = ref('')
const page = ref(1)
const pageSize = ref(12)
const total = ref(0)

function roleLabel(value: string): string {
  const labels: Record<string, string> = {
    ADMIN: '系统管理员',
    LEAD_ENGINEER: '首席服务台工程师',
    ENGINEER: '服务台工程师',
    EMPLOYEE: '企业员工',
  }
  return labels[value] ?? value
}

async function load(): Promise<void> {
  loading.value = true
  errorMessage.value = ''
  const query: UserDirectoryQuery = { page: page.value - 1, size: pageSize.value }
  if (keyword.value.trim()) query.keyword = keyword.value.trim()
  if (status.value) query.status = status.value
  if (role.value) query.role = role.value

  try {
    const result = await userApi.directory(query)
    users.value = result.items
    total.value = result.total
  } catch (error: unknown) {
    errorMessage.value = getErrorMessage(error)
  } finally {
    loading.value = false
  }
}

function search(): void {
  page.value = 1
  void load()
}

function changePage(nextPage: number): void {
  page.value = nextPage
  void load()
}

onMounted(load)
</script>

<template>
  <div class="page page-stack">
    <PageHeader title="用户与权限" description="从全组织视角核对账号状态、部门、角色与服务权限；实际授权仍由后端 RBAC 决定。">
      <template #actions>
        <el-button :icon="Refresh" :loading="loading" @click="load">刷新目录</el-button>
      </template>
    </PageHeader>

    <section class="directory-summary surface-card" aria-label="用户目录摘要">
      <span><el-icon aria-hidden="true"><UserFilled /></el-icon></span>
      <div><strong>全组织身份目录</strong><p>当前筛选共 {{ total }} 个账号，页面不展示密码、会话凭证或其他敏感认证信息。</p></div>
    </section>

    <section class="surface-card" aria-label="用户筛选和结果">
      <form class="filter-bar" @submit.prevent="search">
        <el-input
          v-model="keyword"
          class="filter-bar__grow"
          clearable
          aria-label="搜索用户"
          placeholder="搜索用户名、姓名或邮箱"
          :prefix-icon="Search"
          @clear="search"
        />
        <el-select v-model="role" clearable aria-label="按角色筛选用户" placeholder="全部角色">
          <el-option label="系统管理员" value="ADMIN" />
          <el-option label="首席服务台工程师" value="LEAD_ENGINEER" />
          <el-option label="服务台工程师" value="ENGINEER" />
          <el-option label="企业员工" value="EMPLOYEE" />
        </el-select>
        <el-select v-model="status" clearable aria-label="按状态筛选用户" placeholder="全部状态">
          <el-option label="正常" value="ACTIVE" />
          <el-option label="已锁定" value="LOCKED" />
          <el-option label="已停用" value="DISABLED" />
        </el-select>
        <el-button native-type="submit" :icon="Search">查询</el-button>
      </form>

      <div v-if="errorMessage" class="error-panel directory-error" role="alert">
        <span>{{ errorMessage }}</span>
        <el-button @click="load">重试</el-button>
      </div>

      <div v-if="loading" class="loading-region" aria-label="正在加载用户目录"><el-skeleton :rows="8" animated /></div>

      <template v-else-if="users.length > 0">
        <el-table class="desktop-user-table" :data="users" row-key="id">
          <el-table-column label="用户" min-width="220">
            <template #default="scope">
              <div class="user-cell"><strong>{{ scope.row.displayName }}</strong><span>@{{ scope.row.username }} · {{ scope.row.email }}</span></div>
            </template>
          </el-table-column>
          <el-table-column label="状态" width="104"><template #default="scope"><StatusBadge :status="scope.row.status" /></template></el-table-column>
          <el-table-column label="角色" min-width="150">
            <template #default="scope"><el-tag v-for="item in scope.row.roles" :key="item" size="small" effect="plain">{{ roleLabel(item) }}</el-tag></template>
          </el-table-column>
          <el-table-column label="部门" min-width="160" prop="departmentName" />
          <el-table-column label="权限" min-width="200">
            <template #default="scope">
              <el-tooltip :content="scope.row.permissions.join('、') || '无显式权限'" placement="top">
                <span class="permission-count">{{ scope.row.permissions.length }} 项权限</span>
              </el-tooltip>
            </template>
          </el-table-column>
          <el-table-column label="最近登录" min-width="172"><template #default="scope"><span class="table-number">{{ formatDateTime(scope.row.lastLoginAt) }}</span></template></el-table-column>
          <el-table-column label="创建时间" min-width="172"><template #default="scope"><span class="table-number">{{ formatDateTime(scope.row.createdAt) }}</span></template></el-table-column>
        </el-table>

        <div class="mobile-user-list">
          <article v-for="item in users" :key="item.id" class="user-card">
            <header><div><h2>{{ item.displayName }}</h2><span>@{{ item.username }}</span></div><StatusBadge :status="item.status" /></header>
            <p>{{ item.email }}</p>
            <dl>
              <div><dt>部门</dt><dd>{{ item.departmentName }}</dd></div>
              <div><dt>角色</dt><dd>{{ item.roles.map(roleLabel).join('、') }}</dd></div>
              <div><dt>权限</dt><dd>{{ item.permissions.length }} 项</dd></div>
              <div><dt>最近登录</dt><dd>{{ formatDateTime(item.lastLoginAt) }}</dd></div>
            </dl>
          </article>
        </div>

        <div class="table-footer">
          <span>共 {{ total }} 个账号</span>
          <el-pagination background layout="prev, pager, next" :current-page="page" :page-size="pageSize" :total="total" @current-change="changePage" />
        </div>
      </template>

      <EmptyState v-else title="没有匹配的用户" description="调整关键词、角色或账号状态后重试。" />
    </section>
  </div>
</template>

<style scoped>
.directory-summary {
  display: flex;
  padding: 16px;
  gap: 12px;
  align-items: center;
}

.directory-summary > span {
  display: grid;
  width: 44px;
  height: 44px;
  flex: 0 0 auto;
  color: var(--color-accent);
  background: var(--color-info-soft);
  border-radius: 10px;
  place-items: center;
}

.directory-summary p { margin: 2px 0 0; color: var(--color-text-muted); font-size: 12px; }
.directory-error { margin: 0 16px 16px; }
.user-cell { display: grid; }
.user-cell span { color: var(--color-text-muted); font-size: 12px; overflow-wrap: anywhere; }
.desktop-user-table :deep(.el-tag + .el-tag) { margin-left: 4px; }
.permission-count { color: var(--color-accent); cursor: help; font-size: 13px; text-decoration: underline dotted; text-underline-offset: 3px; }
.mobile-user-list { display: none; }
.table-footer { gap: 16px; align-items: center; }
.table-footer > span { margin-right: auto; color: var(--color-text-muted); font-size: 12px; }

@media (max-width: 767px) {
  .desktop-user-table { display: none; }
  .mobile-user-list { display: grid; padding: 0 12px 12px; gap: 12px; }
  .user-card { padding: 16px; border: 1px solid var(--color-border); border-radius: var(--radius-md); }
  .user-card header { display: flex; gap: 12px; align-items: flex-start; justify-content: space-between; }
  .user-card h2 { margin: 0; font-size: 17px; }
  .user-card header span { color: var(--color-text-muted); font-size: 12px; }
  .user-card > p { margin: 10px 0; color: var(--color-secondary); overflow-wrap: anywhere; }
  .user-card dl { display: grid; margin: 0; gap: 6px; }
  .user-card dl div { display: grid; grid-template-columns: 72px minmax(0, 1fr); gap: 8px; }
  .user-card dt { color: var(--color-text-muted); }
  .user-card dd { margin: 0; overflow-wrap: anywhere; }
  .table-footer { flex-direction: column; }
  .table-footer > span { margin: 0; }
}
</style>

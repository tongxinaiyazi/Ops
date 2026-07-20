<script setup lang="ts">
import { computed, type Component } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import {
  ChatDotRound,
  Collection,
  DataAnalysis,
  Document,
  Expand,
  Fold,
  Headset,
  HomeFilled,
  List,
  Moon,
  OfficeBuilding,
  Plus,
  Setting,
  Sunny,
  SwitchButton,
  Tickets,
  User,
  UserFilled,
} from '@element-plus/icons-vue'

import {
  canAccess,
  type AccessRequirement,
  type WorkspaceMode,
  workspaceModeFor,
  workspaceRoleLabel,
  workspaceScopeLabel,
} from '@/auth/access-control'
import BrandMark from '@/components/BrandMark.vue'
import { useSessionStore } from '@/stores/session'
import { useUiStore } from '@/stores/ui'

interface NavigationItem {
  path: string
  label: string | Record<WorkspaceMode, string>
  icon: Component
  access?: AccessRequirement
  workspaces?: readonly WorkspaceMode[]
}

const route = useRoute()
const router = useRouter()
const session = useSessionStore()
const ui = useUiStore()

const workspaceMode = computed(() => workspaceModeFor(session.user))
const roleLabel = computed(() => workspaceRoleLabel(workspaceMode.value))
const scopeLabel = computed(() => workspaceScopeLabel(session.user))

const baseNavigationGroups: { label: string; items: NavigationItem[] }[] = [
  {
    label: '服务运营',
    items: [
      {
        path: '/dashboard',
        label: {
          EMPLOYEE: '我的服务',
          APPROVER: '我的服务概览',
          ENGINEER: '工程师工作台',
          LEAD_ENGINEER: '首席工程师工作台',
          ADMIN: '运营总览',
        },
        icon: HomeFilled,
      },
      {
        path: '/tickets',
        label: {
          EMPLOYEE: '我的工单',
          APPROVER: '我的工单',
          ENGINEER: '部门工单队列',
          LEAD_ENGINEER: '全组织工单队列',
          ADMIN: '全局工单',
        },
        icon: Tickets,
        access: { anyPermissions: ['TICKET_READ_OWN', 'TICKET_READ_DEPARTMENT', 'TICKET_MANAGE', 'TICKET_MANAGE_ALL'] },
      },
      {
        path: '/services',
        label: '服务目录',
        icon: Collection,
        access: {
          anyPermissions: [
            'SERVICE_REQUEST_CREATE',
            'SERVICE_REQUEST_READ_OWN',
            'SERVICE_REQUEST_APPROVE',
            'SERVICE_REQUEST_FULFILL',
            'SERVICE_REQUEST_FULFILL_ALL',
          ],
        },
      },
      {
        path: '/requests',
        label: {
          EMPLOYEE: '我的申请',
          APPROVER: '申请审批',
          ENGINEER: '服务履约',
          LEAD_ENGINEER: '全组织履约',
          ADMIN: '服务申请治理',
        },
        icon: List,
        access: {
          anyPermissions: [
            'SERVICE_REQUEST_CREATE',
            'SERVICE_REQUEST_READ_OWN',
            'SERVICE_REQUEST_APPROVE',
            'SERVICE_REQUEST_FULFILL',
            'SERVICE_REQUEST_FULFILL_ALL',
          ],
        },
      },
      {
        path: '/tickets/new',
        label: '新建工单',
        icon: Plus,
        workspaces: ['EMPLOYEE', 'APPROVER', 'ADMIN'],
        access: { anyPermissions: ['TICKET_CREATE'] },
      },
    ],
  },
  {
    label: '智能协作',
    items: [
      {
        path: '/knowledge',
        label: { EMPLOYEE: '知识中心', APPROVER: '知识中心', ENGINEER: '知识运营', LEAD_ENGINEER: '知识运营', ADMIN: '知识治理' },
        icon: Document,
        access: { anyPermissions: ['KNOWLEDGE_READ', 'KNOWLEDGE_MANAGE'] },
      },
      {
        path: '/agent',
        label: {
          EMPLOYEE: 'Agent 自助助手',
          APPROVER: '审批 Copilot',
          ENGINEER: '工程师 Copilot',
          LEAD_ENGINEER: '首席工程师 Copilot',
          ADMIN: 'Agent 治理助手',
        },
        icon: ChatDotRound,
        access: { anyPermissions: ['AGENT_USE'] },
      },
    ],
  },
  {
    label: '管理与治理',
    items: [
      {
        path: '/admin/users',
        label: '用户与权限',
        icon: UserFilled,
        workspaces: ['ADMIN'],
        access: { anyRoles: ['ADMIN'], anyPermissions: ['SYSTEM_ADMIN'] },
      },
      {
        path: '/audit',
        label: '审计日志',
        icon: DataAnalysis,
        workspaces: ['ADMIN'],
        access: { anyPermissions: ['AUDIT_READ'] },
      },
    ],
  },
]

const navigationGroups = computed(() => baseNavigationGroups
  .map((group) => ({
    label: group.label,
    items: group.items
      .filter((item) => (!item.workspaces || item.workspaces.includes(workspaceMode.value)) && canAccess(session.user, item.access))
      .map((item) => ({
        ...item,
        label: typeof item.label === 'string' ? item.label : item.label[workspaceMode.value],
      })),
  }))
  .filter((group) => group.items.length > 0))

const supportContent = computed(() => {
  const content: Record<WorkspaceMode, { title: string; description: string; icon: Component }> = {
    EMPLOYEE: { title: '需要人工协助？', description: '从服务目录提交标准化请求', icon: Headset },
    APPROVER: { title: '审批职责', description: '审批本部门待处理服务申请', icon: OfficeBuilding },
    ENGINEER: { title: '部门服务范围', description: '优先处理未分配与 SLA 风险工单', icon: OfficeBuilding },
    LEAD_ENGINEER: { title: '全组织服务范围', description: '统筹跨部门积压与 SLA 风险工单', icon: OfficeBuilding },
    ADMIN: { title: '治理视角', description: '关注全局权限、审计与运行质量', icon: Setting },
  }
  return content[workspaceMode.value]
})

const activePath = computed(() => {
  if (route.path.startsWith('/requests/')) return '/requests'
  if (route.path.startsWith('/tickets/new')) return '/tickets/new'
  if (route.path.startsWith('/tickets/')) return '/tickets'
  return route.path
})

async function navigate(path: string): Promise<void> {
  ui.mobileNavigationOpen = false
  if (route.path !== path) await router.push(path)
}

async function logout(): Promise<void> {
  await session.logout()
  await router.replace({ name: 'login' })
}
</script>

<template>
  <a class="skip-link" href="#main-content">跳到主要内容</a>
  <div class="app-shell">
    <aside class="sidebar" aria-label="主导航">
      <div class="sidebar__brand">
        <BrandMark inverse />
      </div>
      <nav class="sidebar__nav">
        <section v-for="group in navigationGroups" :key="group.label" class="nav-group">
          <h2>{{ group.label }}</h2>
          <button
            v-for="item in group.items"
            :key="item.path"
            class="nav-item"
            :class="{ 'nav-item--active': activePath === item.path }"
            :aria-current="activePath === item.path ? 'page' : undefined"
            type="button"
            @click="navigate(item.path)"
          >
            <el-icon :size="18" aria-hidden="true"><component :is="item.icon" /></el-icon>
            <span>{{ item.label }}</span>
          </button>
        </section>
      </nav>
      <div class="sidebar__support">
        <el-icon :size="18" aria-hidden="true"><component :is="supportContent.icon" /></el-icon>
        <div>
          <strong>{{ supportContent.title }}</strong>
          <span>{{ supportContent.description }}</span>
        </div>
      </div>
    </aside>

    <div class="workspace">
      <header class="topbar">
        <el-button
          class="mobile-menu-button"
          text
          :icon="Expand"
          aria-label="打开主导航"
          @click="ui.mobileNavigationOpen = true"
        />
        <div class="topbar__context">
          <span>企业 IT 服务台</span>
          <strong>{{ route.meta.title }}</strong>
        </div>
        <div class="topbar__actions">
          <div class="workspace-identity" :aria-label="`当前身份：${roleLabel}，数据范围：${scopeLabel}`">
            <el-tag size="small" effect="plain">{{ roleLabel }}</el-tag>
            <span>{{ scopeLabel }}</span>
          </div>
          <el-button
            circle
            text
            :icon="ui.isDark ? Sunny : Moon"
            :aria-label="ui.isDark ? '切换到浅色模式' : '切换到深色模式'"
            @click="ui.toggleColorMode"
          />
          <el-dropdown trigger="click">
            <button class="user-menu" type="button" aria-label="打开用户菜单">
              <span class="user-menu__avatar" aria-hidden="true">
                <el-icon><User /></el-icon>
              </span>
              <span class="user-menu__text">
                <strong>{{ session.user?.displayName }}</strong>
                <small>{{ session.user?.departmentName }}</small>
              </span>
              <el-icon aria-hidden="true"><Fold /></el-icon>
            </button>
            <template #dropdown>
              <el-dropdown-menu>
                <el-dropdown-item :icon="SwitchButton" @click="logout">退出登录</el-dropdown-item>
              </el-dropdown-menu>
            </template>
          </el-dropdown>
        </div>
      </header>

      <main id="main-content" class="workspace__main" tabindex="-1">
        <RouterView />
      </main>
    </div>
  </div>

  <el-drawer
    v-model="ui.mobileNavigationOpen"
    class="mobile-drawer"
    direction="ltr"
    size="280px"
    :show-close="false"
    aria-label="移动端主导航"
  >
    <template #header>
      <div class="mobile-drawer__header">
        <BrandMark />
        <span>{{ roleLabel }} · {{ scopeLabel }}</span>
      </div>
    </template>
    <nav class="mobile-nav" aria-label="移动端主导航">
      <section v-for="group in navigationGroups" :key="group.label" class="nav-group">
        <h2>{{ group.label }}</h2>
        <button
          v-for="item in group.items"
          :key="item.path"
          class="nav-item nav-item--mobile"
          :class="{ 'nav-item--active': activePath === item.path }"
          :aria-current="activePath === item.path ? 'page' : undefined"
          type="button"
          @click="navigate(item.path)"
        >
          <el-icon :size="18" aria-hidden="true"><component :is="item.icon" /></el-icon>
          <span>{{ item.label }}</span>
        </button>
      </section>
    </nav>
  </el-drawer>
</template>

<style scoped>
.app-shell {
  display: grid;
  grid-template-columns: var(--sidebar-width) minmax(0, 1fr);
  min-height: 100dvh;
}

.sidebar {
  position: fixed;
  inset: 0 auto 0 0;
  z-index: 20;
  display: flex;
  width: var(--sidebar-width);
  height: 100dvh;
  overflow-y: auto;
  color: #cbd5e1;
  background: #0f172a;
  border-right: 1px solid #1e293b;
  flex-direction: column;
}

.sidebar__brand {
  display: flex;
  min-height: var(--topbar-height);
  padding: 12px 20px;
  align-items: center;
  border-bottom: 1px solid #1e293b;
}

.sidebar__nav {
  padding: 16px 12px;
  flex: 1;
}

.nav-group + .nav-group {
  margin-top: 24px;
}

.nav-group h2 {
  margin: 0 10px 8px;
  color: #94a3b8;
  font-size: 11px;
  font-weight: 600;
  letter-spacing: 0.1em;
  text-transform: uppercase;
}

.nav-item {
  display: flex;
  width: 100%;
  min-height: 44px;
  padding: 10px 12px;
  gap: 10px;
  align-items: center;
  color: #cbd5e1;
  text-align: left;
  background: transparent;
  border: 0;
  border-radius: 8px;
  cursor: pointer;
  transition:
    color var(--motion-fast) ease,
    background var(--motion-fast) ease;
}

.nav-item:hover {
  color: #ffffff;
  background: #1e293b;
}

.nav-item--active {
  color: #ffffff;
  font-weight: 600;
  background: #075985;
}

.nav-item--active:hover {
  background: #0369a1;
}

.sidebar__support {
  display: flex;
  gap: 10px;
  padding: 16px;
  margin: 12px;
  color: #cbd5e1;
  background: #1e293b;
  border: 1px solid #334155;
  border-radius: 10px;
  align-items: flex-start;
}

.sidebar__support div {
  display: grid;
}

.sidebar__support strong {
  color: #f8fafc;
  font-size: 13px;
}

.sidebar__support span {
  margin-top: 3px;
  color: #94a3b8;
  font-size: 11px;
  line-height: 1.45;
}

.workspace {
  grid-column: 2;
  min-width: 0;
}

.topbar {
  position: sticky;
  top: 0;
  z-index: 15;
  display: flex;
  height: var(--topbar-height);
  padding: 0 24px;
  align-items: center;
  justify-content: space-between;
  background: color-mix(in srgb, var(--color-surface) 94%, transparent);
  border-bottom: 1px solid var(--color-border);
  backdrop-filter: blur(10px);
}

.topbar__context {
  display: grid;
}

.topbar__context span {
  color: var(--color-text-muted);
  font-size: 11px;
}

.topbar__context strong {
  font-size: 15px;
}

.topbar__actions {
  display: flex;
  gap: 8px;
  align-items: center;
}

.workspace-identity {
  display: flex;
  min-height: 44px;
  padding: 4px 10px;
  gap: 8px;
  align-items: center;
  color: var(--color-text-muted);
  font-size: 12px;
  background: var(--color-surface-muted);
  border: 1px solid var(--color-border);
  border-radius: 8px;
}

.workspace-identity :deep(.el-tag) {
  color: var(--color-accent);
  border-color: color-mix(in srgb, var(--color-accent) 36%, var(--color-border));
}

.topbar__actions > :deep(.el-button) {
  width: 44px;
  height: 44px;
}

.mobile-menu-button {
  display: none;
  width: 44px;
  height: 44px;
}

.user-menu {
  display: flex;
  min-height: 48px;
  padding: 4px 8px;
  gap: 9px;
  align-items: center;
  color: var(--color-foreground);
  background: transparent;
  border: 0;
  border-radius: 8px;
  cursor: pointer;
}

.user-menu:hover {
  background: var(--color-surface-muted);
}

.user-menu__avatar {
  display: grid;
  width: 34px;
  height: 34px;
  color: #ffffff;
  background: #0369a1;
  border-radius: 8px;
  place-items: center;
}

.user-menu__text {
  display: grid;
  min-width: 96px;
  text-align: left;
}

.user-menu__text strong {
  font-size: 13px;
}

.user-menu__text small {
  max-width: 140px;
  overflow: hidden;
  color: var(--color-text-muted);
  font-size: 11px;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.workspace__main {
  min-width: 0;
  padding: 28px;
}

.workspace__main:focus {
  outline: none !important;
}

.mobile-nav .nav-item {
  color: var(--color-secondary);
}

.mobile-nav .nav-item:hover {
  color: var(--color-foreground);
  background: var(--color-surface-muted);
}

.mobile-nav .nav-item--active {
  color: #ffffff;
  background: #0369a1;
}

.mobile-drawer__header {
  display: grid;
  gap: 8px;
}

.mobile-drawer__header > span {
  color: var(--color-text-muted);
  font-size: 12px;
}

@media (max-width: 1023px) {
  .app-shell {
    display: block;
  }

  .sidebar {
    display: none;
  }

  .workspace {
    min-width: 0;
  }

  .mobile-menu-button {
    display: inline-flex;
  }

  .topbar__context {
    margin-right: auto;
    margin-left: 4px;
  }
}

@media (max-width: 767px) {
  .topbar {
    padding: 0 12px;
  }

  .topbar__context span,
  .workspace-identity span,
  .user-menu__text,
  .user-menu > .el-icon {
    display: none;
  }

  .workspace-identity {
    padding: 4px 6px;
    border: 0;
    background: transparent;
  }

  .workspace__main {
    padding: 20px 16px 32px;
  }
}
</style>

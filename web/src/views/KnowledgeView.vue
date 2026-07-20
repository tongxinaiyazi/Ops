<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus'
import { DocumentAdd, Refresh, Search } from '@element-plus/icons-vue'

import { getErrorMessage } from '@/api/http'
import { knowledgeApi, type KnowledgeQuery } from '@/api/knowledge'
import type {
  CreateKnowledgeDocumentRequest,
  DocumentStatus,
  DocumentVisibilityInput,
  KnowledgeDocument,
} from '@/api/types'
import EmptyState from '@/components/EmptyState.vue'
import PageHeader from '@/components/PageHeader.vue'
import StatusBadge from '@/components/StatusBadge.vue'
import { useSessionStore } from '@/stores/session'
import { formatDateTime } from '@/utils/format'
import { hasPermission, workspaceModeFor } from '@/auth/access-control'

interface DocumentForm {
  title: string
  originalFilename: string
  content: string
  visibility: DocumentVisibilityInput
}

const session = useSessionStore()
const documents = ref<KnowledgeDocument[]>([])
const loading = ref(true)
const errorMessage = ref('')
const keyword = ref('')
const status = ref<DocumentStatus | ''>('')
const page = ref(1)
const pageSize = ref(10)
const total = ref(0)
const createDialogOpen = ref(false)
const creating = ref(false)
const publishingDocumentId = ref<string | null>(null)
const formRef = ref<FormInstance>()
const form = reactive<DocumentForm>({
  title: '',
  originalFilename: '',
  content: '',
  visibility: 'DEPARTMENT',
})

const canManage = computed(
  () => hasPermission(session.user, 'KNOWLEDGE_MANAGE'),
)

const workspaceMode = computed(() => workspaceModeFor(session.user))
const presentation = computed(() => {
  if (workspaceMode.value === 'ADMIN') {
    return {
      title: '知识治理中心',
      description: '从全组织视角管理可见范围、发布版本和 Milvus 索引健康。',
      context: '管理员可查看全组织知识，并治理发布与索引流程。',
    }
  }
  if (workspaceMode.value === 'LEAD_ENGINEER') {
    return {
      title: '知识运营工作台',
      description: '沉淀跨部门工单处理经验，建设可追溯、可检索的企业知识。',
      context: '全组织工单权限不会扩大知识可见范围；这里只展示本人草稿与当前身份获授权的已发布知识。',
    }
  }
  if (workspaceMode.value === 'ENGINEER') {
    return {
      title: '知识运营工作台',
      description: '把已验证的工单处理经验沉淀为可追溯、可检索的企业知识。',
      context: '工程师可维护当前权限范围内的知识草稿并提交发布索引。',
    }
  }
  return {
    title: '企业知识中心',
    description: '浏览当前身份有权访问的已发布知识，为自助排障获得可信依据。',
    context: '这里只展示服务端按本人、部门和文档可见性校验后的内容。',
  }
})

const rules: FormRules<DocumentForm> = {
  title: [
    { required: true, message: '请输入文档标题', trigger: 'blur' },
    { max: 200, message: '标题不能超过 200 个字符', trigger: 'blur' },
  ],
  originalFilename: [
    { required: true, message: '请输入来源文件名', trigger: 'blur' },
    { max: 255, message: '文件名不能超过 255 个字符', trigger: 'blur' },
  ],
  content: [
    { required: true, message: '请输入文档正文', trigger: 'blur' },
    { max: 200000, message: '正文不能超过 200,000 个字符', trigger: 'blur' },
  ],
  visibility: [{ required: true, message: '请选择可见范围', trigger: 'change' }],
}

async function load(): Promise<void> {
  loading.value = true
  errorMessage.value = ''
  const query: KnowledgeQuery = { page: page.value - 1, size: pageSize.value }
  if (keyword.value.trim()) query.keyword = keyword.value.trim()
  if (status.value) query.status = status.value

  try {
    const result = await knowledgeApi.list(query)
    documents.value = result.items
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

function openCreateDialog(): void {
  Object.assign(form, {
    title: '',
    originalFilename: '',
    content: '',
    visibility: 'DEPARTMENT' satisfies DocumentVisibilityInput,
  })
  formRef.value?.clearValidate()
  createDialogOpen.value = true
}

async function createDocument(): Promise<void> {
  const valid = await formRef.value?.validate().catch(() => false)
  if (!valid) return

  const payload: CreateKnowledgeDocumentRequest = {
    title: form.title.trim(),
    originalFilename: form.originalFilename.trim(),
    content: form.content.trim(),
    visibility: form.visibility,
  }
  creating.value = true
  try {
    await knowledgeApi.create(payload)
    createDialogOpen.value = false
    ElMessage.success('知识文档已创建为草稿')
    page.value = 1
    await load()
  } catch (error: unknown) {
    ElMessage.error(getErrorMessage(error))
  } finally {
    creating.value = false
  }
}

async function publishDocument(document: KnowledgeDocument): Promise<void> {
  try {
    await ElMessageBox.confirm(
      `发布后将创建索引任务，完成后才会进入权限感知检索。确认发布“${document.title}”？`,
      '发布知识文档',
      {
        type: 'warning',
        confirmButtonText: '创建索引任务',
        cancelButtonText: '取消',
      },
    )
  } catch {
    return
  }

  publishingDocumentId.value = document.id
  try {
    const result = await knowledgeApi.publish(document.id, document.version)
    ElMessage.success(`索引任务已提交（${result.jobId.slice(0, 8)}）`)
    await load()
  } catch (error: unknown) {
    ElMessage.error(getErrorMessage(error))
  } finally {
    publishingDocumentId.value = null
  }
}

function visibilityLabel(visibility: KnowledgeDocument['visibility']): string {
  const labels: Record<KnowledgeDocument['visibility'], string> = {
    PUBLIC: '全组织',
    DEPARTMENT: '本部门',
    PRIVATE: '仅自己',
  }
  return labels[visibility]
}

function canPublish(document: KnowledgeDocument): boolean {
  return canManage.value && (document.status === 'DRAFT' || document.status === 'REVIEWING')
}

onMounted(load)
</script>

<template>
  <div class="page page-stack">
    <PageHeader :title="presentation.title" :description="presentation.description">
      <template #actions>
        <el-button :icon="Refresh" :loading="loading" @click="load">刷新</el-button>
        <el-button v-if="canManage" type="primary" :icon="DocumentAdd" @click="openCreateDialog">
          新建文档
        </el-button>
      </template>
    </PageHeader>

    <div class="knowledge-context surface-card">
      <strong>{{ workspaceMode === 'EMPLOYEE' ? '可信知识范围' : '知识生命周期职责' }}</strong>
      <span>{{ presentation.context }}</span>
    </div>

    <section class="surface-card" aria-label="知识文档筛选和结果">
      <div class="filter-bar">
        <el-input
          v-model="keyword"
          class="filter-bar__grow"
          clearable
          aria-label="搜索知识文档"
          placeholder="搜索文档标题"
          :prefix-icon="Search"
          @keyup.enter="search"
          @clear="search"
        />
        <el-select v-model="status" aria-label="按文档状态筛选" placeholder="全部状态" clearable @change="search">
          <el-option label="草稿" value="DRAFT" />
          <el-option label="审核中" value="REVIEWING" />
          <el-option label="已发布" value="PUBLISHED" />
          <el-option label="已归档" value="ARCHIVED" />
        </el-select>
        <el-button :icon="Search" @click="search">查询</el-button>
      </div>

      <div v-if="errorMessage" class="error-panel list-error" role="alert">
        <span>{{ errorMessage }}</span>
        <el-button @click="load">重试</el-button>
      </div>

      <div v-if="loading" class="loading-region" aria-label="正在加载知识文档">
        <el-skeleton :rows="7" animated />
      </div>

      <template v-else-if="documents.length > 0">
        <el-table class="desktop-document-table" :data="documents">
          <el-table-column label="文档" min-width="300">
            <template #default="scope">
              <div class="document-title">
                <strong>{{ scope.row.title }}</strong>
                <span>{{ scope.row.categoryName }} · {{ visibilityLabel(scope.row.visibility) }}</span>
              </div>
            </template>
          </el-table-column>
          <el-table-column label="状态" width="112">
            <template #default="scope"><StatusBadge :status="scope.row.status" /></template>
          </el-table-column>
          <el-table-column label="活动版本" width="104">
            <template #default="scope"><span class="mono">{{ scope.row.activeVersion ?? '—' }}</span></template>
          </el-table-column>
          <el-table-column label="负责人" min-width="120" prop="ownerName" />
          <el-table-column label="索引时间" min-width="170">
            <template #default="scope"><span class="table-number">{{ formatDateTime(scope.row.indexedAt) }}</span></template>
          </el-table-column>
          <el-table-column label="更新时间" min-width="170">
            <template #default="scope"><span class="table-number">{{ formatDateTime(scope.row.updatedAt) }}</span></template>
          </el-table-column>
          <el-table-column v-if="canManage" label="操作" width="112" fixed="right">
            <template #default="scope">
              <el-button
                v-if="canPublish(scope.row)"
                text
                type="primary"
                :loading="publishingDocumentId === scope.row.id"
                :aria-label="`发布${scope.row.title}`"
                @click="publishDocument(scope.row)"
              >
                发布
              </el-button>
              <span v-else class="muted-text">—</span>
            </template>
          </el-table-column>
        </el-table>

        <div class="mobile-document-list">
          <article v-for="document in documents" :key="document.id" class="document-card">
            <div class="document-card__heading">
              <StatusBadge :status="document.status" />
              <span>{{ visibilityLabel(document.visibility) }}</span>
            </div>
            <h2>{{ document.title }}</h2>
            <dl>
              <div><dt>负责人</dt><dd>{{ document.ownerName }}</dd></div>
              <div><dt>活动版本</dt><dd class="mono">{{ document.activeVersion ?? '—' }}</dd></div>
              <div><dt>最近更新</dt><dd>{{ formatDateTime(document.updatedAt) }}</dd></div>
            </dl>
            <el-button
              v-if="canPublish(document)"
              type="primary"
              plain
              :loading="publishingDocumentId === document.id"
              @click="publishDocument(document)"
            >
              发布并建立索引
            </el-button>
          </article>
        </div>

        <div class="table-footer">
          <el-pagination
            background
            layout="prev, pager, next"
            :current-page="page"
            :page-size="pageSize"
            :total="total"
            @current-change="changePage"
          />
        </div>
      </template>

      <EmptyState
        v-else
        title="没有匹配的知识文档"
        description="调整筛选条件，或由知识管理员创建第一份文档。"
      >
        <el-button v-if="canManage" type="primary" @click="openCreateDialog">新建文档</el-button>
      </EmptyState>
    </section>

    <el-dialog
      v-model="createDialogOpen"
      title="新建知识文档"
      width="min(720px, 92vw)"
      destroy-on-close
      append-to-body
    >
      <p class="dialog-intro">文档将先保存为草稿，发布并完成索引后才能被 RAG 检索。</p>
      <el-form ref="formRef" :model="form" :rules="rules" label-position="top" @submit.prevent="createDocument">
        <el-form-item label="文档标题" prop="title">
          <el-input v-model="form.title" maxlength="200" show-word-limit placeholder="例如：VPN 认证失败处理手册" />
        </el-form-item>
        <div class="dialog-form-row">
          <el-form-item label="来源文件名" prop="originalFilename">
            <el-input v-model="form.originalFilename" maxlength="255" placeholder="vpn-troubleshooting.md" />
          </el-form-item>
          <el-form-item label="可见范围" prop="visibility">
            <el-select v-model="form.visibility">
              <el-option label="仅自己" value="PRIVATE" />
              <el-option label="本部门" value="DEPARTMENT" />
              <el-option label="全组织" value="ORGANIZATION" />
            </el-select>
          </el-form-item>
        </div>
        <el-form-item label="文档正文" prop="content">
          <el-input
            v-model="form.content"
            type="textarea"
            :rows="12"
            maxlength="200000"
            show-word-limit
            resize="vertical"
            placeholder="粘贴经过脱敏的 Markdown 或纯文本内容。"
          />
          <p class="field-help">不要写入密码、API Key、访问令牌或其他敏感凭证。</p>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="createDialogOpen = false">取消</el-button>
        <el-button type="primary" :loading="creating" @click="createDocument">保存草稿</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.knowledge-context {
  display: flex;
  min-height: 52px;
  padding: 12px 16px;
  gap: 8px 16px;
  align-items: center;
  flex-wrap: wrap;
}

.knowledge-context strong { color: var(--color-accent); font-size: 13px; }
.knowledge-context span { color: var(--color-text-muted); font-size: 12px; }

.list-error {
  margin: 0 16px 16px;
}

.document-title {
  display: grid;
  padding: 5px 0;
}

.document-title strong {
  font-weight: 600;
}

.document-title span {
  margin-top: 3px;
  color: var(--color-text-muted);
  font-size: 12px;
}

.mobile-document-list {
  display: none;
}

.dialog-intro {
  margin: -4px 0 20px;
  color: var(--color-text-muted);
}

.dialog-form-row {
  display: grid;
  grid-template-columns: 1.2fr 0.8fr;
  gap: 16px;
}

.dialog-form-row :deep(.el-select) {
  width: 100%;
}

.field-help {
  margin: 6px 0 0;
  color: var(--color-text-muted);
  font-size: 12px;
}

@media (max-width: 767px) {
  .desktop-document-table {
    display: none;
  }

  .mobile-document-list {
    display: grid;
    padding: 0 12px 12px;
    gap: 12px;
  }

  .document-card {
    padding: 16px;
    background: var(--color-surface);
    border: 1px solid var(--color-border);
    border-radius: var(--radius-md);
  }

  .document-card__heading {
    display: flex;
    align-items: center;
    justify-content: space-between;
    color: var(--color-text-muted);
    font-size: 12px;
  }

  .document-card h2 {
    margin: 12px 0;
    font-size: 17px;
  }

  .document-card dl {
    display: grid;
    margin: 0 0 14px;
    gap: 8px;
  }

  .document-card dl div {
    display: flex;
    gap: 12px;
    justify-content: space-between;
  }

  .document-card dt {
    color: var(--color-text-muted);
  }

  .document-card dd {
    margin: 0;
    text-align: right;
  }

  .document-card :deep(.el-button) {
    width: 100%;
  }

  .dialog-form-row {
    grid-template-columns: 1fr;
    gap: 0;
  }
}
</style>

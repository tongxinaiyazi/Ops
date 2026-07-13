<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { onBeforeRouteLeave, useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus'
import { ArrowLeft, Check } from '@element-plus/icons-vue'

import { getErrorMessage } from '@/api/http'
import { ticketApi } from '@/api/tickets'
import type { CreateTicketRequest, TicketCategory, TicketPriority } from '@/api/types'
import PageHeader from '@/components/PageHeader.vue'
import { findServiceScenario } from '@/features/service-catalog/scenarios'

interface TicketForm {
  title: string
  description: string
  categoryId: string
  priority: TicketPriority
}

const router = useRouter()
const route = useRoute()
const formRef = ref<FormInstance>()
const categories = ref<TicketCategory[]>([])
const loadingCategories = ref(true)
const submitting = ref(false)
const errorMessage = ref('')
const submitted = ref(false)
const lastPayload = ref('')
const idempotencyKey = ref('')
const form = reactive<TicketForm>({ title: '', description: '', categoryId: '', priority: 'MEDIUM' })
const selectedScenario = computed(() => findServiceScenario(
  typeof route.query.scenario === 'string' ? route.query.scenario : undefined,
))
const rules: FormRules<TicketForm> = {
  title: [
    { required: true, message: '请输入问题标题', trigger: 'blur' },
    { min: 5, max: 120, message: '标题长度应为 5–120 个字符', trigger: 'blur' },
  ],
  description: [
    { required: true, message: '请描述问题现象与影响', trigger: 'blur' },
    { min: 10, max: 5000, message: '描述长度应为 10–5000 个字符', trigger: 'blur' },
  ],
  categoryId: [{ required: true, message: '请选择问题分类', trigger: 'change' }],
  priority: [{ required: true, message: '请选择优先级', trigger: 'change' }],
}

const hasChanges = computed(() =>
  Boolean(form.title || form.description || form.categoryId || form.priority !== 'MEDIUM'),
)

async function loadCategories(): Promise<void> {
  loadingCategories.value = true
  try {
    categories.value = await ticketApi.categories()
    const scenario = selectedScenario.value
    const requestedCategory = typeof route.query.category === 'string' ? route.query.category : ''
    const category = categories.value.find((item) =>
      item.id === requestedCategory || item.code === requestedCategory || item.code === scenario?.categoryCode,
    )
    if (scenario && !form.title && !form.description) {
      form.title = scenario.requestTitle
      form.description = scenario.requestDescription
    }
    if (category && !form.categoryId) {
      form.categoryId = category.id
      form.priority = category.defaultPriority
    }
  } catch (error: unknown) {
    errorMessage.value = getErrorMessage(error)
  } finally {
    loadingCategories.value = false
  }
}

async function submit(): Promise<void> {
  errorMessage.value = ''
  const valid = await formRef.value?.validate().catch(() => false)
  if (!valid) return

  const payload: CreateTicketRequest = {
    title: form.title.trim(),
    description: form.description.trim(),
    categoryId: form.categoryId,
    priority: form.priority,
  }
  const serialized = JSON.stringify(payload)
  if (serialized !== lastPayload.value) {
    idempotencyKey.value = crypto.randomUUID()
    lastPayload.value = serialized
  }

  submitting.value = true
  try {
    const created = await ticketApi.create(payload, idempotencyKey.value)
    submitted.value = true
    ElMessage.success('工单已创建')
    await router.replace({ name: 'ticket-detail', params: { id: created.id } })
  } catch (error: unknown) {
    errorMessage.value = getErrorMessage(error)
  } finally {
    submitting.value = false
  }
}

async function cancel(): Promise<void> {
  if (hasChanges.value) {
    await ElMessageBox.confirm('当前内容尚未提交，确定放弃吗？', '放弃新建工单', {
      type: 'warning',
      confirmButtonText: '放弃',
      cancelButtonText: '继续填写',
    })
  }
  submitted.value = true
  await router.push({ name: 'tickets' })
}

onBeforeRouteLeave(async () => {
  if (!hasChanges.value || submitted.value) return true
  try {
    await ElMessageBox.confirm('当前内容尚未提交，确定离开吗？', '未保存内容', {
      type: 'warning',
      confirmButtonText: '离开',
      cancelButtonText: '继续填写',
    })
    return true
  } catch {
    return false
  }
})

onMounted(loadCategories)
</script>

<template>
  <div class="page form-page page-stack">
    <PageHeader title="新建工单" description="清晰描述问题与影响，服务团队将按优先级和 SLA 跟进。">
      <template #actions>
        <el-button :icon="ArrowLeft" @click="cancel">返回列表</el-button>
      </template>
    </PageHeader>

    <el-alert
      v-if="selectedScenario"
      :title="`已应用“${selectedScenario.title}”服务模板`"
      :description="selectedScenario.guidance"
      type="info"
      show-icon
      :closable="false"
    />

    <div v-if="errorMessage" class="error-panel" role="alert">
      <span>{{ errorMessage }}</span>
      <el-button @click="errorMessage = ''">关闭</el-button>
    </div>

    <section class="surface-card form-card" aria-label="新建工单表单">
      <el-form ref="formRef" :model="form" :rules="rules" label-position="top" @submit.prevent="submit">
        <el-form-item label="问题标题" prop="title">
          <el-input
            v-model="form.title"
            maxlength="120"
            show-word-limit
            placeholder="例如：办公网络无法访问内部系统"
          />
          <p class="field-help">用一句话说明现象，避免只填写“无法使用”。</p>
        </el-form-item>

        <div class="form-row">
          <el-form-item label="问题分类" prop="categoryId">
            <el-select
              v-model="form.categoryId"
              :loading="loadingCategories"
              placeholder="选择最匹配的分类"
              filterable
            >
              <el-option v-for="category in categories" :key="category.id" :label="category.name" :value="category.id" />
            </el-select>
          </el-form-item>
          <el-form-item label="优先级" prop="priority">
            <el-select v-model="form.priority" placeholder="选择优先级">
              <el-option label="低：不影响当前工作" value="LOW" />
              <el-option label="中：部分功能受影响" value="MEDIUM" />
              <el-option label="高：核心工作被阻断" value="HIGH" />
              <el-option label="紧急：多人或关键业务中断" value="URGENT" />
            </el-select>
          </el-form-item>
        </div>

        <el-form-item label="问题描述" prop="description">
          <el-input
            v-model="form.description"
            type="textarea"
            :rows="9"
            maxlength="5000"
            show-word-limit
            resize="vertical"
            placeholder="请说明发生时间、操作步骤、错误现象、影响范围，以及已经尝试的处理方式。"
          />
          <p class="field-help">请勿填写密码、访问令牌或其他敏感凭证。</p>
        </el-form-item>

        <div class="form-actions">
          <el-button @click="cancel">取消</el-button>
          <el-button type="primary" native-type="submit" :icon="Check" :loading="submitting">
            提交工单
          </el-button>
        </div>
      </el-form>
    </section>
  </div>
</template>

<style scoped>
.form-page {
  max-width: 1040px;
}

.form-card {
  padding: clamp(20px, 4vw, 36px);
}

.form-row {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 20px;
}

.form-row :deep(.el-select) {
  width: 100%;
}

.field-help {
  margin: 6px 0 0;
  color: var(--color-text-muted);
  font-size: 12px;
}

.form-actions {
  display: flex;
  padding-top: 20px;
  gap: 10px;
  justify-content: flex-end;
  border-top: 1px solid var(--color-border);
}

@media (max-width: 699px) {
  .form-row {
    grid-template-columns: 1fr;
    gap: 0;
  }

  .form-actions {
    flex-direction: column-reverse;
  }

  .form-actions :deep(.el-button) {
    width: 100%;
    margin-left: 0;
  }
}
</style>

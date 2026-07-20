<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { onBeforeRouteLeave, useRoute, useRouter } from 'vue-router'
import { ArrowLeft, Check, Clock, DocumentChecked, UserFilled } from '@element-plus/icons-vue'
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus'

import { getErrorMessage } from '@/api/http'
import { serviceCatalogApi, serviceRequestApi } from '@/api/service-requests'
import type { CreateServiceRequestRequest, ServiceCatalogItem } from '@/api/types'
import PageHeader from '@/components/PageHeader.vue'

interface ServiceRequestForm {
  subject: string
  justification: string
  neededBy: string
}

const route = useRoute()
const router = useRouter()
const formRef = ref<FormInstance>()
const catalogItem = ref<ServiceCatalogItem | null>(null)
const loading = ref(true)
const submitting = ref(false)
const errorMessage = ref('')
const submitted = ref(false)
const lastPayload = ref('')
const idempotencyKey = ref('')
const form = reactive<ServiceRequestForm>({ subject: '', justification: '', neededBy: '' })
const rules: FormRules<ServiceRequestForm> = {
  subject: [
    { required: true, message: '请输入申请主题', trigger: 'blur' },
    { min: 5, max: 200, message: '主题长度应为 5–200 个字符', trigger: 'blur' },
  ],
  justification: [
    { required: true, message: '请说明业务用途与必要性', trigger: 'blur' },
    { min: 10, max: 5000, message: '申请理由长度应为 10–5000 个字符', trigger: 'blur' },
  ],
}

const hasChanges = computed(() => Boolean(form.subject || form.justification || form.neededBy))

async function loadCatalogItem(): Promise<void> {
  loading.value = true
  errorMessage.value = ''
  try {
    const items = await serviceCatalogApi.list()
    const selected = items.find((item) => item.id === String(route.params.catalogItemId) && item.enabled)
    if (!selected) {
      errorMessage.value = '该服务项不存在或已停用，请返回服务目录重新选择。'
      return
    }
    catalogItem.value = selected
    if (!form.subject) form.subject = `申请${selected.name}`
  } catch (error: unknown) {
    errorMessage.value = getErrorMessage(error)
  } finally {
    loading.value = false
  }
}

function disabledDate(date: Date): boolean {
  const today = new Date()
  today.setHours(0, 0, 0, 0)
  return date.getTime() <= today.getTime()
}

async function submit(): Promise<void> {
  const item = catalogItem.value
  if (!item) return
  errorMessage.value = ''
  const valid = await formRef.value?.validate().catch(() => false)
  if (!valid) return

  const payload: CreateServiceRequestRequest = {
    catalogItemId: item.id,
    subject: form.subject.trim(),
    justification: form.justification.trim(),
    ...(form.neededBy ? { neededBy: form.neededBy } : {}),
  }
  const serialized = JSON.stringify(payload)
  if (serialized !== lastPayload.value) {
    idempotencyKey.value = crypto.randomUUID()
    lastPayload.value = serialized
  }

  submitting.value = true
  try {
    const created = await serviceRequestApi.create(payload, idempotencyKey.value)
    submitted.value = true
    ElMessage.success('服务申请已提交')
    await router.replace({ name: 'service-request-detail', params: { id: created.id }, query: { fromQueue: 'MY' } })
  } catch (error: unknown) {
    errorMessage.value = getErrorMessage(error)
  } finally {
    submitting.value = false
  }
}

async function cancel(): Promise<void> {
  if (hasChanges.value) {
    try {
      await ElMessageBox.confirm('当前内容尚未提交，确定放弃吗？', '放弃服务申请', {
        type: 'warning',
        confirmButtonText: '放弃',
        cancelButtonText: '继续填写',
      })
    } catch {
      return
    }
  }
  submitted.value = true
  await router.push({ name: 'service-catalog' })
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

onMounted(loadCatalogItem)
</script>

<template>
  <div class="page form-page page-stack">
    <PageHeader title="发起服务申请" description="填写业务用途和期望日期，审批通过后由服务台执行交付。">
      <template #actions>
        <el-button :icon="ArrowLeft" @click="cancel">返回服务目录</el-button>
      </template>
    </PageHeader>

    <div class="process-guide" aria-label="服务申请流程">
      <div><span><el-icon aria-hidden="true"><DocumentChecked /></el-icon></span><strong>1. 提交申请</strong><small>填写用途与时间要求</small></div>
      <div>
        <span><el-icon aria-hidden="true"><UserFilled /></el-icon></span>
        <strong>2. {{ catalogItem?.approvalRequired ? '部门审批' : '无需审批' }}</strong>
        <small>{{ catalogItem?.approvalRequired ? '部门审批人人工核对' : '提交后直接进入履约队列' }}</small>
      </div>
      <div><span><el-icon aria-hidden="true"><Clock /></el-icon></span><strong>3. 服务履约</strong><small>工程师领取并完成交付</small></div>
    </div>

    <div v-if="errorMessage" class="error-panel" role="alert">
      <span>{{ errorMessage }}</span>
      <el-button v-if="!catalogItem" @click="loadCatalogItem">重新加载</el-button>
      <el-button v-else @click="errorMessage = ''">关闭</el-button>
    </div>

    <div v-if="loading" class="surface-card loading-region"><el-skeleton :rows="9" animated /></div>

    <template v-else-if="catalogItem">
      <section class="selected-service surface-card" aria-label="已选服务">
        <div>
          <span class="eyebrow">已选服务 · <span class="mono">{{ catalogItem.code }}</span></span>
          <h2>{{ catalogItem.name }}</h2>
          <p>{{ catalogItem.description }}</p>
        </div>
        <div class="service-policy">
          <el-tag :type="catalogItem.approvalRequired ? 'warning' : 'success'" effect="plain">
            {{ catalogItem.approvalRequired ? '需人工审批' : '无需审批' }}
          </el-tag>
          <strong>目标交付 {{ catalogItem.targetHours }} 小时</strong>
        </div>
      </section>

      <section class="surface-card form-card" aria-label="服务申请表单">
        <el-form ref="formRef" :model="form" :rules="rules" label-position="top" @submit.prevent="submit">
          <el-form-item label="申请主题" prop="subject">
            <el-input v-model="form.subject" maxlength="200" show-word-limit placeholder="例如：申请 IntelliJ IDEA 企业版许可证" />
            <p class="field-help">用一句话说明需要的服务与对象。</p>
          </el-form-item>

          <el-form-item label="业务用途与必要性" prop="justification">
            <el-input
              v-model="form.justification"
              type="textarea"
              :rows="7"
              maxlength="5000"
              show-word-limit
              resize="vertical"
              placeholder="请说明使用场景、影响范围、需要的权限或配置，以及不交付对业务的影响。"
            />
            <p class="field-help">审批人会基于该说明作出决策；请勿填写密码、访问令牌或其他凭证。</p>
          </el-form-item>

          <el-form-item label="期望交付日期（可选）" prop="neededBy">
            <el-date-picker
              v-model="form.neededBy"
              type="date"
              value-format="YYYY-MM-DD"
              format="YYYY-MM-DD"
              :disabled-date="disabledDate"
              placeholder="选择业务期望日期"
              aria-label="期望交付日期"
            />
            <p class="field-help">期望日期用于履约排期，不代表绕过审批或服务目标。</p>
          </el-form-item>

          <div class="form-actions">
            <el-button @click="cancel">取消</el-button>
            <el-button type="primary" native-type="submit" :icon="Check" :loading="submitting">提交服务申请</el-button>
          </div>
        </el-form>
      </section>
    </template>
  </div>
</template>

<style scoped>
.form-page { max-width: 1080px; }
.process-guide { display: grid; grid-template-columns: repeat(3, 1fr); gap: 12px; }
.process-guide > div { display: grid; grid-template-columns: 44px minmax(0, 1fr); padding: 14px; column-gap: 10px; background: var(--color-surface); border: 1px solid var(--color-border); border-radius: var(--radius-md); }
.process-guide span { display: grid; grid-row: 1 / 3; width: 44px; height: 44px; color: var(--color-accent); background: var(--color-info-soft); border-radius: 10px; place-items: center; }
.process-guide strong { font-size: 14px; }
.process-guide small { color: var(--color-text-muted); line-height: 1.45; }
.selected-service { display: flex; padding: 22px; gap: 24px; align-items: flex-start; justify-content: space-between; }
.selected-service h2 { margin: 5px 0 6px; font-size: 20px; }
.selected-service p { max-width: 68ch; margin: 0; color: var(--color-secondary); }
.eyebrow { color: var(--color-accent); font-size: 12px; font-weight: 600; }
.service-policy { display: grid; min-width: 170px; gap: 8px; justify-items: end; }
.service-policy strong { color: var(--color-text-muted); font-size: 12px; }
.form-card { padding: clamp(20px, 4vw, 36px); }
.form-card :deep(.el-date-editor) { width: min(100%, 360px); min-height: 44px; }
.field-help { margin: 6px 0 0; color: var(--color-text-muted); font-size: 12px; }
.form-actions { display: flex; padding-top: 20px; gap: 10px; justify-content: flex-end; border-top: 1px solid var(--color-border); }
.form-actions :deep(.el-button) { min-height: 44px; }

@media (max-width: 767px) {
  .process-guide { grid-template-columns: 1fr; }
  .selected-service { flex-direction: column; }
  .service-policy { min-width: 0; justify-items: start; }
  .form-actions { flex-direction: column-reverse; }
  .form-actions :deep(.el-button) { width: 100%; margin-left: 0; }
}
</style>

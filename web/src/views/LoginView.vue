<script setup lang="ts">
import { reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import type { FormInstance, FormRules } from 'element-plus'
import { ChatLineRound, DocumentChecked, Lock, Monitor } from '@element-plus/icons-vue'

import BrandMark from '@/components/BrandMark.vue'
import { getErrorMessage } from '@/api/http'
import { useSessionStore } from '@/stores/session'

interface LoginForm {
  username: string
  password: string
}

const route = useRoute()
const router = useRouter()
const session = useSessionStore()
const formRef = ref<FormInstance>()
const errorMessage = ref('')
const form = reactive<LoginForm>({ username: '', password: '' })
const rules: FormRules<LoginForm> = {
  username: [
    { required: true, message: '请输入用户名', trigger: 'blur' },
    { min: 3, max: 64, message: '用户名长度应为 3–64 个字符', trigger: 'blur' },
  ],
  password: [
    { required: true, message: '请输入密码', trigger: 'blur' },
    { min: 8, max: 128, message: '密码长度应为 8–128 个字符', trigger: 'blur' },
  ],
}

async function submit(): Promise<void> {
  errorMessage.value = ''
  const valid = await formRef.value?.validate().catch(() => false)
  if (!valid) return

  try {
    await session.login(form)
    const redirect = typeof route.query.redirect === 'string' ? route.query.redirect : '/dashboard'
    await router.replace(redirect.startsWith('/') && !redirect.startsWith('//') ? redirect : '/dashboard')
  } catch (error: unknown) {
    errorMessage.value = getErrorMessage(error)
  }
}
</script>

<template>
  <main class="login-page">
    <section class="login-brand" aria-labelledby="login-brand-title">
      <BrandMark inverse />
      <div class="login-brand__content">
        <p class="eyebrow">企业 IT 服务智能协作平台</p>
        <h1 id="login-brand-title">让知识、Agent 与服务流程形成可信闭环</h1>
        <p class="login-brand__lead">
          权限感知检索、受控工具调用和人工确认共同保护每一次企业操作。
        </p>
        <ul class="capability-list">
          <li>
            <el-icon aria-hidden="true"><ChatLineRound /></el-icon>
            <span><strong>受控 Agent</strong><small>写操作先生成提案，确认后执行</small></span>
          </li>
          <li>
            <el-icon aria-hidden="true"><DocumentChecked /></el-icon>
            <span><strong>可信知识引用</strong><small>回答可追溯到文档版本与位置</small></span>
          </li>
          <li>
            <el-icon aria-hidden="true"><Monitor /></el-icon>
            <span><strong>全程审计</strong><small>关键动作、工具状态和结果均有记录</small></span>
          </li>
        </ul>
      </div>
      <p class="login-brand__footer">智维云 AgentOps · 企业级模块化单体</p>
    </section>

    <section class="login-form-panel" aria-labelledby="login-title">
      <div class="login-form-card">
        <div class="mobile-brand"><BrandMark /></div>
        <p class="eyebrow">安全访问</p>
        <h2 id="login-title">欢迎回到智维云</h2>
        <p class="login-form-card__intro">使用企业账号登录服务台</p>

        <el-alert
          v-if="errorMessage"
          class="login-error"
          type="error"
          :title="errorMessage"
          show-icon
          :closable="false"
          role="alert"
        />

        <el-form ref="formRef" :model="form" :rules="rules" label-position="top" @submit.prevent="submit">
          <el-form-item label="用户名" prop="username">
            <el-input
              v-model="form.username"
              autocomplete="username"
              placeholder="请输入企业用户名"
              :prefix-icon="Lock"
            />
          </el-form-item>
          <el-form-item label="密码" prop="password">
            <el-input
              v-model="form.password"
              type="password"
              autocomplete="current-password"
              placeholder="请输入密码"
              show-password
              @keyup.enter="submit"
            />
          </el-form-item>
          <el-button
            class="login-submit"
            type="primary"
            native-type="submit"
            :loading="session.authenticating"
          >
            登录控制台
          </el-button>
        </el-form>

        <div class="security-note">
          <el-icon aria-hidden="true"><Lock /></el-icon>
          <span>访问令牌仅保存在当前页面内存中，刷新凭证由 HttpOnly Cookie 承载。</span>
        </div>
      </div>
    </section>
  </main>
</template>

<style scoped>
.login-page {
  display: grid;
  grid-template-columns: minmax(420px, 1.05fr) minmax(440px, 0.95fr);
  min-height: 100dvh;
}

.login-brand {
  position: relative;
  display: flex;
  min-height: 100%;
  padding: clamp(32px, 5vw, 72px);
  color: #f8fafc;
  background:
    linear-gradient(rgb(15 23 42 / 0.94), rgb(15 23 42 / 0.98)),
    repeating-linear-gradient(90deg, transparent 0, transparent 47px, #334155 48px);
  flex-direction: column;
}

.login-brand__content {
  max-width: 660px;
  margin: auto 0;
  padding: 72px 0;
}

.eyebrow {
  margin: 0 0 12px;
  color: var(--color-accent);
  font-size: 12px;
  font-weight: 700;
  letter-spacing: 0.12em;
  text-transform: uppercase;
}

.login-brand .eyebrow {
  color: #7dd3fc;
}

.login-brand h1 {
  max-width: 18ch;
  margin: 0;
  font-size: clamp(36px, 4.4vw, 64px);
  line-height: 1.12;
  letter-spacing: -0.04em;
}

.login-brand__lead {
  max-width: 54ch;
  margin: 24px 0 0;
  color: #cbd5e1;
  font-size: 17px;
}

.capability-list {
  display: grid;
  padding: 0;
  margin: 40px 0 0;
  gap: 14px;
  list-style: none;
}

.capability-list li {
  display: flex;
  max-width: 520px;
  padding: 14px 16px;
  gap: 14px;
  align-items: center;
  background: rgb(30 41 59 / 0.76);
  border: 1px solid #334155;
  border-radius: 10px;
}

.capability-list .el-icon {
  flex: 0 0 auto;
  color: #7dd3fc;
}

.capability-list span {
  display: grid;
}

.capability-list small {
  margin-top: 2px;
  color: #94a3b8;
}

.login-brand__footer {
  margin: 0;
  color: #64748b;
  font-family: var(--font-mono);
  font-size: 11px;
}

.login-form-panel {
  display: grid;
  padding: 32px;
  background: var(--color-background);
  place-items: center;
}

.login-form-card {
  width: min(100%, 440px);
}

.mobile-brand {
  display: none;
  margin-bottom: 48px;
}

.login-form-card h2 {
  margin: 0;
  font-size: clamp(28px, 3vw, 38px);
  line-height: 1.2;
  letter-spacing: -0.025em;
}

.login-form-card__intro {
  margin: 10px 0 28px;
  color: var(--color-text-muted);
}

.login-error {
  margin-bottom: 20px;
}

.login-submit {
  width: 100%;
  min-height: 48px;
  margin-top: 6px;
}

.security-note {
  display: flex;
  padding: 14px;
  margin-top: 24px;
  gap: 10px;
  align-items: flex-start;
  color: var(--color-text-muted);
  font-size: 12px;
  background: var(--color-surface-muted);
  border: 1px solid var(--color-border);
  border-radius: 8px;
}

.security-note .el-icon {
  margin-top: 2px;
  flex: 0 0 auto;
}

@media (max-width: 899px) {
  .login-page {
    display: block;
  }

  .login-brand {
    display: none;
  }

  .login-form-panel {
    min-height: 100dvh;
    padding: 32px 20px;
  }

  .mobile-brand {
    display: block;
  }
}
</style>

<script setup lang="ts">
import { ArrowLeft, LockKeyhole } from '@lucide/vue'

definePageMeta({ layout: 'admin' })
useSeoMeta({ title: '管理员登录', robots: 'noindex' })

const { login } = useAdminAuth()
const username = ref('')
const password = ref('')
const submitting = ref(false)
const loginError = ref('')

async function submit() {
  if (submitting.value) return
  submitting.value = true
  loginError.value = ''
  try {
    await login(username.value.trim(), password.value)
    await navigateTo('/admin', { replace: true })
  } catch (error) {
    loginError.value = adminRequestStatus(error) === 401
      ? '账号或密码有误，请检查后重试。'
      : '暂时无法登录，请稍后重试。'
  } finally {
    password.value = ''
    submitting.value = false
  }
}
</script>

<template>
  <UiCard class="admin-login">
    <span class="admin-login-icon"><LockKeyhole :size="21" aria-hidden="true" /></span>
    <h1>管理员登录</h1>
    <form method="post" @submit.prevent="submit">
      <div class="admin-field">
        <label for="admin-username">账号</label>
        <InspiraIInput id="admin-username" v-model="username" name="username" autocomplete="username" maxlength="48" required />
      </div>
      <div class="admin-field">
        <label for="admin-password">密码</label>
        <InspiraIInput id="admin-password" v-model="password" name="password" type="password" autocomplete="current-password"
                 maxlength="72" required />
      </div>
      <p v-if="loginError" class="admin-error" role="alert">{{ loginError }}</p>
      <UiButton type="submit" :disabled="submitting || !username.trim() || !password" class="w-full">
        {{ submitting ? '正在登录…' : '登录' }}
      </UiButton>
    </form>
  </UiCard>
  <div class="mt-4 text-center">
    <UiButton as-child variant="outline" size="sm"><NuxtLink to="/"><ArrowLeft aria-hidden="true" /> 返回图库</NuxtLink></UiButton>
  </div>
</template>

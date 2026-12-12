<script setup lang="ts">
definePageMeta({ layout: 'admin' })
useSeoMeta({ title: '管理员登录', robots: 'noindex' })

const { login } = useAdminAuth()
const { settings: publicSettings, ensureLoaded: ensurePublicSettings, refresh: refreshPublicSettings } = usePublicSettings()
const captchaRef = ref<{ reset: () => void }>()
const username = ref('')
const password = ref('')
const captchaTicket = ref('')
const submitting = ref(false)
const loginError = ref('')

const captchaRequired = computed(() => publicSettings.value.loginCaptchaAdmin)

onMounted(() => {
  void refreshPublicSettings()
})

/** 提交管理员登录（当全局开启滑块开关时强制附带一次性验证凭证） */
async function submit() {
  if (submitting.value) return
  const account = username.value.trim()
  if (!account || !password.value) {
    loginError.value = !account ? '请输入账号。' : '请输入密码。'
    return
  }
  await ensurePublicSettings()
  if (captchaRequired.value && !captchaTicket.value) {
    loginError.value = '请先向右拖动滑块完成安全验证。'
    return
  }
  submitting.value = true
  loginError.value = ''
  try {
    await login(account, password.value, captchaRequired.value ? captchaTicket.value : undefined)
    await navigateTo('/admin', { replace: true })
  } catch (error) {
    const status = adminRequestStatus(error)
    loginError.value = status === 401
      ? '账号或密码有误，请检查后重试。'
      : status === 429
        ? '尝试次数过多，请稍后再试。'
        : adminErrorMessage(error, '暂时无法登录，请稍后重试。')
    if (status === 400) void refreshPublicSettings()
    if (captchaRequired.value) {
      captchaTicket.value = ''
      captchaRef.value?.reset()
    }
  } finally {
    password.value = ''
    submitting.value = false
  }
}
</script>

<template>
  <section class="login-panel admin-login" aria-labelledby="admin-login-title">
    <InspiraBorderBeam :size="192" :duration="13" :border-width="1.5" color-from="var(--login-beam)" color-to="transparent" />
    <header class="admin-login-heading">
      <h1 id="admin-login-title">管理员登录</h1>
      <p>登录以管理图库与提示词</p>
    </header>
    <form method="post" :aria-busy="submitting" @submit.prevent="submit">
      <LoginField v-model="username" label="账号" name="username" autocomplete="username" maxlength="48"
                  placeholder="请输入管理员账号" required />
      <LoginField v-model="password" label="密码" type="password" name="password" autocomplete="current-password"
                  maxlength="72" placeholder="请输入密码" required />
      <UiSliderCaptcha v-if="captchaRequired" ref="captchaRef" :disabled="submitting"
                       @verified="captchaTicket = $event; loginError = ''"
                       @cleared="captchaTicket = ''" />
      <p v-if="loginError" class="admin-error rounded-lg bg-[var(--admin-red-bg)] px-3 py-2 text-sm" role="alert">{{ loginError }}</p>
      <LoginSubmitButton :busy="submitting">
        {{ submitting ? '正在登录…' : '登录' }}
      </LoginSubmitButton>
    </form>
  </section>
</template>

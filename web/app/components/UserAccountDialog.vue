<script setup lang="ts">
/** 管理前台账号登录、注册与会话相关的弹窗状态。 */
import { ArrowRight, Bookmark, Globe2, LogOut } from '@lucide/vue'
import { useToastManager } from 'reka-ui'
import googleMark from '~/assets/images/google-sign-in.png'

const route = useRoute()
const { open, googleError } = useAccountDialog()
const { user, sessionKnown, checkFailed, googleEnabled, authenticate, logout } = useUserAuth()
const { busy: syncing, problem: syncProblem, sync } = useFavorites()
const { settings: publicSettings, ensureLoaded: ensurePublicSettings, refresh: refreshPublicSettings } = usePublicSettings()
const captchaRef = ref<{ reset: () => void }>()
const captchaTicket = ref('')
const registering = ref(false)
const email = ref('')
const password = ref('')
const confirmation = ref('')
const submitting = ref(false)
const { add: notify } = useToastManager()
const captchaRequired = computed(() => publicSettings.value.loginCaptchaUser)
const googlePath = '/api/account/oauth2/authorization/google'
const googleErrors: Record<string, string> = {
  google_unverified: 'Google 账号的邮箱需要先完成验证。',
  google_link_required: '此邮箱已有帧集账号，请先用密码登录，再关联 Google。',
  google_email_mismatch: '请选择与当前帧集账号邮箱一致的 Google 账号。',
  account_disabled: '此账号已停用。',
  access_denied: '已取消 Google 登录。',
  failed: 'Google 登录未完成，请重试。',
}
const googleProblem = computed(() => {
  const code = googleError.value
  return code && Object.hasOwn(googleErrors, code) ? googleErrors[code] : ''
})

/** 重置密码输入与滑块凭证 */
function resetForm() {
  password.value = ''
  confirmation.value = ''
  captchaTicket.value = ''
}

watch(registering, () => {
  googleError.value = null
  resetForm()
  if (captchaRequired.value) captchaRef.value?.reset()
})
watch(open, (isOpen) => {
  if (isOpen) {
    registering.value = false
    resetForm()
    void refreshPublicSettings()
  } else {
    googleError.value = null
    email.value = ''
    resetForm()
  }
})

/** 在跳转 Google OAuth 前记录当前路径，便于回调后返回原页面 */
function rememberGoogleReturn() {
  try {
    sessionStorage.setItem('frameset:google-return', route.fullPath)
  } catch {
    // Google 登录回调返回图库首页时可重新打开账号弹窗展示结果。
  }
}

/** 提交邮箱密码登录或注册，成功后关闭弹窗并触发收藏云端同步 */
async function submit() {
  if (submitting.value || syncing.value) return
  googleError.value = null
  await ensurePublicSettings()
  if (registering.value && password.value !== confirmation.value) {
    notify({ status: 'error', title: '两次输入的密码不一致。' })
    return
  }
  if (registering.value && new TextEncoder().encode(password.value).length > 72) {
    notify({ status: 'error', title: '密码超过 72 个 UTF-8 字节，请缩短后重试。' })
    return
  }
  if (captchaRequired.value && !captchaTicket.value) {
    notify({ status: 'error', title: '请先向右拖动滑块完成安全验证。' })
    return
  }

  submitting.value = true
  try {
    await authenticate(
      registering.value ? 'register' : 'login',
      email.value,
      password.value,
      captchaRequired.value ? captchaTicket.value : undefined,
    )
    open.value = false
    await sync()
  } catch (error) {
    const response = error as { status?: number; data?: { detail?: string } }
    const status = response.status
    const description = status === 401 ? '邮箱或密码不正确，或账号已停用。'
      : status === 409 ? '此邮箱已注册，请切换到登录。'
        : status === 429 ? '尝试次数过多，请稍后再试。'
          : status === 400 ? (response.data?.detail || '请检查邮箱格式和密码长度。') : '操作失败，请重试。'
    notify({ status: 'error', title: registering.value ? '注册失败' : '登录失败', description })
    if (status === 400) void refreshPublicSettings()
    if (captchaRequired.value) {
      captchaTicket.value = ''
      captchaRef.value?.reset()
    }
  } finally {
    submitting.value = false
  }
}

/** 退出当前登录会话并清空前台展示的账号收藏 */
async function signOut() {
  if (submitting.value || syncing.value) return
  submitting.value = true
  try {
    await logout()
    open.value = false
    await sync()
  } catch {
    notify({ status: 'error', title: '退出未完成，请重试。' })
  } finally {
    submitting.value = false
  }
}
</script>

<template>
  <UiDialog v-model:open="open" :title="user || !sessionKnown ? '我的账号' : registering ? '注册帧集' : '登录帧集'"
            :panel-class="user ? 'login-panel account-login-dialog max-w-[640px] rounded-[20px]' : 'login-panel account-login-dialog rounded-[20px]'"
            :centered-title="!user">
    <template #decoration>
      <InspiraBorderBeam :size="192" :duration="13" :border-width="1.5" color-from="var(--login-beam)" color-to="transparent" />
    </template>
    <div class="pt-6 pb-7" :class="{ 'px-1 sm:px-3': !user }" :aria-busy="submitting || syncing">
      <div v-if="!sessionKnown && checkFailed" class="flex flex-wrap items-center gap-2 text-sm text-muted-foreground" role="alert">
        暂时无法确认登录状态。 <UiButton type="button" variant="outline" size="sm" :disabled="syncing" @click="sync()">重试</UiButton>
      </div>
      <p v-else-if="!sessionKnown" class="text-sm text-muted-foreground" role="status">正在确认登录状态…</p>
      <AccountProfileForm v-else-if="user" :key="user.id" :user="user" :busy="submitting || syncing">
        <template #actions="{ busy }">
          <UiButton :to="busy ? undefined : '/favorites'" :disabled="busy" variant="outline" size="sm" @click="open = false">
            <Bookmark aria-hidden="true" /> 我的收藏
          </UiButton>
          <UiButton v-if="googleEnabled && !user.googleLogin" :to="busy ? undefined : googlePath" :disabled="busy"
                    external variant="outline" size="sm" @click="rememberGoogleReturn">
            <Globe2 aria-hidden="true" /> 关联 Google
          </UiButton>
          <UiButton type="button" variant="destructive-outline" size="sm" :disabled="busy" @click="signOut">
            <LogOut aria-hidden="true" /> 退出登录
          </UiButton>
        </template>
      </AccountProfileForm>
      <template v-else>
        <UiButton :to="googleEnabled && !submitting ? googlePath : undefined" type="button" external variant="outline"
                  :disabled="!googleEnabled || submitting" @click="rememberGoogleReturn"
                  class="h-12 w-full gap-2.5 rounded-[10px] border-[#747775] bg-white text-[#1f1f1f] hover:border-[#747775] hover:bg-[#f4f4f4] dark:bg-background dark:text-foreground dark:hover:bg-muted disabled:border-border disabled:bg-muted disabled:text-muted-foreground disabled:opacity-100">
          <img :src="googleMark" width="18" height="18" alt="">
          <span>{{ googleEnabled ? '使用 Google 登录' : 'Google 登录暂不可用' }}</span>
        </UiButton>
        <div class="my-5 flex items-center gap-3 text-xs text-muted-foreground" aria-hidden="true">
          <span class="h-px flex-1 bg-border" />或<span class="h-px flex-1 bg-border" />
        </div>
        <form method="post" class="grid gap-4" @submit.prevent="submit">
          <LoginField v-model="email" label="邮箱地址" type="email" name="email" autocomplete="username"
                      maxlength="254" placeholder="输入邮箱地址" required />
          <LoginField :key="String(registering)" v-model="password" label="密码" type="password" name="password"
                      :autocomplete="registering ? 'new-password' : 'current-password'" maxlength="72"
                      :minlength="registering ? 8 : undefined" :placeholder="registering ? '至少 8 个字符' : '输入密码'" required />
          <LoginField v-if="registering" v-model="confirmation" label="确认密码" type="password" autocomplete="new-password"
                      minlength="8" maxlength="72" placeholder="再次输入密码" required />
          <UiSliderCaptcha v-if="captchaRequired" ref="captchaRef" :disabled="submitting || syncing"
                           @verified="captchaTicket = $event"
                           @cleared="captchaTicket = ''" />
          <p v-if="googleProblem" class="rounded-lg bg-destructive/5 px-3 py-2 text-sm text-destructive" role="alert">
            {{ googleProblem }}
          </p>
          <LoginSubmitButton border-radius="10px" :busy="submitting" :disabled="syncing">
            {{ submitting ? '处理中…' : registering ? '创建账号' : '登录' }}
          </LoginSubmitButton>
        </form>
        <p class="mt-4 flex flex-wrap items-center justify-center gap-1 text-sm text-muted-foreground">
          {{ registering ? '已有账号？' : '还没有账号？' }}
          <UiButton type="button" variant="ghost" size="sm" :disabled="submitting"
                    class="h-auto gap-1 px-1 py-1 text-primary hover:bg-transparent hover:text-primary hover:underline"
                    @click="registering = !registering">
            {{ registering ? '返回登录' : '创建账号' }}<ArrowRight aria-hidden="true" />
          </UiButton>
        </p>
      </template>
      <p v-if="user && googleProblem" class="mt-4 text-sm text-destructive" role="alert">{{ googleProblem }}</p>
      <div v-if="sessionKnown && syncProblem" class="mt-3 flex flex-wrap items-center gap-2 text-sm text-muted-foreground" role="alert">
        {{ syncProblem }} <UiButton type="button" variant="outline" size="sm" :disabled="syncing" @click="sync()">重试</UiButton>
      </div>
    </div>
  </UiDialog>
</template>

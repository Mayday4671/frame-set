<script setup lang="ts">
import { Aperture, ChevronRight, Images, LayoutDashboard, LogOut, MessageSquare, Upload } from '@lucide/vue'

const route = useRoute()
const { identity, logout } = useAdminAuth()
const themePreference = useCookie<'light' | 'dark'>('frameset-admin-theme', {
  default: () => 'light',
  maxAge: 60 * 60 * 24 * 365,
  sameSite: 'lax',
})
const theme = computed({
  get: () => themePreference.value === 'dark' ? 'dark' as const : 'light' as const,
  set: value => { themePreference.value = value },
})
useHead(() => ({ htmlAttrs: { 'data-admin-theme': theme.value } }))
const links = [
  { to: '/admin', label: '工作台', icon: LayoutDashboard },
  { to: '/admin/cases', label: '案例管理', icon: Images },
  { to: '/admin/imports', label: '素材导入', icon: Upload },
  { to: '/admin/feedback', label: '问题反馈', icon: MessageSquare },
]
const isLogin = computed(() => route.path === '/admin/login')
const current = computed(() => links.find(link => link.to !== '/admin' && route.path.startsWith(link.to)) ?? links[0]!)
const submitting = ref(false)
const problem = ref('')

async function signOut() {
  if (submitting.value) return
  submitting.value = true
  problem.value = ''
  try {
    await logout()
    await navigateTo('/admin/login', { replace: true })
  } catch {
    problem.value = '退出未完成，请重试。'
  } finally {
    submitting.value = false
  }
}
</script>

<template>
  <div v-if="isLogin" class="admin-shell">
    <header class="admin-topbar admin-login-bar">
      <NuxtLink to="/admin" class="brand">
        <span class="brand-mark"><Aperture :size="19" aria-hidden="true" /></span>
        <span>帧集 <small>管理后台</small></span>
      </NuxtLink>
      <AdminThemeToggle v-model="theme" />
    </header>
    <main class="admin-content"><slot /></main>
  </div>
  <div v-else class="admin-shell admin-workspace" :class="{ 'admin-workspace-table': route.path === '/admin/cases' }">
    <a class="skip-link" href="#admin-main">跳到主要内容</a>
    <aside class="admin-sidebar">
      <NuxtLink to="/admin" class="admin-brand">
        <span class="brand-mark"><Aperture :size="22" aria-hidden="true" /></span>
        <span>帧集 <small>内容管理</small></span>
      </NuxtLink>
      <nav class="admin-nav" aria-label="后台导航">
        <NuxtLink v-for="link in links" :key="link.to" :to="link.to"
                  :class="{ 'admin-nav-current': current.to === link.to }">
          <component :is="link.icon" :size="17" aria-hidden="true" />
          {{ link.label }}
        </NuxtLink>
      </nav>
      <div class="admin-account">
        <span class="admin-avatar" aria-hidden="true">{{ identity?.username.slice(0, 1).toUpperCase() ?? 'A' }}</span>
        <div class="admin-account-name"><strong>{{ identity?.username }}</strong><small>管理员</small></div>
        <UiButton type="button" variant="ghost" size="icon" aria-label="退出登录"
                  title="退出登录" :disabled="submitting" @click="signOut">
          <LogOut aria-hidden="true" />
        </UiButton>
      </div>
    </aside>
    <div class="admin-stage">
      <header class="admin-topbar">
        <div class="admin-breadcrumb"><span>管理后台</span><ChevronRight :size="14" aria-hidden="true" /><strong>{{ current.label }}</strong></div>
        <div class="flex items-center gap-2">
          <AdminThemeToggle v-model="theme" />
          <UiButton type="button" variant="ghost" size="icon" class="hidden max-[650px]:inline-flex" aria-label="退出登录"
                    :disabled="submitting" @click="signOut"><LogOut aria-hidden="true" /></UiButton>
        </div>
      </header>
      <main id="admin-main" class="admin-content" tabindex="-1">
        <p v-if="problem" class="admin-error mb-4" role="alert">{{ problem }}</p>
        <slot />
      </main>
    </div>
  </div>
</template>

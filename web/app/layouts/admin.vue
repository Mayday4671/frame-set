<script setup lang="ts">
import { Aperture, Images, LayoutDashboard, LogOut, MessageSquare, Upload, UsersRound } from '@lucide/vue'

const route = useRoute()
const { identity, logout } = useAdminAuth()
const isLogin = computed(() => route.path === '/admin/login')
const themePreference = useCookie<'light' | 'dark'>('frameset-admin-theme', {
  maxAge: 60 * 60 * 24 * 365,
  sameSite: 'lax',
})
const theme = computed({
  get: () => themePreference.value === 'dark' || themePreference.value == null && isLogin.value ? 'dark' as const : 'light' as const,
  set: value => { themePreference.value = value },
})
useHead(() => ({ htmlAttrs: { 'data-admin-theme': theme.value } }))
const links = [
  { to: '/admin', label: '工作台', icon: LayoutDashboard },
  { to: '/admin/cases', label: '案例管理', icon: Images },
  { to: '/admin/imports', label: '素材导入', icon: Upload },
  { to: '/admin/feedback', label: '问题反馈', icon: MessageSquare },
  { to: '/admin/users', label: '用户管理', icon: UsersRound },
]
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
  <div v-if="isLogin" class="admin-shell admin-login-shell">
    <InspiraFlickeringGrid class="admin-login-scene" aria-hidden="true" :square-size="22" :grid-gap="2"
                           :density="0.018" :max-opacity="0.24" :flicker-chance="0.16" :grid-line-opacity="0.085"
                           :color="theme === 'dark' ? '#d2d2d2' : '#353535'" />
    <header class="admin-login-actions">
      <div class="admin-login-brand"><Aperture aria-hidden="true" /><span>帧集</span></div>
      <AdminThemeToggle v-model="theme"
                        class="size-11 rounded-full border-[var(--login-line)] bg-[var(--login-chip)] text-[var(--login-muted)] transition-[border-color,box-shadow] hover:border-[var(--login-focus)] hover:bg-[var(--login-hover)] hover:text-[var(--login-ink)] aria-pressed:border-[var(--login-line)] aria-pressed:bg-[var(--login-chip)] aria-pressed:text-[var(--login-muted)] focus-visible:ring-[var(--login-focus)]" />
    </header>
    <main class="admin-login-main">
      <AdminLoginArtwork />
      <slot />
    </main>
    <footer class="admin-login-footer">
      <div class="admin-login-tagline">
        <p>灵感自成体系</p>
        <p>提示词与影像资产库</p>
      </div>
      <small>© {{ new Date().getFullYear() }} 帧集</small>
    </footer>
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
        <ShadcnAvatar class="size-[34px]" aria-hidden="true">
          <ShadcnAvatarFallback class="bg-accent font-bold text-primary">
            {{ identity?.username.slice(0, 1).toUpperCase() ?? 'A' }}
          </ShadcnAvatarFallback>
        </ShadcnAvatar>
        <div class="admin-account-name"><strong>{{ identity?.username }}</strong><small>管理员</small></div>
        <UiButton type="button" variant="ghost" size="icon" aria-label="退出登录"
                  title="退出登录" :disabled="submitting" @click="signOut">
          <LogOut aria-hidden="true" />
        </UiButton>
      </div>
    </aside>
    <div class="admin-stage">
      <header class="admin-topbar">
        <ShadcnBreadcrumb aria-label="后台面包屑">
          <ShadcnBreadcrumbList class="admin-breadcrumb text-[13px]">
            <ShadcnBreadcrumbItem>管理后台</ShadcnBreadcrumbItem>
            <ShadcnBreadcrumbSeparator />
            <ShadcnBreadcrumbItem><ShadcnBreadcrumbPage class="font-semibold">{{ current.label }}</ShadcnBreadcrumbPage></ShadcnBreadcrumbItem>
          </ShadcnBreadcrumbList>
        </ShadcnBreadcrumb>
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

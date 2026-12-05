<script setup lang="ts">
import { Aperture, BookOpen, Images, LayoutDashboard, LogOut, MessageSquareText, PanelLeft, UploadCloud, UsersRound } from '@lucide/vue'

const route = useRoute()
const { identity, logout } = useAdminAuth()
const { prefetch } = useAdminReadCache()
const isLogin = computed(() => route.path === '/admin/login')
const themePreference = useCookie<'light' | 'dark'>('frameset-admin-theme', {
  maxAge: 60 * 60 * 24 * 365,
  sameSite: 'lax',
})
const collapsed = useCookie<boolean>('frameset-admin-sidebar', { default: () => false, maxAge: 60 * 60 * 24 * 365, sameSite: 'lax' })
const theme = computed({
  get: () => themePreference.value === 'dark' || themePreference.value == null && isLogin.value ? 'dark' as const : 'light' as const,
  set: value => { themePreference.value = value },
})
useHead(() => ({ htmlAttrs: { 'data-admin-theme': theme.value } }))
const links = [
  { to: '/admin', label: '工作台', icon: LayoutDashboard },
  { to: '/admin/cases', label: '案例管理', icon: Images },
  { to: '/admin/imports', label: '素材导入', icon: UploadCloud },
  { to: '/admin/dictionaries', label: '字典管理', icon: BookOpen },
  { to: '/admin/feedback', label: '问题反馈', icon: MessageSquareText },
  { to: '/admin/users', label: '用户管理', icon: UsersRound },
]
const current = computed(() => links.find(link => link.to !== '/admin' && route.path.startsWith(link.to)) ?? links[0]!)
const { data: counts, refresh: refreshCounts } = useLazyFetch<{ totalCases: number; openFeedback: number }>('/api/admin/overview', {
  key: 'admin-shell-counts', immediate: !isLogin.value, retry: 0, dedupe: 'defer',
})
function warmPage(path: string) {
  if (!identity.value || isLogin.value) return
  const page = 1
  const pageSize = 10
  switch (path) {
    case '/admin/cases':
      prefetch('/api/admin/cases', { page, pageSize })
      prefetch('/api/admin/cases/filters')
      break
    case '/admin/imports':
      prefetch('/api/admin/imports', { page, pageSize: 6 })
      break
    case '/admin/feedback':
      prefetch('/api/admin/feedback', { page, pageSize, status: 'ALL' })
      break
    case '/admin/users':
      prefetch('/api/admin/users', { page, pageSize })
      break
  }
}

let warmTimer: ReturnType<typeof setTimeout> | undefined
function scheduleWarmup() {
  clearTimeout(warmTimer)
  if (!isLogin.value) warmTimer = setTimeout(() => links.forEach(link => warmPage(link.to)), 200)
}
onMounted(scheduleWarmup)
onBeforeUnmount(() => clearTimeout(warmTimer))
watch(isLogin, loginPage => {
  if (!loginPage) void refreshCounts()
  scheduleWarmup()
})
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
  <div v-else class="admin-shell admin-workspace" :class="{ 'admin-collapsed': collapsed }">
    <a class="skip-link" href="#admin-main">跳到主要内容</a>
    <aside id="admin-sidebar" class="admin-sidebar">
      <NuxtLink to="/admin" class="admin-brand" aria-label="帧集工作台">
        <span class="brand-mark"><Aperture :size="16" aria-hidden="true" /></span>
        <span class="admin-sidebar-label">帧集 <small>管理后台</small></span>
      </NuxtLink>
      <nav class="admin-nav" aria-label="后台导航">
        <NuxtLink v-for="link in links" :key="link.to" :to="link.to"
                  :aria-current="current.to === link.to ? 'page' : undefined" :title="link.label"
                  :aria-label="link.label" @pointerenter="warmPage(link.to)" @focus="warmPage(link.to)">
          <component :is="link.icon" :size="16" aria-hidden="true" />
          <span class="admin-sidebar-label">{{ link.label }}</span>
          <span v-if="link.to === '/admin/cases' && counts" class="admin-nav-count" aria-hidden="true">{{ counts.totalCases }}</span>
          <span v-if="link.to === '/admin/feedback' && counts?.openFeedback" class="admin-nav-count admin-nav-count-open" aria-hidden="true">
            <span />{{ counts.openFeedback }}
          </span>
        </NuxtLink>
      </nav>
      <div class="admin-account-footer">
        <div class="admin-account">
          <ShadcnAvatar class="size-8" aria-hidden="true">
            <ShadcnAvatarFallback class="bg-primary text-primary-foreground font-semibold">
              {{ identity?.username.slice(0, 1).toUpperCase() ?? 'A' }}
            </ShadcnAvatarFallback>
          </ShadcnAvatar>
          <div class="admin-account-name admin-sidebar-label"><strong>{{ identity?.username }}</strong><small>管理员</small></div>
          <UiButton type="button" variant="ghost" size="icon" aria-label="退出登录"
                    title="退出登录" :disabled="submitting" @click="signOut">
            <LogOut aria-hidden="true" />
          </UiButton>
        </div>
      </div>
    </aside>
    <div class="admin-stage">
      <header class="admin-topbar">
        <div class="admin-topbar-actions">
          <UiButton type="button" variant="ghost" size="icon" class="admin-sidebar-toggle"
                    :aria-label="collapsed ? '展开侧边栏' : '收起侧边栏'" :aria-expanded="!collapsed"
                    aria-controls="admin-sidebar" @click="collapsed = !collapsed">
            <PanelLeft aria-hidden="true" />
          </UiButton>
          <ShadcnBreadcrumb aria-label="后台面包屑">
            <ShadcnBreadcrumbList class="admin-breadcrumb">
              <ShadcnBreadcrumbItem>管理后台</ShadcnBreadcrumbItem>
              <ShadcnBreadcrumbSeparator><span aria-hidden="true">/</span></ShadcnBreadcrumbSeparator>
              <ShadcnBreadcrumbItem><ShadcnBreadcrumbPage class="font-semibold">{{ current.label }}</ShadcnBreadcrumbPage></ShadcnBreadcrumbItem>
            </ShadcnBreadcrumbList>
          </ShadcnBreadcrumb>
        </div>
        <div class="admin-topbar-actions">
          <AdminCommandPalette :links="links" />
          <AdminThemeToggle v-model="theme" class="admin-workspace-theme" />
        </div>
      </header>
      <main id="admin-main" class="admin-content" tabindex="-1">
        <InspiraFlickeringGrid class="admin-workspace-grid" aria-hidden="true" :square-size="31" :grid-gap="1"
                               :max-opacity="0.035" :flicker-chance="0.18" :density="0.42"
                               :color="theme === 'dark' ? '#ffffff' : '#18181b'" />
        <p v-if="problem" class="admin-error mb-4" role="alert">{{ problem }}</p>
        <slot />
      </main>
    </div>
  </div>
</template>

<script setup lang="ts">
import { Aperture, BookOpen, ChevronDown, Files, FileText, Images, Layers3, LayoutDashboard, LogOut, MessageSquareText, PanelLeft, PersonStanding, Settings, Shirt, SlidersHorizontal, Sparkles, UploadCloud, UserRound, UsersRound } from '@lucide/vue'

const route = useRoute()
const { identity, logout } = useAdminAuth()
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
const workspaceLink = { to: '/admin', label: '工作台', icon: LayoutDashboard }
const referenceIcons = { pose: PersonStanding, costume: Shirt, portrait: UserRound }
const groups = [
  {
    id: 'content', label: '内容管理', icon: Files,
    links: [
      { to: '/admin/cases', label: '案例管理', icon: Images },
      { to: '/admin/studio', label: referenceStudioLink.label, icon: Sparkles },
      { to: '/admin/prompts', label: '纯提示词', icon: FileText },
      { to: '/admin/imports', label: '素材导入', icon: UploadCloud },
      { to: '/admin/feedback', label: '问题反馈', icon: MessageSquareText },
    ],
  },
  {
    id: 'reference', label: '参考图库', icon: Layers3,
    links: referenceLibraries.map(library => ({
      to: '/admin/references/' + library.key, label: library.navLabel, icon: referenceIcons[library.key],
    })),
  },
  {
    id: 'system', label: '系统管理', icon: Settings,
    links: [
      { to: '/admin/settings', label: '全局配置', icon: SlidersHorizontal },
      { to: '/admin/dictionaries', label: '字典管理', icon: BookOpen },
      { to: '/admin/users', label: '用户管理', icon: UsersRound },
    ],
  },
]
const pages = groups.flatMap(group => group.links.map(link => ({ ...link, group })))
const current = computed(() => pages.find(link => route.path === link.to || route.path.startsWith(link.to + '/')))
const openGroups = reactive(new Set(groups.map(group => group.id)))
watch(current, page => { if (page) openGroups.add(page.group.id) })
const commandLinks = [workspaceLink, ...pages.map(page => ({ to: page.to, label: page.group.label + ' / ' + page.label }))]

/** 展开或折叠后台侧边栏导航分组 */
function toggleGroup(id: string) {
  if (openGroups.has(id)) openGroups.delete(id)
  else openGroups.add(id)
}

const { data: counts, refresh: refreshCounts } = useLazyFetch<{ totalCases: number; promptOnlyCases: number; openFeedback: number }>('/api/admin/overview', {
  key: 'admin-shell-counts', immediate: !isLogin.value, retry: 0, dedupe: 'defer',
})
watch(isLogin, loginPage => {
  if (!loginPage) void refreshCounts()
})
const submitting = ref(false)
const problem = ref('')

/** 退出管理员登录态并跳转至登录页 */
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
      <UiThemeToggle v-model="theme"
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
        <NuxtLink :to="workspaceLink.to" :aria-current="!current ? 'page' : undefined"
                  :title="workspaceLink.label" :aria-label="workspaceLink.label">
          <component :is="workspaceLink.icon" :size="16" aria-hidden="true" />
          <span class="admin-sidebar-label">{{ workspaceLink.label }}</span>
        </NuxtLink>
        <div v-for="group in groups" :key="group.id">
          <button type="button" class="admin-nav-group-toggle" :aria-label="group.label" :title="group.label"
                  :aria-expanded="openGroups.has(group.id)" :aria-controls="`admin-${group.id}-nav`"
                  :data-active="current?.group.id === group.id" @click="toggleGroup(group.id)">
            <component :is="group.icon" :size="16" aria-hidden="true" />
            <span class="admin-sidebar-label">{{ group.label }}</span>
            <ChevronDown class="admin-sidebar-label admin-nav-chevron" aria-hidden="true" />
          </button>
          <div v-show="openGroups.has(group.id)" :id="`admin-${group.id}-nav`" class="admin-nav-children" role="group" :aria-label="group.label">
            <NuxtLink v-for="link in group.links" :key="link.to" :to="link.to" :aria-current="current?.to === link.to ? 'page' : undefined"
                      :title="link.label" :aria-label="link.label">
              <component :is="link.icon" :size="16" aria-hidden="true" />
              <span class="admin-sidebar-label">{{ link.label }}</span>
              <span v-if="link.to === '/admin/cases' && counts" class="admin-nav-count" aria-hidden="true">{{ counts.totalCases - (counts.promptOnlyCases ?? 0) }}</span>
              <span v-if="link.to === '/admin/prompts' && counts?.promptOnlyCases" class="admin-nav-count" aria-hidden="true">{{ counts.promptOnlyCases }}</span>
              <span v-if="link.to === '/admin/feedback' && counts?.openFeedback" class="admin-nav-count admin-nav-count-open" aria-hidden="true">
                <span />{{ counts.openFeedback }}
              </span>
            </NuxtLink>
          </div>
        </div>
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
              <template v-if="current">
                <ShadcnBreadcrumbSeparator><span aria-hidden="true">/</span></ShadcnBreadcrumbSeparator>
                <ShadcnBreadcrumbItem>{{ current.group.label }}</ShadcnBreadcrumbItem>
              </template>
              <ShadcnBreadcrumbSeparator><span aria-hidden="true">/</span></ShadcnBreadcrumbSeparator>
              <ShadcnBreadcrumbItem><ShadcnBreadcrumbPage class="font-semibold">{{ current?.label ?? workspaceLink.label }}</ShadcnBreadcrumbPage></ShadcnBreadcrumbItem>
            </ShadcnBreadcrumbList>
          </ShadcnBreadcrumb>
        </div>
        <div class="admin-topbar-actions">
          <AdminCommandPalette :links="commandLinks" />
          <UiThemeToggle v-model="theme" class="admin-workspace-theme" />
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

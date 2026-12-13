<script setup lang="ts">
/** 提供后台导航、面包屑、全局搜索及管理员会话保活与退出。 */
import { useToastManager } from 'reka-ui'
import { useEventListener, useIntervalFn } from '@vueuse/core'
import { Aperture, BookOpen, FileText, Images, LayoutDashboard, LogOut, MessageSquareText, PanelLeft, PersonStanding, Shirt, SlidersHorizontal, Sparkles, UploadCloud, UserRound, UsersRound } from '@lucide/vue'

const route = useRoute()
const { identity, check, logout } = useAdminAuth()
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
    id: 'content', label: '内容管理',
    links: [
      { to: '/admin/cases', label: '案例管理', icon: Images },
      { to: '/admin/studio', label: referenceStudioLink.label, icon: Sparkles },
      { to: '/admin/prompts', label: '纯提示词', icon: FileText },
      { to: '/admin/imports', label: '素材导入', icon: UploadCloud },
      { to: '/admin/feedback', label: '问题反馈', icon: MessageSquareText },
    ],
  },
  {
    id: 'reference', label: '参考图库',
    links: referenceLibraries.map(library => ({
      to: '/admin/references/' + library.key, label: library.navLabel, icon: referenceIcons[library.key],
    })),
  },
  {
    id: 'system', label: '系统管理',
    links: [
      { to: '/admin/settings', label: '全局配置', icon: SlidersHorizontal },
      { to: '/admin/dictionaries', label: '字典管理', icon: BookOpen },
      { to: '/admin/users', label: '用户管理', icon: UsersRound },
    ],
  },
]
const pages = groups.flatMap(group => group.links.map(link => ({ ...link, group })))
const current = computed(() => route.query.from === 'workbench' && /^\/admin\/(cases|prompts)\/(new|\d+)$/.test(route.path)
  ? undefined
  : pages.find(link => route.path === link.to || route.path.startsWith(link.to + '/')))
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
const { add: notify } = useToastManager()

if (import.meta.client) {
  const router = useRouter()
  const active = computed(() => !!identity.value && !isLogin.value && !submitting.value)
  let checking = false

  // 身份请求会触发代理按需续期。网络暂时不可用时保留当前页面，只有明确失效才跳转。
  async function keepAlive() {
    if (!active.value || checking) return
    checking = true
    try {
      await check(true)
    } catch (error) {
      const path = router.currentRoute.value.path
      if (adminRequestStatus(error) === 401 && path.startsWith('/admin') && path !== '/admin/login') {
        void router.replace('/admin/login')
      }
    } finally {
      checking = false
    }
  }

  // 隐藏标签页也保持定时检查，浏览器冻结定时器后在页面恢复时补查。
  const { pause, resume } = useIntervalFn(keepAlive, 5 * 60_000, { immediate: false })
  watch(active, enabled => enabled ? resume() : pause(), { immediate: true })
  useEventListener(window, ['online', 'pageshow'], keepAlive)
  useEventListener(document, 'visibilitychange', () => {
    if (!document.hidden) void keepAlive()
  })
}

/** 退出管理员登录态并跳转至登录页 */
async function signOut() {
  if (submitting.value) return
  submitting.value = true
  try {
    await logout()
    await navigateTo('/admin/login', { replace: true })
  } catch {
    notify({ status: 'error', title: '退出未完成，请重试。' })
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
        <FrameSetMark />
        <span class="admin-sidebar-label">帧集 <small>管理后台</small></span>
      </NuxtLink>
      <nav class="admin-nav" aria-label="后台导航">
        <NuxtLink :to="workspaceLink.to" :aria-current="!current ? 'page' : undefined"
                  :title="workspaceLink.label" :aria-label="workspaceLink.label">
          <component :is="workspaceLink.icon" :size="16" aria-hidden="true" />
          <span class="admin-sidebar-label">{{ workspaceLink.label }}</span>
        </NuxtLink>
        <div v-for="group in groups" :key="group.id">
          <UiButton unstyled type="button" class="admin-nav-group-toggle" :aria-label="group.label" :title="group.label"
                  :aria-expanded="openGroups.has(group.id)" :aria-controls="`admin-${group.id}-nav`"
                  :data-active="current?.group.id === group.id" @click="toggleGroup(group.id)">
            <span class="admin-sidebar-label">{{ group.label }}</span>
            <span class="admin-group-state" aria-hidden="true">{{ openGroups.has(group.id) ? '−' : '+' }}</span>
          </UiButton>
          <div v-show="collapsed || openGroups.has(group.id)" :id="`admin-${group.id}-nav`" class="admin-nav-children" role="group" :aria-label="group.label">
            <NuxtLink v-for="link in group.links" :key="link.to" :to="link.to" :aria-current="current?.to === link.to ? 'page' : undefined"
                      :title="link.label" :aria-label="link.label">
              <component :is="link.icon" :size="16" aria-hidden="true" />
              <span class="admin-sidebar-label">{{ link.label }}</span>
              <span v-if="link.to === '/admin/cases' && counts" class="admin-nav-count" aria-hidden="true">{{ counts.totalCases - (counts.promptOnlyCases ?? 0) }}</span>
              <span v-if="link.to === '/admin/prompts' && counts?.promptOnlyCases" class="admin-nav-count" aria-hidden="true">{{ counts.promptOnlyCases }}</span>
              <span v-if="link.to === '/admin/feedback' && counts?.openFeedback" class="admin-nav-count admin-nav-count-open" aria-hidden="true">
                {{ counts.openFeedback }}
              </span>
            </NuxtLink>
          </div>
        </div>
      </nav>
      <div class="admin-account-footer">
        <div class="admin-account">
          <ShadcnAvatar class="admin-profile-picture" aria-hidden="true">
            <ShadcnAvatarFallback class="bg-slate-800 text-white font-semibold">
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
              <ShadcnBreadcrumbItem>{{ current?.group.label ?? '管理后台' }}</ShadcnBreadcrumbItem>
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
        <slot />
      </main>
    </div>
  </div>
</template>

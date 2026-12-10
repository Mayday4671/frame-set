<script setup lang="ts">
import { Aperture, Bookmark, BookOpen, Bot, FileText, KeyRound, Layers3, LayoutGrid, PanelLeft, PersonStanding, Shield, ShieldOff, Shirt, Shuffle, Sparkles, UserRound } from '@lucide/vue'
import { NuxtLink } from '#components'
import { useToastManager } from 'reka-ui'
import type { Component } from 'vue'
import type { ReferenceLibrary } from '~/types/reference'

interface NavigationLink {
  label: string
  shortLabel?: string
  to: string
  icon: Component
  library?: ReferenceLibrary
}

const route = useRoute()
const { user, sessionKnown } = useUserAuth()
const accountLabel = computed(() => sessionKnown.value && !user.value ? '登录 / 注册' : '我的账号')
const { show: showAccount } = useAccountDialog()
const { problem, busy, sync } = useFavorites()
const { problem: refProblem } = useReferenceFavorites()
const syncProblem = computed(() => problem.value || refProblem.value)
onMounted(sync)
const { add: notify } = useToastManager()
const preferences = { maxAge: 31_536_000, sameSite: 'lax' } as const
const sidebarCollapsed = useCookie<boolean>('frameset-site-sidebar', { ...preferences, default: () => false })
const theme = useCookie<'light' | 'dark'>('frameset-site-theme', { ...preferences, default: () => 'light' })
useHead(() => ({ htmlAttrs: { 'data-site-theme': theme.value } }))
const primaryLinks = [
  { label: '图库总览', to: '/', icon: LayoutGrid },
  { label: '纯提示词', to: '/prompts', icon: FileText },
  { ...referenceStudioLink, shortLabel: '合成台', icon: Sparkles },
  { label: 'AI 娘化', shortLabel: 'AI 娘化', to: '/ai-niang', icon: Bot },
]
const accountLinks = [
  { label: '我的收藏', to: '/favorites', icon: Bookmark },
]
const settingsLinks = [
  { label: 'API 接口配置', shortLabel: 'API 配置', to: '/api-settings', icon: KeyRound },
  { label: '使用说明与免责声明', shortLabel: '使用说明', to: '/about', icon: BookOpen },
]
const libraryIcons = { pose: PersonStanding, costume: Shirt, portrait: UserRound }
const navigation: { title?: string; links: NavigationLink[] }[] = [
  { title: '工作台', links: primaryLinks },
  { title: '三大参考图库', links: referenceLibraries.map(library => ({
    label: library.navLabel, to: '/references/' + library.key, icon: libraryIcons[library.key], library: library.key,
  })) },
  { links: accountLinks },
  { title: '配置与说明', links: settingsLinks },
]
const mobileNavigation: NavigationLink[] = [
  ...primaryLinks, { label: '参考图库', to: '/references', icon: Layers3 }, ...accountLinks, ...settingsLinks,
]
const { safe, slots, setSafe, randomizing, randomize } = useReferenceRecipe()
const recipeCount = computed(() => referenceLibraries.filter(library => Boolean(slots.value[library.key])).length)
const generating = useState('reference-studio-generating', () => false)
const { data: libraryCounts } = useLazyFetch<{ library: ReferenceLibrary; itemCount: number }[]>('/api/v1/references/counts', {
  server: false,
  query: { safe },
})
const counts = computed(() => Object.fromEntries(libraryCounts.value?.map(row => [row.library, row.itemCount]) ?? []))
const formatCount = new Intl.NumberFormat('zh-CN')

const galleryPage = computed(() => isFilterableGalleryPath(route.path))
const promptPage = computed(() => route.path === '/prompts' || route.path.startsWith('/prompts/'))
const aiNiangPage = computed(() => route.path === '/ai-niang' || route.path.startsWith('/ai-niang/'))
const referencePage = computed(() => route.path === '/references' || route.path.startsWith('/references/'))
const referenceLibraryPage = computed(() => referenceLibraries.some(library => route.path === '/references/' + library.key))
const settingsPage = computed(() => settingsLinks.some(entry => route.path === entry.to))
const studioPage = computed(() => route.path === referenceStudioLink.to)
const returnToAdminStudio = computed(() => referenceLibraryPage.value && route.query.studio === 'admin')
const currentPage = computed(() => {
  if (galleryPage.value) return primaryLinks[0]!.label
  if (promptPage.value) return '纯提示词'
  if (route.path.startsWith('/p/')) return '作品详情'
  return navigation.flatMap(group => group.links).find(entry => entry.to === route.path)?.label ?? '帧集'
})

/** 为角色合成台随机抽取一套三槽位参考素材搭配 */
async function pickRandom() {
  if (randomizing.value || generating.value) return
  if (!await randomize()) notify({ status: 'error', title: '暂时没有可选参考素材' })
}
</script>

<template>
  <div class="app-shell" :class="{ 'site-sidebar-collapsed': sidebarCollapsed }">
    <a class="skip-link" href="#main-content">跳转至内容</a>
    <aside id="site-sidebar" class="site-sidebar">
      <NuxtLink to="/" class="brand">
        <span class="brand-mark"><Aperture :size="19" aria-hidden="true" /></span>
        <span>帧集 <small>FRAME SET</small></span>
      </NuxtLink>
      <nav aria-label="主导航" class="site-nav">
        <div v-for="group in navigation" :key="group.links[0]?.to" class="site-nav-group"
             :role="group.title ? 'group' : undefined" :aria-label="group.title">
          <span v-if="group.title" class="site-nav-label" aria-hidden="true">{{ group.title }}</span>
          <InspiraRippleButton v-for="entry in group.links" :key="entry.to" :as="NuxtLink" :to="entry.to" class="nav-link"
                               ripple-color="#9389f6" unstyled>
            <component :is="entry.icon" :size="17" aria-hidden="true" />
            <span>{{ entry.label }}</span>
            <span v-if="entry.library && libraryCounts" class="site-nav-count">{{ formatCount.format(counts[entry.library] ?? 0) }}</span>
            <InspiraGlowBorder class="nav-link-glow" :border-radius="8" :border-width="1.5" :duration="2.6" randomize />
          </InspiraRippleButton>
        </div>
      </nav>
      <footer class="site-account">
        <UiButton v-if="user" type="button" variant="outline" class="h-11 w-full min-w-0 justify-start bg-card px-2"
                  aria-label="我的账号" aria-haspopup="dialog" @click="showAccount()">
          <AccountAvatar :name="user.displayName" :src="user.avatarUrl" class="size-8 shrink-0" />
          <span class="truncate">{{ user.displayName }}</span>
        </UiButton>
        <UiButton v-else type="button" variant="outline" class="w-full justify-start bg-card" aria-haspopup="dialog" @click="showAccount()">
          <UserRound aria-hidden="true" /> {{ accountLabel }}
        </UiButton>
      </footer>
    </aside>
    <div class="site-body">
      <header class="site-header">
        <UiButton type="button" variant="ghost" size="icon" class="site-sidebar-toggle hidden size-8 text-muted-foreground min-[821px]:inline-flex"
                  aria-controls="site-sidebar" :aria-expanded="!sidebarCollapsed"
                  :aria-label="sidebarCollapsed ? '展开菜单' : '收起菜单'" @click="sidebarCollapsed = !sidebarCollapsed">
          <PanelLeft aria-hidden="true" />
        </UiButton>
        <NuxtLink to="/" class="mobile-brand" aria-label="帧集首页">
          <Aperture :size="22" aria-hidden="true" />
        </NuxtLink>
        <span class="site-header-title" :title="currentPage">{{ currentPage }}</span>
        <div class="site-header-actions" role="group" aria-label="工作台操作">
          <UiButton v-if="referencePage" type="button" variant="outline" size="sm" class="max-[820px]:gap-1 max-[820px]:px-2"
                    :class="{ 'border-destructive/30 bg-destructive/5 text-destructive dark:text-red-300': !safe }"
                    :aria-pressed="safe" aria-label="安全模式"
                    :title="safe ? '安全模式' : '18+ 完整模式'" :disabled="generating" @click="setSafe(!safe)">
            <Shield v-if="safe" aria-hidden="true" /><ShieldOff v-else aria-hidden="true" />
            <span class="site-action-label">{{ safe ? '安全模式' : '18+ 完整模式' }}</span>
          </UiButton>
          <UiButton v-if="referencePage" type="button" variant="outline" size="sm" class="max-[820px]:gap-1 max-[820px]:px-2" aria-label="随机搭配" title="随机搭配"
                    :disabled="generating" :aria-busy="randomizing" @click="pickRandom">
            <Shuffle :class="{ 'animate-spin': randomizing }" aria-hidden="true" /><span class="site-action-label">随机搭配</span>
          </UiButton>
          <UiButton v-if="!studioPage" :to="returnToAdminStudio ? '/admin/studio' : referenceStudioLink.to"
                    size="sm" class="max-[820px]:gap-1 max-[820px]:px-2"
                    :aria-label="returnToAdminStudio ? '返回后台合成台' : referenceStudioLink.label + (recipeCount ? `（已选 ${recipeCount}/3）` : '')"
                    :title="returnToAdminStudio ? '返回后台合成台' : referenceStudioLink.label">
            <Sparkles aria-hidden="true" /><span class="site-action-label">{{ returnToAdminStudio ? '返回后台合成台' : 'AI 合成台' }}</span>
            <span v-if="recipeCount" class="inline-flex h-4 min-w-4 items-center justify-center rounded-full bg-primary-foreground/20 px-1 text-[10px] font-semibold tabular-nums leading-none">{{ recipeCount }}/3</span>
          </UiButton>
          <UiButton type="button" variant="outline" size="icon" class="size-8 min-[821px]:hidden"
                    :aria-label="accountLabel" aria-haspopup="dialog" @click="showAccount()">
            <AccountAvatar v-if="user" :name="user.displayName" :src="user.avatarUrl" class="size-7" />
            <UserRound v-else class="size-4" aria-hidden="true" />
          </UiButton>
          <UiThemeToggle v-model="theme" class="size-8" />
        </div>
      </header>
      <main id="main-content" class="site-content"
            :class="{ 'site-content-gallery': galleryPage || referenceLibraryPage, 'site-content-settings': settingsPage, 'site-content-studio': studioPage, 'min-[821px]:pb-3': route.path === '/prompts' }"
            tabindex="-1">
        <GallerySearch v-if="!galleryPage && !promptPage && !aiNiangPage && !referencePage && !settingsPage" class="mb-4" />
        <div v-if="syncProblem && route.path !== '/favorites'" class="inline-status" role="alert">
          {{ syncProblem }} <UiButton type="button" variant="outline" size="sm" :disabled="busy" @click="sync()">刷新收藏</UiButton>
        </div>
        <slot />
      </main>
    </div>
    <nav class="mobile-nav" aria-label="主导航">
      <NuxtLink v-for="entry in mobileNavigation" :key="entry.to" :to="entry.to"
                :class="{ 'mobile-reference-active': entry.to === '/references' && (referenceLibraryPage || route.path === '/references') }"
                :aria-label="entry.shortLabel ? entry.label : undefined">
        <component :is="entry.icon" :size="20" aria-hidden="true" />
        <span>{{ entry.shortLabel ?? entry.label }}</span>
      </NuxtLink>
    </nav>
    <ClientOnly>
      <UserAccountDialog />
      <GalleryDetailDialog />
    </ClientOnly>
  </div>
</template>

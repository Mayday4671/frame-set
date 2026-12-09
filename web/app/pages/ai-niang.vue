<script setup lang="ts">
import {
  Bot,
  Copy,
  ExternalLink,
  Film,
  Images,
  Maximize2,
  Search,
  Sparkles,
  UserRound,
  X,
} from '@lucide/vue'
import { useToastManager } from 'reka-ui'
import type { ReferenceItem } from '~/types/reference'

/**
 * 「AI 娘化」专属专题页（/ai-niang）。
 * 收录 18 位主流 AI 大模型拟人化角色档案（立绘、三视图、设定图、壁纸）及 29 篇 B 站/X 二创合集，
 * 并与人像颜值库及 AI 角色合成台打通，支持一键选图送入合成台进行换装与换姿二创。
 */
interface OriginLink {
  label: string
  url: string
}

interface AiNiangImage {
  id: number
  variant: string
  title: string
  url: string
  alt: string | null
  author: string | null
  license: string | null
  sourceUrl: string | null
  width: number | null
  height: number | null
}

interface AiNiangCharacter {
  id: number
  slug: string
  name: string
  tagline: string
  model: string
  modelVendor: string | null
  aliases: string[]
  intro: string
  note: string
  appearanceFeatures: string[]
  creator: string | null
  creatorLicense: string | null
  profileUrl: string | null
  originLinks: OriginLink[]
  refItemId: number | null
  images: AiNiangImage[]
}

interface AiNiangFanwork {
  id: number
  title: string
  author: string | null
  platform: string
  date: string | null
  url: string
  collection: string | null
}

interface AiNiangCatalog {
  characterCount: number
  imageCount: number
  fanworkCount: number
  collections: { name: string; count: number }[]
  characters: AiNiangCharacter[]
  fanworks: AiNiangFanwork[]
}

useSeoMeta({
  title: 'AI 娘化档案库',
  description: '主流 AI 大模型拟人化角色立绘、三视图、设定图、壁纸与二创视频合集，支持一键送入 AI 角色合成台。',
})

const { data: catalog, status, error, refresh } = await useFetch<AiNiangCatalog>('/api/v1/ai-niang', {
  default: () => ({
    characterCount: 0,
    imageCount: 0,
    fanworkCount: 0,
    collections: [],
    characters: [],
    fanworks: [],
  }),
})

const { add: pickSlot } = useReferenceRecipe()
const { add: notify } = useToastManager()

const activeTab = ref<'characters' | 'fanworks'>('characters')
const searchQuery = ref('')
const variantFilter = ref<'all' | '三视图' | '设定图' | '壁纸'>('all')
const activeCollection = ref('all')
const activePlatform = ref<'all' | '哔哩哔哩' | 'X'>('all')

const detailOpen = ref(false)
const bannerLightboxOpen = ref(false)
const activeCharacter = ref<AiNiangCharacter | null>(null)
const activeImageIndex = ref(0)
const sendingToStudio = ref(false)

const tabOptions = computed(() => [
  { value: 'characters', label: `角色档案 (${catalog.value.characterCount})` },
  { value: 'fanworks', label: `二创合集 (${catalog.value.fanworkCount})` },
])

const normalizedQuery = computed(() => searchQuery.value.trim().toLowerCase())

const filteredCharacters = computed(() => {
  const q = normalizedQuery.value
  return catalog.value.characters.filter((ch) => {
    if (variantFilter.value !== 'all' && !ch.images.some(img => img.variant.includes(variantFilter.value))) {
      return false
    }
    if (!q) return true
    const haystack = [
      ch.name,
      ch.slug,
      ch.tagline,
      ch.model,
      ch.creator ?? '',
      ch.intro,
      ...ch.aliases,
      ...ch.appearanceFeatures,
    ].join(' ').toLowerCase()
    return haystack.includes(q)
  })
})

const filteredFanworks = computed(() => {
  const q = normalizedQuery.value
  return catalog.value.fanworks.filter((work) => {
    const collName = work.collection || '独立作品'
    if (activeCollection.value !== 'all' && collName !== activeCollection.value) return false
    if (activePlatform.value !== 'all' && work.platform !== activePlatform.value) return false
    if (!q) return true
    const haystack = [
      work.title,
      work.author ?? '',
      work.platform,
      collName,
    ].join(' ').toLowerCase()
    return haystack.includes(q)
  })
})

const activeImage = computed(() => {
  const imgs = activeCharacter.value?.images ?? []
  return imgs[activeImageIndex.value] ?? imgs[0] ?? null
})

function coverImage(ch: AiNiangCharacter) {
  return ch.images.find(img => img.variant === '立绘') ?? ch.images[0] ?? null
}

function uniqueVariants(ch: AiNiangCharacter) {
  return [...new Set(ch.images.map(img => img.variant))].slice(0, 4)
}

function openCharacter(ch: AiNiangCharacter) {
  activeCharacter.value = ch
  const portraitIndex = ch.images.findIndex(img => img.variant === '立绘')
  activeImageIndex.value = portraitIndex >= 0 ? portraitIndex : 0
  detailOpen.value = true
}

function buildCharacterPromptText(ch: AiNiangCharacter) {
  const parts = [`二次元拟人化女性角色「${ch.name}」`]
  if (ch.tagline) parts.push(`核心特色：${ch.tagline}`)
  if (ch.appearanceFeatures.length) parts.push(`外观特征：${ch.appearanceFeatures.join('、')}`)
  const head = parts.join('，') + '。'
  return ch.intro ? `${head}\n${ch.intro}` : head
}

async function copyPrompt(ch: AiNiangCharacter) {
  try {
    await navigator.clipboard.writeText(buildCharacterPromptText(ch))
    notify({ status: 'success', title: `已复制「${ch.name}」设定提示词` })
  } catch {
    notify({ status: 'error', title: '复制失败，请手动复制文本' })
  }
}

/** 将所选 AI 娘角色（及当前预览的立绘/三视图/设定图）送入 AI 角色合成台人像槽位 */
async function sendToStudio(ch: AiNiangCharacter, image?: AiNiangImage | null) {
  if (sendingToStudio.value) return
  const pickedImg = image ?? coverImage(ch)
  if (!ch.refItemId || !pickedImg) {
    notify({ status: 'error', title: '该角色暂未关联人像库素材' })
    return
  }
  sendingToStudio.value = true
  try {
    const refItem = await $fetch<ReferenceItem>(`/api/v1/references/${ch.refItemId}`, { query: { safe: true } })
    pickSlot(refItem, pickedImg.url)
    detailOpen.value = false
    notify({
      status: 'success',
      title: `已将「${ch.name}」送入合成台`,
      description: `已载入 ${pickedImg.variant} 到人像槽位，可直接搭配服装与姿势。`,
      duration: 4200,
    })
    await navigateTo('/references/studio')
  } catch {
    notify({ status: 'error', title: '送入合成台失败，请稍后重试' })
  } finally {
    sendingToStudio.value = false
  }
}
</script>

<template>
  <section class="mx-auto flex w-full max-w-[1440px] flex-col gap-4">
    <!-- 顶部全家福全景横幅 + 筛选工具条 -->
    <UiCard class="overflow-hidden">
      <div class="group relative w-full overflow-hidden bg-[#1a1310]">
        <!-- 紧凑全景高度裁掉多余天花板与地面，保留左右全部 18 位角色及上半身完整露脸 -->
        <button type="button"
                class="block w-full cursor-zoom-in text-left focus-visible:outline-none"
                aria-label="放大查看 AI 娘化全家福大图"
                @click="bannerLightboxOpen = true">
          <img src="/images/ai-niang-family-banner.jpg"
               alt="AI 娘化全家福"
               class="block h-[195px] w-full object-cover object-[center_48%] transition-transform duration-500 group-hover:scale-[1.015] sm:h-[220px] lg:h-[240px]">
        </button>

        <!-- 仅在顶部窄边缘与底部桌布下沿叠加柔和暗角，中段 18 位角色保持完全通透明亮 -->
        <div class="pointer-events-none absolute inset-x-0 top-0 h-12 bg-gradient-to-b from-black/45 to-transparent" />
        <div class="pointer-events-none absolute inset-x-0 bottom-0 h-20 bg-gradient-to-t from-black/82 via-black/40 to-transparent sm:h-22" />

        <!-- 顶部角标 + 放大按钮 -->
        <div class="pointer-events-none absolute inset-x-3 top-2.5 flex items-center justify-between gap-2 sm:inset-x-4 sm:top-3">
          <span class="inline-flex items-center gap-1.5 rounded-full border border-white/20 bg-black/45 px-2.5 py-0.5 text-[11px] font-medium text-white/95 backdrop-blur-sm">
            <Bot class="size-3.5 text-amber-200" aria-hidden="true" />
            AI 娘化全家福 · 特别专题
          </span>
          <button type="button"
                  class="pointer-events-auto inline-flex items-center gap-1 rounded-full border border-white/20 bg-black/45 px-2.5 py-0.5 text-[11px] font-medium text-white/90 backdrop-blur-sm transition-colors hover:bg-black/65 hover:text-white"
                  @click="bannerLightboxOpen = true">
            <Maximize2 class="size-3" aria-hidden="true" /> 放大欣赏
          </button>
        </div>

        <!-- 底部单行紧凑标题、统计胶囊与快捷入口（紧贴桌布下沿，绝不遮挡人物） -->
        <div class="pointer-events-none absolute inset-x-3 bottom-2.5 flex flex-wrap items-center justify-between gap-2.5 sm:inset-x-4 sm:bottom-3">
          <div class="flex min-w-0 flex-wrap items-center gap-2">
            <h1 class="text-base font-bold tracking-tight text-white drop-shadow-sm sm:text-xl">AI 娘化档案库</h1>
            <span class="rounded-full border border-white/25 bg-white/15 px-2 py-0.5 text-[11px] font-medium text-white backdrop-blur-sm">
              {{ catalog.characterCount }} 位角色 · {{ catalog.imageCount }} 张设定图
            </span>
            <span class="hidden rounded-full border border-white/20 bg-black/35 px-2 py-0.5 text-[11px] text-white/90 backdrop-blur-sm sm:inline-flex">
              {{ catalog.fanworkCount }} 篇二创合集
            </span>
          </div>

          <div class="pointer-events-auto flex shrink-0 flex-wrap items-center gap-2">
            <UiButton to="/references/portrait" variant="outline" size="sm"
                      class="h-7 gap-1 border-white/30 bg-black/40 px-2.5 text-xs text-white backdrop-blur-sm hover:bg-white/20 hover:text-white">
              <UserRound class="size-3.5" aria-hidden="true" /> 逛人像颜值库
            </UiButton>
            <UiButton to="/references/studio" size="sm" class="h-7 gap-1 px-2.5 text-xs shadow-sm">
              <Sparkles class="size-3.5" aria-hidden="true" /> 打开 AI 合成台
            </UiButton>
          </div>
        </div>
      </div>

      <!-- 切换标签 + 搜索框 + 快捷筛选 -->
      <div class="p-4 sm:px-5 sm:py-3.5">
        <div class="flex flex-wrap items-center justify-between gap-3">
          <div class="flex flex-wrap items-center gap-2.5">
            <UiSegmentedControl v-model="activeTab" label="专题分类" :options="tabOptions" />

            <div v-if="activeTab === 'characters'" class="flex flex-wrap items-center gap-1.5">
              <button v-for="opt in [
                        { value: 'all', label: '全部角色' },
                        { value: '三视图', label: '含三视图' },
                        { value: '设定图', label: '含设定图' },
                        { value: '壁纸', label: '含壁纸' },
                      ]"
                      :key="opt.value"
                      type="button"
                      class="rounded-full border px-2.5 py-1 text-xs transition-colors"
                      :class="variantFilter === opt.value
                        ? 'border-primary/40 bg-primary/10 font-medium text-primary'
                        : 'border-border bg-background text-muted-foreground hover:text-foreground'"
                      @click="variantFilter = opt.value as typeof variantFilter">
                {{ opt.label }}
              </button>
            </div>

            <div v-else class="flex flex-wrap items-center gap-1.5">
              <button v-for="plat in [
                        { value: 'all', label: '全部平台' },
                        { value: '哔哩哔哩', label: '哔哩哔哩' },
                        { value: 'X', label: 'X' },
                      ]"
                      :key="plat.value"
                      type="button"
                      class="rounded-full border px-2.5 py-1 text-xs transition-colors"
                      :class="activePlatform === plat.value
                        ? 'border-primary/40 bg-primary/10 font-medium text-primary'
                        : 'border-border bg-background text-muted-foreground hover:text-foreground'"
                      @click="activePlatform = plat.value as typeof activePlatform">
                {{ plat.label }}
              </button>
            </div>
          </div>

          <div class="relative w-full sm:w-64">
            <Search class="pointer-events-none absolute left-2.5 top-1/2 size-3.5 -translate-y-1/2 text-muted-foreground" aria-hidden="true" />
            <UiInput v-model="searchQuery"
                     class="h-8 w-full pl-8 pr-7 text-xs"
                     :placeholder="activeTab === 'characters' ? '搜索角色名、模型、外观特征…' : '搜索二创标题、作者、合集…'" />
            <button v-if="searchQuery" type="button"
                    class="absolute right-2 top-1/2 -translate-y-1/2 text-muted-foreground hover:text-foreground"
                    aria-label="清空搜索"
                    @click="searchQuery = ''">
              <X class="size-3.5" aria-hidden="true" />
            </button>
          </div>
        </div>

        <!-- 二创合集胶囊栏 -->
        <div v-if="activeTab === 'fanworks' && catalog.collections.length" class="mt-3 flex flex-wrap items-center gap-1.5">
          <button type="button"
                  class="rounded-full border px-2.5 py-0.5 text-xs transition-colors"
                  :class="activeCollection === 'all'
                    ? 'border-primary bg-primary text-primary-foreground'
                    : 'border-border bg-muted/40 text-muted-foreground hover:text-foreground'"
                  @click="activeCollection = 'all'">
            全部合集 ({{ catalog.fanworkCount }})
          </button>
          <button v-for="coll in catalog.collections"
                  :key="coll.name"
                  type="button"
                  class="rounded-full border px-2.5 py-0.5 text-xs transition-colors"
                  :class="activeCollection === coll.name
                    ? 'border-primary bg-primary text-primary-foreground'
                    : 'border-border bg-muted/40 text-muted-foreground hover:text-foreground'"
                  @click="activeCollection = coll.name">
            {{ coll.name }} ({{ coll.count }})
          </button>
        </div>
      </div>
    </UiCard>

    <!-- 加载失败兜底 -->
    <UiCard v-if="error && !catalog.characterCount" class="flex flex-col items-center justify-center gap-3 p-10 text-center">
      <p class="text-sm text-muted-foreground">AI 娘化专题数据加载失败，请稍后重试。</p>
      <UiButton type="button" variant="outline" size="sm" @click="refresh()">重新加载</UiButton>
    </UiCard>

    <!-- 角色档案网格 -->
    <template v-else-if="activeTab === 'characters'">
      <UiCard v-if="status === 'pending' && !catalog.characters.length" class="p-10 text-center text-sm text-muted-foreground">
        正在加载 AI 娘化角色档案…
      </UiCard>
      <UiCard v-else-if="!filteredCharacters.length" class="flex flex-col items-center gap-2 p-10 text-center">
        <p class="text-sm text-muted-foreground">没有找到匹配的角色档案</p>
        <UiButton type="button" variant="outline" size="sm" @click="searchQuery = ''; variantFilter = 'all'">重置筛选</UiButton>
      </UiCard>
      <div v-else class="grid grid-cols-2 gap-3.5 sm:grid-cols-3 lg:grid-cols-4 xl:grid-cols-5">
        <article v-for="ch in filteredCharacters" :key="ch.id"
                 class="group flex flex-col overflow-hidden rounded-xl border border-border bg-card transition-all hover:-translate-y-0.5 hover:border-primary/45 hover:shadow-md">
          <button type="button"
                  class="relative aspect-[3/4] w-full overflow-hidden bg-muted/35 text-left"
                  @click="openCharacter(ch)">
            <img v-if="coverImage(ch)"
                 :src="coverImage(ch)!.url"
                 :alt="ch.name"
                 loading="lazy"
                 referrerpolicy="no-referrer"
                 class="size-full object-cover object-top transition-transform duration-300 group-hover:scale-[1.03]">
            <div class="pointer-events-none absolute inset-x-0 bottom-0 h-20 bg-gradient-to-t from-black/60 via-black/20 to-transparent" />
            <div class="absolute left-2 top-2 flex flex-wrap gap-1">
              <span class="inline-flex items-center gap-1 rounded-full bg-black/55 px-2 py-0.5 text-[11px] font-medium text-white backdrop-blur-xs">
                <Images class="size-3" aria-hidden="true" /> {{ ch.images.length }} 图
              </span>
            </div>
            <div class="absolute inset-x-2.5 bottom-2 flex items-end justify-between gap-2 text-white">
              <div class="min-w-0">
                <h2 class="truncate text-sm font-semibold leading-tight">{{ ch.name }}</h2>
                <p v-if="ch.tagline" class="mt-0.5 truncate text-[11px] text-white/85">{{ ch.tagline }}</p>
              </div>
            </div>
          </button>

          <div class="flex flex-1 flex-col gap-2 p-3">
            <div class="flex flex-wrap items-center gap-1">
              <span v-for="v in uniqueVariants(ch)" :key="v"
                    class="rounded bg-muted px-1.5 py-0.5 text-[10px] text-muted-foreground">
                {{ v }}
              </span>
            </div>
            <p class="line-clamp-2 text-[11px] leading-relaxed text-muted-foreground">
              {{ ch.appearanceFeatures.length ? ch.appearanceFeatures.join(' · ') : ch.intro || ch.model }}
            </p>
            <div class="mt-auto flex items-center justify-between gap-1.5 pt-1">
              <span class="truncate text-[11px] text-muted-foreground" :title="ch.model">{{ ch.model }}</span>
              <UiButton type="button" size="sm" variant="secondary"
                        class="h-7 shrink-0 gap-1 px-2 text-[11px] font-medium text-primary hover:bg-primary hover:text-primary-foreground"
                        :disabled="sendingToStudio || !ch.refItemId"
                        @click="sendToStudio(ch)">
                <Sparkles class="size-3" aria-hidden="true" /> 进合成台
              </UiButton>
            </div>
          </div>
        </article>
      </div>
    </template>

    <!-- 二创合集网格 -->
    <template v-else>
      <UiCard v-if="!filteredFanworks.length" class="flex flex-col items-center gap-2 p-10 text-center">
        <p class="text-sm text-muted-foreground">没有找到匹配的二创作品</p>
        <UiButton type="button" variant="outline" size="sm"
                  @click="searchQuery = ''; activeCollection = 'all'; activePlatform = 'all'">
          重置筛选
        </UiButton>
      </UiCard>
      <div v-else class="grid gap-3 sm:grid-cols-2 lg:grid-cols-3">
        <a v-for="work in filteredFanworks" :key="work.id"
           :href="work.url" target="_blank" rel="noopener noreferrer"
           class="group flex flex-col justify-between gap-3 rounded-xl border border-border bg-card p-4 transition-all hover:-translate-y-0.5 hover:border-primary/45 hover:shadow-sm">
          <div class="space-y-2">
            <div class="flex flex-wrap items-center justify-between gap-2">
              <div class="flex flex-wrap items-center gap-1.5">
                <UiBadge :variant="work.platform === '哔哩哔哩' ? 'secondary' : 'outline'" class="px-2 py-0 text-[11px]">
                  <Film v-if="work.platform === '哔哩哔哩'" class="mr-1 size-3" aria-hidden="true" />
                  {{ work.platform }}
                </UiBadge>
                <span class="rounded-full bg-muted px-2 py-0.5 text-[11px] text-muted-foreground">
                  {{ work.collection || '独立作品' }}
                </span>
              </div>
              <span v-if="work.date" class="text-[11px] tabular-nums text-muted-foreground">{{ work.date }}</span>
            </div>
            <h2 class="line-clamp-2 text-sm font-medium leading-snug text-foreground group-hover:text-primary">
              {{ work.title }}
            </h2>
          </div>

          <div class="flex items-center justify-between gap-2 border-t border-border/60 pt-2.5 text-xs text-muted-foreground">
            <span class="truncate">作者：{{ work.author || '未知' }}</span>
            <span class="inline-flex shrink-0 items-center gap-1 font-medium text-primary">
              {{ work.platform === '哔哩哔哩' ? '去 B 站观看' : '查看原帖' }}
              <ExternalLink class="size-3" aria-hidden="true" />
            </span>
          </div>
        </a>
      </div>
    </template>

    <!-- 角色详情弹窗（多图切换 + 完整档案 + 一键送入合成台） -->
    <UiDialog v-model:open="detailOpen"
              :title="activeCharacter ? `${activeCharacter.name} · 角色档案` : '角色档案'"
              description="查看角色立绘、三视图、设定图与壁纸，并可一键将当前图片送入 AI 角色合成台"
              wide>
      <div v-if="activeCharacter" class="grid gap-5 md:grid-cols-12">
        <!-- 左侧：多图预览与切换 -->
        <div class="flex flex-col gap-3 md:col-span-7">
          <div class="relative flex aspect-[4/3] w-full items-center justify-center overflow-hidden rounded-xl border border-border bg-muted/35 sm:aspect-[16/11]">
            <img v-if="activeImage"
                 :src="activeImage.url"
                 :alt="activeImage.title"
                 referrerpolicy="no-referrer"
                 class="max-h-full max-w-full object-contain p-2">
            <div v-if="activeImage" class="absolute left-2.5 top-2.5 flex flex-wrap items-center gap-1.5">
              <UiBadge variant="secondary" class="bg-background/85 text-[11px] backdrop-blur-xs">
                {{ activeImage.variant }}
              </UiBadge>
              <span v-if="activeImage.width && activeImage.height"
                    class="rounded bg-black/55 px-1.5 py-0.5 text-[10px] tabular-nums text-white">
                {{ activeImage.width }}×{{ activeImage.height }}
              </span>
            </div>
            <a v-if="activeImage"
               :href="activeImage.url" target="_blank" rel="noopener noreferrer"
               class="absolute bottom-2.5 right-2.5 inline-flex items-center gap-1 rounded-md bg-background/90 px-2 py-1 text-[11px] font-medium text-foreground shadow-xs backdrop-blur-xs hover:text-primary">
              <ExternalLink class="size-3" aria-hidden="true" /> 查看原图
            </a>
          </div>

          <div v-if="activeCharacter.images.length > 1" class="flex gap-2 overflow-x-auto pb-1">
            <button v-for="(img, idx) in activeCharacter.images" :key="img.id"
                    type="button"
                    class="group relative flex w-20 shrink-0 flex-col overflow-hidden rounded-lg border bg-muted/30 transition-all"
                    :class="idx === activeImageIndex
                      ? 'border-primary ring-2 ring-primary/25'
                      : 'border-border opacity-75 hover:opacity-100'"
                    @click="activeImageIndex = idx">
              <img :src="img.url" :alt="img.title" loading="lazy" referrerpolicy="no-referrer"
                   class="h-16 w-full object-cover object-top">
              <span class="truncate bg-card px-1 py-0.5 text-center text-[10px] text-muted-foreground">
                {{ img.variant }}
              </span>
            </button>
          </div>
        </div>

        <!-- 右侧：角色设定信息与操作 -->
        <div class="flex flex-col gap-3.5 md:col-span-5">
          <div class="space-y-1.5">
            <div class="flex flex-wrap items-center gap-2">
              <h2 class="text-lg font-semibold">{{ activeCharacter.name }}</h2>
              <UiBadge variant="outline" class="text-[11px]">{{ activeCharacter.model }}</UiBadge>
            </div>
            <p v-if="activeCharacter.tagline" class="text-xs font-medium text-primary">{{ activeCharacter.tagline }}</p>
            <div v-if="activeCharacter.aliases.length" class="flex flex-wrap items-center gap-1 pt-0.5 text-[11px] text-muted-foreground">
              <span>别名：</span>
              <span v-for="alias in activeCharacter.aliases" :key="alias"
                    class="rounded bg-muted px-1.5 py-0.5">{{ alias }}</span>
            </div>
          </div>

          <p v-if="activeCharacter.intro" class="text-xs leading-relaxed text-foreground/90">
            {{ activeCharacter.intro }}
          </p>
          <p v-if="activeCharacter.note" class="rounded-lg bg-muted/50 px-3 py-2 text-[11px] leading-relaxed text-muted-foreground">
            {{ activeCharacter.note }}
          </p>

          <div v-if="activeCharacter.appearanceFeatures.length" class="space-y-1.5">
            <span class="text-xs font-medium text-foreground">外观特征</span>
            <div class="flex flex-wrap gap-1.5">
              <UiBadge v-for="feat in activeCharacter.appearanceFeatures" :key="feat" variant="secondary" class="text-[11px] font-normal">
                {{ feat }}
              </UiBadge>
            </div>
          </div>

          <div class="space-y-1 border-t border-border pt-3 text-[11px] text-muted-foreground">
            <div v-if="activeCharacter.creator">原作 / 画师：{{ activeCharacter.creator }}</div>
            <div v-if="activeImage?.author && activeImage.author !== activeCharacter.creator">当前图画师：{{ activeImage.author }}</div>
            <div v-if="activeCharacter.originLinks.length || activeCharacter.profileUrl" class="flex flex-wrap items-center gap-2 pt-1">
              <a v-for="link in activeCharacter.originLinks" :key="link.url"
                 :href="link.url" target="_blank" rel="noopener noreferrer"
                 class="inline-flex items-center gap-1 text-primary hover:underline">
                {{ link.label }} <ExternalLink class="size-3" aria-hidden="true" />
              </a>
              <a v-if="activeCharacter.profileUrl"
                 :href="activeCharacter.profileUrl" target="_blank" rel="noopener noreferrer"
                 class="inline-flex items-center gap-1 text-primary hover:underline">
                原始档案页 <ExternalLink class="size-3" aria-hidden="true" />
              </a>
            </div>
          </div>

          <div class="mt-auto flex flex-wrap gap-2 pt-2">
            <UiButton type="button" class="flex-1 gap-1.5"
                      :disabled="sendingToStudio || !activeCharacter.refItemId"
                      @click="sendToStudio(activeCharacter, activeImage)">
              <Sparkles class="size-4" aria-hidden="true" />
              {{ sendingToStudio ? '正在载入…' : `用当前${activeImage?.variant || '图片'}进合成台` }}
            </UiButton>
            <UiButton type="button" variant="outline" class="gap-1.5" @click="copyPrompt(activeCharacter)">
              <Copy class="size-3.5" aria-hidden="true" /> 复制设定词
            </UiButton>
          </div>
        </div>
      </div>
    </UiDialog>

    <!-- 全家福高清大图预览弹窗 -->
    <UiDialog v-model:open="bannerLightboxOpen"
              title="AI 娘化全家福"
              description="全员 18 位 AI 娘化角色全景合照"
              wide>
      <div class="overflow-hidden rounded-xl border border-border bg-[#1a1310]">
        <img src="/images/ai-niang-family-banner.jpg"
             alt="AI 娘化全家福高清大图"
             class="block max-h-[75vh] w-full object-contain">
      </div>
    </UiDialog>
  </section>
</template>

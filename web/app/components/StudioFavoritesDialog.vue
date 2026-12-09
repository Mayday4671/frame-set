<script setup lang="ts">
import { Bookmark, Check, ExternalLink, Search, Sparkles, Trash2 } from '@lucide/vue'
import { useToastManager } from 'reka-ui'
import type { ReferenceItem, ReferenceLibrary, SavedCharacterRecipe } from '~/types/reference'

export type StudioFavoritesTab = 'recipes' | ReferenceLibrary

/**
 * AI 角色合成台「我的收藏」选择器弹窗。
 * 采用「顶部固定分类与搜索 + 中部独立滚动网格 + 底部实时三槽配方装配条」三段式交互：
 * - 单类素材支持点击卡片连续装配（人像 → 服装 → 姿势），不自动关闭弹窗；
 * - 角色组合支持搜索筛选、二次确认防误删与一键套用回填。
 */
const open = defineModel<boolean>('open', { default: false })
const props = defineProps<{ initialTab?: StudioFavoritesTab }>()
const emit = defineEmits<{
  pickReference: [item: ReferenceItem, imageUrl: string]
  applyRecipe: [recipe: SavedCharacterRecipe]
}>()

const { safe, slots } = useReferenceRecipe()
const { items, recipes, busy, problem: favProblem, itemsByLibrary, favoriteImageUrl, toggleReference, deleteRecipe } = useReferenceFavorites()
const { add: notify } = useToastManager()
const activeTab = ref<StudioFavoritesTab>(props.initialTab ?? 'recipes')
const searchQuery = ref('')
const deletingRecipeId = ref<number | null>(null)
let deleteResetTimer: ReturnType<typeof setTimeout> | undefined

/** 重置角色组合删除二次确认状态 */
function resetDeleteConfirm() {
  deletingRecipeId.value = null
  if (deleteResetTimer) clearTimeout(deleteResetTimer)
  deleteResetTimer = undefined
}

onBeforeUnmount(resetDeleteConfirm)

watch([open, () => props.initialTab], ([isOpen, nextTab]) => {
  if (isOpen && nextTab) activeTab.value = nextTab
  if (!isOpen) {
    searchQuery.value = ''
    resetDeleteConfirm()
  }
})

watch(activeTab, () => {
  resetDeleteConfirm()
})

const tabOptions = computed(() => [
  { value: 'recipes', label: `角色组合 (${recipes.value.length})` },
  { value: 'portrait', label: `人像 (${itemsByLibrary('portrait').length})` },
  { value: 'costume', label: `服装 (${itemsByLibrary('costume').length})` },
  { value: 'pose', label: `姿势 (${itemsByLibrary('pose').length})` },
])

const neededIds = computed(() => {
  if (!open.value) return []
  const ids = new Set<number>()
  for (const item of items.value) {
    if (item.itemId > 0) ids.add(item.itemId)
  }
  for (const recipe of recipes.value) {
    if (recipe.portraitItemId && recipe.portraitItemId > 0) ids.add(recipe.portraitItemId)
    if (recipe.costumeItemId && recipe.costumeItemId > 0) ids.add(recipe.costumeItemId)
    if (recipe.poseItemId && recipe.poseItemId > 0) ids.add(recipe.poseItemId)
  }
  for (const library of characterReferenceOrder) {
    const slot = slots.value[library]
    if (slot && !slot.local && slot.id > 0) ids.add(slot.id)
  }
  return [...ids]
})

const fetchKey = computed(() => `studio-saved-refs:${safe.value}:${neededIds.value.join(',')}`)
const { data: resolvedItems, status, error: loadError, refresh: refreshSaved } = useLazyAsyncData(fetchKey, async (_app, { signal }) => {
  const ids = neededIds.value
  if (!ids.length) return [] as ReferenceItem[]
  const batches: Promise<ReferenceItem[]>[] = []
  for (let offset = 0; offset < ids.length; offset += 60) {
    batches.push($fetch<ReferenceItem[]>('/api/v1/references/saved', {
      query: { ids: ids.slice(offset, offset + 60).join(','), safe: safe.value },
      signal,
    }))
  }
  return (await Promise.all(batches)).flat()
}, { server: false, default: () => [] })

const byId = computed(() => new Map(resolvedItems.value.map(item => [item.id, item])))
const normalizedQuery = computed(() => searchQuery.value.trim().toLowerCase())

const currentLibraryItems = computed(() => {
  if (activeTab.value === 'recipes') return []
  const keyword = normalizedQuery.value
  return itemsByLibrary(activeTab.value)
    .map(fav => {
      const item = byId.value.get(fav.itemId)
      if (!item) return null
      const preferredUrl = fav.imageUrl || favoriteImageUrl(item.id)
      const image = item.images.find(img => img.url === preferredUrl) ?? item.images[0]
      return image ? { item, image } : null
    })
    .filter((entry): entry is { item: ReferenceItem; image: ReferenceItem['images'][number] } => Boolean(entry))
    .filter(({ item }) => {
      if (!keyword) return true
      const haystack = [
        item.title,
        item.externalId,
        item.source.name,
        ...item.facets.map(facet => facet.label),
      ].join(' ').toLowerCase()
      return haystack.includes(keyword)
    })
})

const filteredRecipes = computed(() => {
  const keyword = normalizedQuery.value
  if (!keyword) return recipes.value
  return recipes.value.filter(recipe => {
    const slotTitles = [recipe.portraitItemId, recipe.costumeItemId, recipe.poseItemId]
      .map(id => (id ? byId.value.get(id)?.title ?? '' : ''))
    const haystack = [
      recipe.name,
      styleLabel(recipe.styleKey),
      recipe.customPrompt ?? '',
      ...slotTitles,
    ].join(' ').toLowerCase()
    return haystack.includes(keyword)
  })
})

const assemblySlots = computed(() => characterReferenceOrder.map(library => {
  const meta = getReferenceLibrary(library)
  const slot = slots.value[library]
  const resolved = slot && !slot.local ? byId.value.get(slot.id) : undefined
  const thumb = slot
    ? (slot.local?.dataUrl || resolveThumb(slot.id, slot.imageUrl) || slot.imageUrl)
    : null
  return {
    key: library,
    short: meta.short,
    title: slot?.local?.name ?? resolved?.title ?? (slot ? `已选${meta.short}` : `待选${meta.short}`),
    thumb,
    filled: Boolean(slot),
  }
}))

const selectedSlotCount = computed(() => assemblySlots.value.filter(slot => slot.filled).length)

/** 按素材 ID 与首选 URL 解析列表卡片缩略图地址 */
function resolveThumb(itemId: number | null, preferredUrl: string | null) {
  if (!itemId) return null
  const item = byId.value.get(itemId)
  if (!item) return preferredUrl
  const image = item.images.find(img => img.url === preferredUrl) ?? item.images[0]
  return image?.thumbnailUrl || image?.url || preferredUrl
}

/** 提取单类收藏卡片的简短副标签（如风格/类型/视角） */
function itemSubtitle(item: ReferenceItem) {
  if (item.library === 'portrait') {
    return item.facets.find(f => f.group === 'type')?.label
      ?? item.facets.find(f => f.group === 'hair-length')?.label
      ?? item.source.name
  }
  if (item.library === 'costume') {
    return item.facets.find(f => f.group === 'category')?.label ?? item.source.name
  }
  const parts = [
    item.facets.find(f => f.group === 'body')?.label,
    item.facets.find(f => f.group === 'action')?.label,
  ].filter(Boolean)
  return parts.join(' · ') || item.source.name
}

/** 将画风预设编码转换为中文展示名称 */
function styleLabel(styleKey: string) {
  return characterStylePresets.find(preset => preset.value === styleKey)?.label ?? '写实人像'
}

/** 格式化组合创建时间为 `MM-DD HH:mm` */
function formatDate(iso: string) {
  return iso ? iso.replace('T', ' ').slice(5, 16) : ''
}

/** 判断某条收藏参考图是否正被当前合成台对应槽位选中 */
function isPicked(item: ReferenceItem, imageUrl: string) {
  return slots.value[item.library]?.id === item.id && slots.value[item.library]?.imageUrl === imageUrl
}

/** 选中单条收藏参考图填入对应槽位（保持弹窗打开以支持连续装配三槽） */
function chooseReference(item: ReferenceItem, imageUrl: string) {
  emit('pickReference', item, imageUrl)
}

/** 套用已保存的角色组合并关闭弹窗 */
function chooseRecipe(recipe: SavedCharacterRecipe) {
  emit('applyRecipe', recipe)
  open.value = false
}

/** 取消收藏单条参考素材 */
async function removeFavorite(item: ReferenceItem) {
  const result = await toggleReference(item)
  if (result === 'removed') notify({ status: 'default', title: '已取消收藏' })
  else if (!result) notify({ status: 'error', title: favProblem.value || '取消收藏失败，请重试' })
}

/** 二次点击确认删除单条已保存的角色组合，防止误点直接删除 */
async function requestDeleteRecipe(recipe: SavedCharacterRecipe) {
  if (deletingRecipeId.value !== recipe.id) {
    resetDeleteConfirm()
    deletingRecipeId.value = recipe.id
    deleteResetTimer = setTimeout(resetDeleteConfirm, 3500)
    return
  }
  resetDeleteConfirm()
  if (await deleteRecipe(recipe.id)) notify({ status: 'default', title: '已删除角色组合' })
  else notify({ status: 'error', title: favProblem.value || '删除角色组合失败，请重试' })
}
</script>

<template>
  <UiDialog v-model:open="open" title="我的收藏与角色组合"
            description="点击素材卡片可直接连续装配人像、服装与姿势，或一键套用已收藏的角色组合"
            wide panel-class="studio-favorites-dialog">
    <template #decoration>
      <InspiraBorderBeam :size="260" :duration="14" :border-width="1.5"
                         color-from="#5551b7" color-to="#a855f7" class="opacity-65" />
    </template>

    <div class="studio-fav-shell">
      <!-- 1. 顶部固定区：标题 + 分类 Tabs + 关键词搜索 -->
      <header class="studio-fav-header">
        <div class="pr-10">
          <div class="flex items-center gap-2">
            <span class="grid size-7 place-items-center rounded-lg bg-accent text-primary">
              <Bookmark class="size-4" fill="currentColor" aria-hidden="true" />
            </span>
            <h2 class="text-base font-semibold tracking-tight text-foreground sm:text-lg">我的收藏与角色组合</h2>
          </div>
          <p class="mt-1 text-xs text-muted-foreground">
            点击单类素材卡片可连续装配三槽，无需反复关闭弹窗；底部实时预览当前配方。
          </p>
        </div>

        <div class="studio-fav-toolbar">
          <UiSegmentedControl v-model="activeTab" :options="tabOptions" label="收藏分类"
                              class="max-w-full overflow-x-auto" />
          <div class="studio-fav-search">
            <Search class="pointer-events-none size-3.5 shrink-0 text-muted-foreground" aria-hidden="true" />
            <UiSearchInput v-model="searchQuery"
                           :placeholder="activeTab === 'recipes' ? '搜索组合名称或画风…' : `搜索收藏${getReferenceLibrary(activeTab).short}标题…`"
                           aria-label="搜索我的收藏"
                           class="min-w-0 flex-1"
                           input-class="bg-transparent text-xs text-foreground outline-none placeholder:text-muted-foreground" />
          </div>
        </div>
      </header>

      <!-- 2. 中部独立滚动区：角色组合 / 单类素材网格 -->
      <div class="studio-fav-body">
        <div v-if="status === 'pending' && neededIds.length && !resolvedItems.length"
             class="grid grid-cols-2 gap-4 sm:grid-cols-3 lg:grid-cols-4">
          <ShadcnSkeleton v-for="idx in 8" :key="idx" class="aspect-[3/4] rounded-xl" aria-hidden="true" />
        </div>

        <UiEmptyState v-else-if="loadError && neededIds.length && !resolvedItems.length" class="py-12" role="alert">
          <Bookmark class="size-6" aria-hidden="true" />
          <h3>收藏素材加载失败</h3>
          <p class="text-xs text-muted-foreground">请检查网络连接后重试。</p>
          <UiButton type="button" size="sm" variant="outline" @click="refreshSaved()">重新加载</UiButton>
        </UiEmptyState>

        <!-- 已收藏角色组合 -->
        <template v-else-if="activeTab === 'recipes'">
          <div v-if="filteredRecipes.length" class="grid gap-4 sm:grid-cols-2">
            <article v-for="recipe in filteredRecipes" :key="recipe.id" class="studio-fav-recipe-card">
              <InspiraGlowBorder class="studio-fav-card-glow" :border-radius="12" :border-width="1.5" :duration="3.5" randomize />
              <div class="grid grid-cols-3 gap-2">
                <div v-for="slot in [
                  { key: 'portrait', label: '人像', src: resolveThumb(recipe.portraitItemId, recipe.portraitImageUrl) },
                  { key: 'costume', label: '服装', src: resolveThumb(recipe.costumeItemId, recipe.costumeImageUrl) },
                  { key: 'pose', label: '姿势', src: resolveThumb(recipe.poseItemId, recipe.poseImageUrl) },
                ]" :key="slot.key" class="studio-fav-recipe-thumb" :data-kind="slot.key" :data-empty="!slot.src">
                  <img v-if="slot.src" :src="slot.src" :alt="slot.label"
                       :class="slot.key === 'portrait' ? 'size-full object-cover object-top' : 'size-full object-contain p-1'"
                       loading="lazy" referrerpolicy="no-referrer">
                  <span v-else class="text-[11px] text-muted-foreground">未选{{ slot.label }}</span>
                </div>
              </div>

              <div class="flex items-start justify-between gap-2">
                <div class="min-w-0">
                  <p class="truncate text-sm font-semibold text-foreground" :title="recipe.name">{{ recipe.name }}</p>
                  <div class="mt-1.5 flex flex-wrap items-center gap-1.5 text-[11px] text-muted-foreground">
                    <UiBadge variant="secondary" class="px-1.5 py-0 text-[10px] font-medium">{{ styleLabel(recipe.styleKey) }}</UiBadge>
                    <UiBadge v-if="recipe.customPrompt" variant="outline" class="px-1.5 py-0 text-[10px]">含自定义提示词</UiBadge>
                    <span class="tabular-nums">{{ formatDate(recipe.updatedAt) }}</span>
                  </div>
                </div>
                <UiButton type="button"
                          :variant="deletingRecipeId === recipe.id ? 'destructive' : 'ghost'"
                          :size="deletingRecipeId === recipe.id ? 'sm' : 'icon'"
                          :class="deletingRecipeId === recipe.id ? 'h-7 shrink-0 px-2 text-[11px]' : 'size-7 shrink-0 text-muted-foreground hover:text-destructive'"
                          :disabled="busy"
                          :aria-label="deletingRecipeId === recipe.id ? `再次点击确认删除组合 ${recipe.name}` : `删除组合 ${recipe.name}`"
                          :title="deletingRecipeId === recipe.id ? '再次点击确认删除' : '删除组合'"
                          @click="requestDeleteRecipe(recipe)">
                  <Trash2 class="size-3.5" aria-hidden="true" />
                  <span v-if="deletingRecipeId === recipe.id">确认删除</span>
                </UiButton>
              </div>

              <UiButton type="button" size="sm" class="mt-auto h-8 w-full text-xs" @click="chooseRecipe(recipe)">
                <Sparkles class="size-3.5" aria-hidden="true" /> 一键套用组合
              </UiButton>
            </article>
          </div>
          <UiEmptyState v-else-if="normalizedQuery" class="py-12">
            <Search class="size-6" aria-hidden="true" />
            <h3>未找到匹配的收藏组合</h3>
            <p class="text-xs text-muted-foreground">换个关键词试试，或清空搜索查看全部角色组合。</p>
            <UiButton type="button" size="sm" variant="outline" @click="searchQuery = ''">清空搜索</UiButton>
          </UiEmptyState>
          <UiEmptyState v-else-if="itemsByLibrary(activeTab).length > 0" class="py-12">
            <Bookmark class="size-6" aria-hidden="true" />
            <h3>已收藏的{{ getReferenceLibrary(activeTab).short }}当前不可见</h3>
            <p class="text-xs text-muted-foreground">这些素材可能已下架，或因已开启「安全模式」而被自动隐藏。</p>
          </UiEmptyState>
          <UiEmptyState v-else class="py-12">
            <Bookmark class="size-6" aria-hidden="true" />
            <h3>还没有收藏的角色组合</h3>
            <p class="text-xs text-muted-foreground">在合成台搭配好人像、服装与姿势后，点击「收藏组合」即可随时一键复用。</p>
          </UiEmptyState>
        </template>

        <!-- 单类参考素材（人像 / 服装 / 姿势） -->
        <template v-else>
          <div v-if="currentLibraryItems.length" class="grid grid-cols-2 gap-3.5 sm:grid-cols-3 lg:grid-cols-4">
            <article v-for="entry in currentLibraryItems" :key="entry.item.id"
                     class="studio-fav-card"
                     :data-picked="isPicked(entry.item, entry.image.url)">
              <InspiraGlowBorder class="studio-fav-card-glow" :border-radius="12" :border-width="1.5" :duration="3" randomize />
              <button type="button" class="studio-fav-card-trigger"
                      :aria-pressed="isPicked(entry.item, entry.image.url)"
                      :aria-label="(isPicked(entry.item, entry.image.url) ? '已选用 ' : '选用 ') + entry.item.title"
                      @click="chooseReference(entry.item, entry.image.url)">
                <div class="studio-fav-card-media" :data-kind="activeTab">
                  <img :src="entry.image.thumbnailUrl || entry.image.url" :alt="entry.item.title"
                       :class="activeTab === 'portrait' ? 'size-full object-cover object-top' : 'size-full object-contain p-1.5'"
                       loading="lazy" referrerpolicy="no-referrer">

                  <span v-if="isPicked(entry.item, entry.image.url)" class="studio-fav-picked-pill">
                    <Check class="size-3" aria-hidden="true" /> 当前已选
                  </span>
                  <span v-else class="studio-fav-pick-hint" aria-hidden="true">点击选用</span>
                </div>
                <div class="studio-fav-card-body">
                  <p class="line-clamp-2 text-xs font-semibold leading-snug text-foreground" :title="entry.item.title">
                    {{ entry.item.title }}
                  </p>
                  <p class="mt-auto truncate text-[11px] text-muted-foreground">{{ itemSubtitle(entry.item) }}</p>
                </div>
              </button>

              <!-- 收藏按钮：与参考图库卡片严格保持一致的 Bookmark 图标语义 -->
              <UiButton type="button" variant="ghost" size="icon"
                        class="studio-fav-bookmark-btn size-6 rounded-full border border-white/15 bg-primary text-primary-foreground shadow-sm backdrop-blur-xs hover:bg-primary/90 hover:text-primary-foreground [&_svg]:size-3"
                        :disabled="busy" aria-pressed="true"
                        :aria-label="'取消收藏 ' + entry.item.title" title="取消收藏"
                        @click.stop="removeFavorite(entry.item)">
                <Bookmark fill="currentColor" aria-hidden="true" />
              </UiButton>
            </article>
          </div>
          <UiEmptyState v-else-if="normalizedQuery" class="py-12">
            <Search class="size-6" aria-hidden="true" />
            <h3>没有匹配的收藏{{ getReferenceLibrary(activeTab).short }}</h3>
            <p class="text-xs text-muted-foreground">尝试其他标题关键词，或清空搜索查看全部收藏。</p>
            <UiButton type="button" size="sm" variant="outline" @click="searchQuery = ''">清空搜索</UiButton>
          </UiEmptyState>
          <UiEmptyState v-else-if="itemsByLibrary(activeTab).length > 0" class="py-12">
            <Bookmark class="size-6" aria-hidden="true" />
            <h3>已收藏的{{ getReferenceLibrary(activeTab).short }}当前不可见</h3>
            <p class="text-xs text-muted-foreground">这些素材可能已下架，或因已开启「安全模式」而被自动隐藏。</p>
          </UiEmptyState>
          <UiEmptyState v-else class="py-12">
            <Bookmark class="size-6" aria-hidden="true" />
            <h3>还没有收藏{{ getReferenceLibrary(activeTab).short }}</h3>
            <p class="text-xs text-muted-foreground">在图库卡片点击书签图标收藏常用素材后，即可在此快速挑选。</p>
            <UiButton :to="'/references/' + activeTab" size="sm" variant="outline" @click="open = false">
              前往{{ getReferenceLibrary(activeTab).navLabel }}
            </UiButton>
          </UiEmptyState>
        </template>
      </div>

      <!-- 3. 底部固定实时三槽配方装配条 -->
      <footer class="studio-fav-footer">
        <div class="studio-fav-assembly" role="group" aria-label="当前合成台配方槽位">
          <span class="hidden text-xs font-semibold text-muted-foreground md:inline">当前配方</span>
          <button v-for="slot in assemblySlots" :key="slot.key" type="button"
                  class="studio-fav-slot-pill"
                  :data-filled="slot.filled"
                  :data-active="activeTab === slot.key"
                  :title="`${slot.short}：${slot.title}（点击切换至${slot.short}收藏）`"
                  @click="activeTab = slot.key">
            <span class="studio-fav-slot-thumb">
              <img v-if="slot.thumb" :src="slot.thumb" :alt="slot.short"
                   :class="slot.key === 'portrait' ? 'size-full object-cover object-top' : 'size-full object-contain'"
                   referrerpolicy="no-referrer">
              <span v-else class="text-[10px] font-medium text-muted-foreground">空</span>
            </span>
            <span class="min-w-0 truncate text-xs font-medium">
              {{ slot.short }}<span class="hidden text-muted-foreground sm:inline">{{ slot.filled ? ' · 已选' : ' · 待选' }}</span>
            </span>
          </button>
        </div>

        <div class="flex shrink-0 items-center gap-2">
          <UiButton to="/favorites" variant="ghost" size="sm" class="h-8 gap-1 px-2.5 text-xs text-muted-foreground"
                    @click="open = false">
            <ExternalLink class="size-3.5" aria-hidden="true" />
            <span class="hidden sm:inline">管理全部收藏</span>
            <span class="sm:hidden">全部收藏</span>
          </UiButton>
          <UiButton type="button" size="sm" class="h-8 px-4 text-xs font-semibold" @click="open = false">
            完成选图 ({{ selectedSlotCount }}/3)
          </UiButton>
        </div>
      </footer>
    </div>
  </UiDialog>
</template>

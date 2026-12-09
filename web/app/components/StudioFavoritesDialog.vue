<script setup lang="ts">
import { Bookmark, Check, Sparkles, Trash2 } from '@lucide/vue'
import { useToastManager } from 'reka-ui'
import type { ReferenceItem, ReferenceLibrary, SavedCharacterRecipe } from '~/types/reference'

export type StudioFavoritesTab = 'recipes' | ReferenceLibrary

/**
 * AI 角色合成台「我的收藏」选择器弹窗。
 * 支持切换查看已收藏的角色组合（一键回填）及已收藏的人像、服装、姿势素材（单击选用入槽）。
 */
const open = defineModel<boolean>('open', { default: false })
const props = defineProps<{ initialTab?: StudioFavoritesTab }>()
const emit = defineEmits<{
  pickReference: [item: ReferenceItem, imageUrl: string]
  applyRecipe: [recipe: SavedCharacterRecipe]
}>()

const { safe, slots } = useReferenceRecipe()
const { items, recipes, busy, itemsByLibrary, favoriteImageUrl, toggleReference, deleteRecipe } = useReferenceFavorites()
const { add: notify } = useToastManager()
const activeTab = ref<StudioFavoritesTab>(props.initialTab ?? 'recipes')
watch([open, () => props.initialTab], ([isOpen, nextTab]) => {
  if (isOpen && nextTab) activeTab.value = nextTab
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
  for (const item of items.value) ids.add(item.itemId)
  for (const recipe of recipes.value) {
    if (recipe.portraitItemId) ids.add(recipe.portraitItemId)
    if (recipe.costumeItemId) ids.add(recipe.costumeItemId)
    if (recipe.poseItemId) ids.add(recipe.poseItemId)
  }
  return [...ids]
})

const fetchKey = computed(() => `studio-saved-refs:${safe.value}:${neededIds.value.join(',')}`)
const { data: resolvedItems, status } = useLazyAsyncData(fetchKey, async () => {
  const ids = neededIds.value
  if (!ids.length) return [] as ReferenceItem[]
  const batches: Promise<ReferenceItem[]>[] = []
  for (let offset = 0; offset < ids.length; offset += 60) {
    batches.push($fetch<ReferenceItem[]>('/api/v1/references/saved', {
      query: { ids: ids.slice(offset, offset + 60).join(','), safe: safe.value },
    }))
  }
  return (await Promise.all(batches)).flat()
}, { server: false, default: () => [] })

const byId = computed(() => new Map(resolvedItems.value.map(item => [item.id, item])))

const currentLibraryItems = computed(() => {
  if (activeTab.value === 'recipes') return []
  return itemsByLibrary(activeTab.value)
    .map(fav => {
      const item = byId.value.get(fav.itemId)
      if (!item) return null
      const preferredUrl = fav.imageUrl || favoriteImageUrl(item.id)
      const image = item.images.find(img => img.url === preferredUrl) ?? item.images[0]
      return image ? { item, image } : null
    })
    .filter((entry): entry is { item: ReferenceItem; image: ReferenceItem['images'][number] } => Boolean(entry))
})

/** 按素材 ID 与首选 URL 解析列表卡片缩略图地址 */
function resolveThumb(itemId: number | null, preferredUrl: string | null) {
  if (!itemId) return null
  const item = byId.value.get(itemId)
  if (!item) return preferredUrl
  const image = item.images.find(img => img.url === preferredUrl) ?? item.images[0]
  return image?.thumbnailUrl || image?.url || preferredUrl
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

/** 选中单条收藏参考图并关闭弹窗 */
function chooseReference(item: ReferenceItem, imageUrl: string) {
  emit('pickReference', item, imageUrl)
  open.value = false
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
}

/** 删除单条已保存的角色组合 */
async function removeRecipe(recipe: SavedCharacterRecipe) {
  if (await deleteRecipe(recipe.id)) notify({ status: 'default', title: '已删除角色组合' })
}
</script>

<template>
  <UiDialog v-model:open="open" title="我的收藏与角色组合" description="直接套用已收藏的角色组合，或从收藏的人像、服装、姿势中快速挑选"
            panel-class="max-w-3xl">
    <div class="grid gap-4 pb-6 pt-3">
      <UiSegmentedControl v-model="activeTab" :options="tabOptions" label="收藏分类" class="w-fit max-w-full overflow-x-auto" />

      <div v-if="status === 'pending' && neededIds.length && !resolvedItems.length" class="grid grid-cols-2 gap-3 sm:grid-cols-3">
        <ShadcnSkeleton v-for="idx in 6" :key="idx" class="h-44 rounded-xl" aria-hidden="true" />
      </div>

      <!-- 已收藏角色组合 -->
      <template v-else-if="activeTab === 'recipes'">
        <div v-if="recipes.length" class="grid gap-3 sm:grid-cols-2">
          <div v-for="recipe in recipes" :key="recipe.id"
               class="flex flex-col gap-2.5 rounded-xl border border-border bg-background p-3">
            <div class="grid grid-cols-3 gap-1.5">
              <div v-for="slot in [
                { key: 'portrait', label: '人像', src: resolveThumb(recipe.portraitItemId, recipe.portraitImageUrl) },
                { key: 'costume', label: '服装', src: resolveThumb(recipe.costumeItemId, recipe.costumeImageUrl) },
                { key: 'pose', label: '姿势', src: resolveThumb(recipe.poseItemId, recipe.poseImageUrl) },
              ]" :key="slot.key" class="relative aspect-[3/4] overflow-hidden rounded-lg border border-border bg-muted">
                <img v-if="slot.src" :src="slot.src" :alt="slot.label"
                     :class="slot.key === 'portrait' ? 'size-full object-cover object-top' : 'size-full object-contain p-0.5'"
                     loading="lazy" referrerpolicy="no-referrer">
                <span v-else class="grid size-full place-items-center text-[11px] text-muted-foreground">未选{{ slot.label }}</span>
              </div>
            </div>
            <div class="flex items-start justify-between gap-2">
              <div class="min-w-0">
                <p class="truncate text-sm font-semibold text-foreground" :title="recipe.name">{{ recipe.name }}</p>
                <div class="mt-1 flex flex-wrap items-center gap-1.5 text-[11px] text-muted-foreground">
                  <UiBadge variant="outline" class="px-1.5 py-0 text-[10px]">{{ styleLabel(recipe.styleKey) }}</UiBadge>
                  <UiBadge v-if="recipe.customPrompt" variant="secondary" class="px-1.5 py-0 text-[10px]">含自定义提示词</UiBadge>
                  <span class="tabular-nums">{{ formatDate(recipe.updatedAt) }}</span>
                </div>
              </div>
              <UiButton type="button" variant="ghost" size="icon" class="size-7 shrink-0 text-muted-foreground hover:text-destructive"
                        :disabled="busy" :aria-label="'删除组合 ' + recipe.name" title="删除组合" @click="removeRecipe(recipe)">
                <Trash2 class="size-3.5" aria-hidden="true" />
              </UiButton>
            </div>
            <UiButton type="button" size="sm" class="mt-auto w-full" @click="chooseRecipe(recipe)">
              <Sparkles class="size-3.5" aria-hidden="true" /> 使用此组合
            </UiButton>
          </div>
        </div>
        <UiEmptyState v-else class="py-10">
          <Bookmark aria-hidden="true" />
          <h3>还没有收藏的角色组合</h3>
          <p class="text-xs text-muted-foreground">在合成台搭配好人像、服装与姿势后，点击「收藏组合」即可随时复用。</p>
        </UiEmptyState>
      </template>

      <!-- 单类参考素材（人像 / 服装 / 姿势） -->
      <template v-else>
        <div v-if="currentLibraryItems.length" class="grid grid-cols-2 gap-3 sm:grid-cols-3 md:grid-cols-4">
          <div v-for="entry in currentLibraryItems" :key="entry.item.id"
               class="flex flex-col overflow-hidden rounded-xl border border-border bg-background">
            <div class="relative aspect-[3/4] overflow-hidden bg-muted">
              <img :src="entry.image.thumbnailUrl || entry.image.url" :alt="entry.item.title"
                   :class="activeTab === 'portrait' ? 'size-full object-cover object-top' : 'size-full object-contain p-1'"
                   loading="lazy" referrerpolicy="no-referrer">
              <UiButton type="button" variant="ghost" size="icon"
                        class="absolute right-1.5 top-1.5 size-6 rounded-full bg-zinc-900/75 text-white hover:bg-zinc-900 hover:text-white"
                        :disabled="busy" aria-label="取消收藏" title="取消收藏" @click="removeFavorite(entry.item)">
                <Bookmark fill="currentColor" class="size-3" aria-hidden="true" />
              </UiButton>
            </div>
            <div class="flex flex-1 flex-col gap-2 p-2">
              <p class="line-clamp-2 text-xs font-medium leading-snug text-foreground" :title="entry.item.title">{{ entry.item.title }}</p>
              <UiButton type="button" size="sm" :variant="isPicked(entry.item, entry.image.url) ? 'secondary' : 'outline'"
                        class="mt-auto h-7 w-full text-xs" @click="chooseReference(entry.item, entry.image.url)">
                <Check v-if="isPicked(entry.item, entry.image.url)" class="size-3" aria-hidden="true" />
                {{ isPicked(entry.item, entry.image.url) ? '当前已选' : '选用' }}
              </UiButton>
            </div>
          </div>
        </div>
        <UiEmptyState v-else class="py-10">
          <Bookmark aria-hidden="true" />
          <h3>还没有收藏{{ getReferenceLibrary(activeTab).short }}</h3>
          <UiButton :to="'/references/' + activeTab" size="sm" variant="outline" @click="open = false">
            前往{{ getReferenceLibrary(activeTab).navLabel }}
          </UiButton>
        </UiEmptyState>
      </template>
    </div>
  </UiDialog>
</template>

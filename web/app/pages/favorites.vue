<script setup lang="ts">
/**
 * 前台「我的收藏」总览页（/favorites）。
 * 统一承载作品案例收藏、角色合成组合收藏以及三大参考图库（人像/服装/姿势）收藏，支持与 URL `?tab=` 同步及分类清空。
 */
import { Bookmark, Sparkles, Trash2 } from '@lucide/vue'
import { useToastManager } from 'reka-ui'
import type { CatalogCard } from '~/types/catalog'
import type { ReferenceImage, ReferenceItem, ReferenceLibrary, SavedCharacterRecipe } from '~/types/reference'

type FavoriteTab = 'cases' | 'recipes' | ReferenceLibrary

useSeoMeta({ title: '我的收藏', robots: 'noindex' })

const route = useRoute()
const router = useRouter()
const { user, sessionKnown } = useUserAuth()
const { show: showAccount } = useAccountDialog()
// 直接打开收藏链接也要等会话确认，避免已登录用户刷新时闪出登录框。
onMounted(() => {
  if (sessionKnown.value) {
    if (!user.value) showAccount()
  } else {
    watch(sessionKnown, () => {
      if (!user.value) showAccount()
    }, { once: true })
  }
})
const { slugs, ready, busy, problem, sync, clear } = useFavorites()
const {
  items: refFavItems,
  recipes,
  ready: refReady,
  busy: refBusy,
  problem: refProblem,
  itemsByLibrary,
  favoriteImageUrl,
  deleteRecipe,
  clearReferences,
  clearRecipes,
} = useReferenceFavorites()
const { safe, add: pickSlot, applySavedRecipe } = useReferenceRecipe()
const { add: notify } = useToastManager()
const clearOpen = ref(false)
const previewRef = ref<{ item: ReferenceItem; start: number }>()
const deletingRecipeId = ref<number | null>(null)
let deleteResetTimer: ReturnType<typeof setTimeout> | undefined

/** 重置角色组合删除二次确认态 */
function resetDeleteConfirm() {
  deletingRecipeId.value = null
  if (deleteResetTimer) clearTimeout(deleteResetTimer)
  deleteResetTimer = undefined
}

onBeforeUnmount(resetDeleteConfirm)

const validTabs: FavoriteTab[] = ['cases', 'recipes', 'portrait', 'costume', 'pose']
const activeTab = computed<FavoriteTab>({
  get: () => {
    const raw = typeof route.query.tab === 'string' ? route.query.tab : ''
    return validTabs.includes(raw as FavoriteTab) ? raw as FavoriteTab : 'cases'
  },
  set: (value) => {
    void router.replace({ query: { ...route.query, tab: value === 'cases' ? undefined : value } })
  },
})

const tabOptions = computed(() => [
  { value: 'cases', label: `作品案例 (${slugs.value.length})` },
  { value: 'recipes', label: `角色组合 (${recipes.value.length})` },
  { value: 'portrait', label: `人像 (${itemsByLibrary('portrait').length})` },
  { value: 'costume', label: `服装 (${itemsByLibrary('costume').length})` },
  { value: 'pose', label: `姿势 (${itemsByLibrary('pose').length})` },
])

const favoriteKey = computed(() => 'favorite-cards:' + slugs.value.join(','))
const { data, error, status, refresh } = useLazyAsyncData(favoriteKey, async () => {
  const wanted = [...slugs.value]
  const batches: Promise<CatalogCard[]>[] = []
  for (let offset = 0; offset < wanted.length; offset += 24) {
    batches.push($fetch<CatalogCard[]>('/api/v1/saved-cases', {
      query: { slugs: wanted.slice(offset, offset + 24).join(',') },
    }))
  }
  return (await Promise.all(batches)).flat()
}, { server: false, default: () => [] })

const visible = computed(() => {
  const cardsBySlug = new Map(data.value.map(card => [card.slug, card]))
  return slugs.value.flatMap(slug => {
    const card = cardsBySlug.get(slug)
    return card ? [card] : []
  })
})

const neededRefIds = computed(() => {
  const ids = new Set<number>()
  for (const entry of refFavItems.value) ids.add(entry.itemId)
  for (const recipe of recipes.value) {
    if (recipe.portraitItemId) ids.add(recipe.portraitItemId)
    if (recipe.costumeItemId) ids.add(recipe.costumeItemId)
    if (recipe.poseItemId) ids.add(recipe.poseItemId)
  }
  return [...ids]
})
const refFetchKey = computed(() => `favorite-refs:${safe.value}:${neededRefIds.value.join(',')}`)
const { data: resolvedRefs, status: refStatus, error: refError, refresh: refreshRefs } = useLazyAsyncData(refFetchKey, async () => {
  const ids = neededRefIds.value
  if (!ids.length) return [] as ReferenceItem[]
  const batches: Promise<ReferenceItem[]>[] = []
  for (let offset = 0; offset < ids.length; offset += 60) {
    batches.push($fetch<ReferenceItem[]>('/api/v1/references/saved', {
      query: { ids: ids.slice(offset, offset + 60).join(','), safe: safe.value },
    }))
  }
  return (await Promise.all(batches)).flat()
}, { server: false, default: () => [] })

const refsById = computed(() => new Map(resolvedRefs.value.map(item => [item.id, item])))

const currentRefCards = computed(() => {
  if (activeTab.value === 'cases' || activeTab.value === 'recipes') return []
  return itemsByLibrary(activeTab.value)
    .map(fav => {
      const item = refsById.value.get(fav.itemId)
      if (!item) return null
      const preferredUrl = fav.imageUrl || favoriteImageUrl(item.id)
      const image = item.images.find(img => img.url === preferredUrl) ?? item.images[0]
      if (!image) return null
      return { item, image, related: item.library === 'pose' ? item.images.filter(img => img.variant === image.variant) : [] }
    })
    .filter((entry): entry is { item: ReferenceItem; image: ReferenceImage; related: ReferenceImage[] } => Boolean(entry))
})

const currentHasItems = computed(() => {
  if (activeTab.value === 'cases') return slugs.value.length > 0
  if (activeTab.value === 'recipes') return recipes.value.length > 0
  return itemsByLibrary(activeTab.value).length > 0
})

const clearTitle = computed(() => {
  if (activeTab.value === 'cases') return '清空作品收藏'
  if (activeTab.value === 'recipes') return '清空角色组合'
  return `清空收藏的${getReferenceLibrary(activeTab.value).short}`
})

const clearDescription = computed(() => {
  const scope = '此账号在所有设备上'
  if (activeTab.value === 'cases') return `将移除${scope}保存的全部作品案例收藏。`
  if (activeTab.value === 'recipes') return `将移除${scope}保存的全部角色合成组合。`
  return `将移除${scope}收藏的全部${getReferenceLibrary(activeTab.value).short}素材。`
})

/** 解析角色组合槽位缩略图（优先用后端返回的参考素材缩略图） */
function resolveRecipeThumb(itemId: number | null, preferredUrl: string | null) {
  if (!itemId) return null
  const item = refsById.value.get(itemId)
  if (!item) return !safe.value && preferredUrl ? { url: preferredUrl } : undefined
  return item.images.find(img => img.url === preferredUrl) ?? item.images[0]
}

/** 将画风预设编码映射为中文展示文案 */
function styleLabel(styleKey: string) {
  return characterStylePresets.find(preset => preset.value === styleKey)?.label ?? '写实人像'
}

/** 格式化组合创建时间为 `MM-DD HH:mm` */
function formatDate(iso: string) {
  return iso ? iso.replace('T', ' ').slice(5, 16) : ''
}

/** 将收藏的角色组合加载到合成台并跳转 */
function useRecipeInStudio(recipe: SavedCharacterRecipe) {
  applySavedRecipe(recipe)
  notify({ status: 'success', title: `已载入组合「${recipe.name}」` })
  return navigateTo(referenceStudioLink.to)
}

/** 二次点击确认删除单条已收藏的角色组合，防止误点直接丢失提示词 */
async function removeRecipe(recipe: SavedCharacterRecipe) {
  if (deletingRecipeId.value !== recipe.id) {
    resetDeleteConfirm()
    deletingRecipeId.value = recipe.id
    deleteResetTimer = setTimeout(resetDeleteConfirm, 3500)
    return
  }
  resetDeleteConfirm()
  if (await deleteRecipe(recipe.id)) notify({ status: 'default', title: '已删除角色组合' })
  else if (refProblem.value) notify({ status: 'error', title: refProblem.value })
}

/** 将单条收藏的参考素材加入合成台对应槽位 */
function pickReference(item: ReferenceItem, image: ReferenceImage) {
  pickSlot(item, image.url)
  notify({ status: 'success', title: '已加入合成台' })
}

/** 打开指定收藏参考素材的灯箱预览 */
function openRefPreview(item: ReferenceItem, image: ReferenceImage) {
  previewRef.value = { item, start: Math.max(0, item.images.indexOf(image)) }
}

/** 当前预览参考素材在列表中的下标，用于左右切换 */
const previewRefIndex = computed(() => previewRef.value
  ? currentRefCards.value.findIndex(card => card.item.id === previewRef.value?.item.id)
  : -1)

/** 在参考素材灯箱中切换到上一条或下一条收藏素材 */
function stepRefPreview(direction: -1 | 1) {
  const next = currentRefCards.value[previewRefIndex.value + direction]
  if (next) openRefPreview(next.item, next.image)
}

/** 清空当前选中分类标签下的全部收藏记录 */
async function clearCurrent() {
  let ok = false
  if (activeTab.value === 'cases') ok = await clear()
  else if (activeTab.value === 'recipes') ok = await clearRecipes()
  else ok = await clearReferences(activeTab.value)
  if (ok) clearOpen.value = false
}
</script>

<template>
  <h1 class="sr-only">我的收藏</h1>
  <div v-if="user" class="mb-4 flex flex-wrap items-center justify-between gap-3">
    <div class="min-w-0 max-w-full overflow-x-auto">
      <UiSegmentedControl v-model="activeTab" :options="tabOptions" label="收藏分类" />
    </div>
    <UiButton v-if="currentHasItems" type="button" variant="outline" size="sm" :disabled="busy || refBusy" @click="clearOpen = true">清空当前分类</UiButton>
  </div>

  <div v-if="(problem || refProblem) && !clearOpen" class="inline-status" role="alert">
    {{ problem || refProblem }}
    <UiButton type="button" variant="outline" size="sm" :disabled="busy || refBusy" @click="sync()">刷新收藏</UiButton>
  </div>

  <template v-if="!sessionKnown">
    <GalleryLoading v-if="!problem" label="正在读取收藏" />
  </template>
  <UiEmptyState v-else-if="!user">
    <Bookmark aria-hidden="true" />
    <h2>登录后查看我的收藏</h2>
    <UiButton type="button" aria-haspopup="dialog" @click="showAccount()">登录 / 注册</UiButton>
  </UiEmptyState>
  <template v-else-if="activeTab === 'cases'">
    <GalleryLoading v-if="(!ready && !problem) || (status === 'pending' && !visible.length)" label="正在读取收藏" />
    <UiEmptyState v-else-if="error" role="alert">
      <h2>收藏的作品暂时无法加载</h2>
      <UiButton type="button" @click="refresh()">重试</UiButton>
    </UiEmptyState>
    <div v-else-if="visible.length" class="gallery-results">
      <GalleryMasonry :items="visible" />
    </div>
    <UiEmptyState v-else-if="sessionKnown">
      <Bookmark aria-hidden="true" />
      <h2>{{ slugs.length ? '收藏的作品目前不可访问' : '还没有收藏作品案例' }}</h2>
      <UiButton to="/">浏览作品</UiButton>
    </UiEmptyState>
  </template>

  <template v-else-if="activeTab === 'recipes'">
    <div v-if="(!refReady && !refProblem) || (refStatus === 'pending' && recipes.length && !resolvedRefs.length)"
         class="favorite-recipes">
      <ShadcnSkeleton v-for="idx in 3" :key="idx" class="h-64 rounded-xl" aria-hidden="true" />
    </div>
    <div v-else-if="recipes.length" class="favorite-recipes">
      <UiCard v-for="recipe in recipes" :key="recipe.id" class="flex flex-col gap-3 p-3.5">
        <div class="grid grid-cols-3 gap-2">
          <div v-for="slot in [
            { key: 'portrait', label: '人像', src: resolveRecipeThumb(recipe.portraitItemId, recipe.portraitImageUrl) },
            { key: 'costume', label: '服装', src: resolveRecipeThumb(recipe.costumeItemId, recipe.costumeImageUrl) },
            { key: 'pose', label: '姿势', src: resolveRecipeThumb(recipe.poseItemId, recipe.poseImageUrl) },
          ]" :key="slot.key" class="relative aspect-[3/4] overflow-hidden rounded-lg border border-border bg-muted">
            <ReferencePicture v-if="slot.src" :image="slot.src" thumbnail :alt="slot.label" loading="lazy"
                              :class="slot.key === 'portrait' ? 'size-full object-cover object-top' : 'size-full object-contain'">
              暂不可用
            </ReferencePicture>
            <span v-else class="grid size-full place-items-center text-xs text-muted-foreground">未选{{ slot.label }}</span>
          </div>
        </div>
        <div class="flex items-start justify-between gap-2">
          <div class="min-w-0">
            <h2 class="truncate text-sm font-semibold" :title="recipe.name">{{ recipe.name }}</h2>
            <div class="mt-1 flex flex-wrap items-center gap-1.5 text-xs text-muted-foreground">
              <UiBadge variant="outline" class="px-1.5 py-0 text-[11px]">{{ styleLabel(recipe.styleKey) }}</UiBadge>
              <UiBadge v-if="recipe.customPrompt" variant="secondary" class="px-1.5 py-0 text-[11px]">自定义提示词</UiBadge>
              <span class="tabular-nums">{{ formatDate(recipe.updatedAt) }}</span>
            </div>
          </div>
          <UiButton type="button"
                    :variant="deletingRecipeId === recipe.id ? 'destructive' : 'ghost'"
                    :size="deletingRecipeId === recipe.id ? 'sm' : 'icon'"
                    :class="deletingRecipeId === recipe.id ? 'h-8 shrink-0 px-2.5 text-xs' : 'size-8 shrink-0 text-muted-foreground hover:text-destructive'"
                    :disabled="refBusy"
                    :aria-label="deletingRecipeId === recipe.id ? `再次点击确认删除组合 ${recipe.name}` : `删除组合 ${recipe.name}`"
                    :title="deletingRecipeId === recipe.id ? '再次点击确认删除' : '删除组合'"
                    @click="removeRecipe(recipe)">
            <Trash2 class="size-4" aria-hidden="true" />
            <span v-if="deletingRecipeId === recipe.id">确认删除</span>
          </UiButton>
        </div>
        <UiButton type="button" size="sm" class="mt-auto w-full" @click="useRecipeInStudio(recipe)">
          <Sparkles class="size-3.5" aria-hidden="true" /> 去合成台使用
        </UiButton>
      </UiCard>
    </div>
    <UiEmptyState v-else-if="sessionKnown">
      <Bookmark aria-hidden="true" />
      <h2>还没有收藏的角色组合</h2>
      <p class="text-sm text-muted-foreground">在 AI 角色合成台搭配好人像、服装与姿势后，点击「收藏组合」即可保存在这里。</p>
      <UiButton :to="referenceStudioLink.to">前往 AI 角色合成台</UiButton>
    </UiEmptyState>
  </template>

  <div v-else class="gallery-collection">
    <div v-if="(!refReady && !refProblem) || (refStatus === 'pending' && itemsByLibrary(activeTab).length && !currentRefCards.length)"
         class="reference-grid">
      <UiCard v-for="idx in 6" :key="idx" class="reference-card overflow-hidden">
        <ShadcnSkeleton class="aspect-[4/5] w-full rounded-none" aria-hidden="true" />
        <div class="grid gap-2 p-2.5">
          <ShadcnSkeleton class="h-4 w-4/5 rounded" aria-hidden="true" />
          <ShadcnSkeleton class="h-3 w-1/2 rounded" aria-hidden="true" />
        </div>
      </UiCard>
    </div>
    <UiEmptyState v-else-if="refError" role="alert">
      <h2>收藏的{{ getReferenceLibrary(activeTab).short }}暂时无法加载</h2>
      <UiButton type="button" @click="refreshRefs()">重试</UiButton>
    </UiEmptyState>
    <div v-else-if="currentRefCards.length" class="reference-grid">
      <ReferenceCard v-for="entry in currentRefCards" :key="entry.item.id"
                     :item="entry.item" :image="entry.image" :related="entry.related"
                     @preview="openRefPreview(entry.item, $event)" @pick="pickReference(entry.item, $event)" />
    </div>
    <UiEmptyState v-else-if="sessionKnown">
      <Bookmark aria-hidden="true" />
      <h2>{{ itemsByLibrary(activeTab).length ? `收藏的${getReferenceLibrary(activeTab).short}当前不可访问或受安全模式隐藏` : `还没有收藏${getReferenceLibrary(activeTab).short}` }}</h2>
      <UiButton :to="'/references/' + activeTab">浏览{{ getReferenceLibrary(activeTab).navLabel }}</UiButton>
    </UiEmptyState>
  </div>

  <ReferenceDetailDialog v-if="user && previewRef" :item="previewRef.item" :start="previewRef.start"
                         :can-previous="previewRefIndex > 0"
                         :can-next="previewRefIndex >= 0 && previewRefIndex < currentRefCards.length - 1"
                         @step="stepRefPreview" @close="previewRef = undefined" />

  <UiDialog v-if="user" v-model:open="clearOpen" :title="clearTitle" :description="clearDescription">
    <p v-if="problem || refProblem" class="mt-3 text-sm text-destructive" role="alert">{{ problem || refProblem }}</p>
    <template #footer>
      <UiButton type="button" variant="outline" :disabled="busy || refBusy" @click="clearOpen = false">取消</UiButton>
      <UiButton type="button" variant="destructive" :disabled="busy || refBusy" @click="clearCurrent">确认清空</UiButton>
    </template>
  </UiDialog>
</template>

<style scoped>
/* 收藏较少时保留空列，避免单张组合卡片拉满整行。 */
.favorite-recipes {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(min(100%, 20rem), 1fr));
  gap: 14px;
}
</style>

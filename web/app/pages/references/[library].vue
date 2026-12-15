<script setup lang="ts">
/**
 * 前台三大参考图库浏览页（/references/:library）。
 * 支持多维筛选、安全模式/18+ 切换、组图/单图展示模式、无限滚动翻页、弹窗左右切换预览及加入合成台配方。
 */
import { Bookmark, ImageOff, Lock, RotateCcw, SearchX } from '@lucide/vue'
import { useIntersectionObserver, useMounted } from '@vueuse/core'
import { useToastManager } from 'reka-ui'
import type { AdminPage } from '~/types/admin'
import type { ReferenceFacetOption, ReferenceFacets, ReferenceImage, ReferenceItem, ReferenceLibrary } from '~/types/reference'

definePageMeta({
  key: route => route.path,
  validate: route => ['pose', 'costume', 'portrait'].includes(String(route.params.library)),
})
const route = useRoute()
const library = route.params.library as ReferenceLibrary
const info = getReferenceLibrary(library)
useSeoMeta({ title: info.navLabel, description: info.description })

const { safe, add } = useReferenceRecipe()
const { itemsByLibrary } = useReferenceFavorites()
const favoriteCount = computed(() => itemsByLibrary(library).length)
const { add: notify } = useToastManager()
const search = ref('')
const term = ref('')
const source = ref('_all')
const variant = ref('_all')
const view = ref('_all')
const popular = ref(false)
const displayMode = ref('group')
const single = computed(() => displayMode.value === 'single')
const filters = ref<string[]>([])
const primaryGroups = library === 'pose' ? ['body'] : library === 'costume' ? ['category'] : ['type', 'hair-length']
const allLabel = library === 'costume' ? '全部穿搭' : library === 'portrait' ? '全部人像' : '全部'
const query = computed(() => ({
  library, safe: safe.value, q: term.value, source: source.value === '_all' ? '' : source.value,
  variant: variant.value === '_all' ? '' : variant.value, view: view.value === '_all' ? '' : view.value,
  popular: popular.value, facet: filters.value.join(','),
  latest: (library === 'costume' && route.query.latest === 'true') || undefined,
}))
const { data: facets } = useLazyFetch<ReferenceFacets>('/api/v1/references/facets', { query: computed(() => ({ library, safe: safe.value })) })
const { data: results, status, error, refresh } = useLazyFetch<AdminPage<ReferenceItem>>('/api/v1/references', { query })
const pages = ref<ReferenceItem[]>([])
const page = ref(1)
const latestTotal = ref<number>()
let moreRequest: AbortController | undefined
const loading = ref(false)
const moreError = ref(false)
const preview = ref<{ item: ReferenceItem; start: number }>()
const sentinel = useTemplateRef<HTMLElement>('sentinel')
const mounted = useMounted()
const { isSupported: canObserve } = useIntersectionObserver(sentinel, ([entry]) => {
  if (entry?.isIntersecting) void loadMore()
}, { rootMargin: '0px 0px 340px 0px' })
const items = computed(() => [...(results.value?.items ?? []), ...pages.value].filter(item => !safe.value || !item.sensitive))
const total = computed(() => latestTotal.value ?? results.value?.total ?? 0)
const hasMore = computed(() => !!results.value && page.value * results.value.pageSize < total.value)
const hasFilters = computed(() => Boolean(term.value || filters.value.length || variant.value !== '_all'
  || view.value !== '_all' || popular.value || source.value !== '_all'))
const sourceOptions = computed(() => referenceSourceOptions(facets.value?.sources))
const primaryOptions = computed(() => primaryGroups.flatMap(group => optionsFor(group)))
const photoFilter = computed(() => library === 'portrait' && portraitPhotoFilter(optionsFor('type')
  .filter(option => !safe.value || !option.contentSensitive).map(option => option.valueKey)))
const activePrimary = computed(() => filters.value.some(value => primaryGroups.some(group => value.startsWith(group + ':'))))
const styleOptions = computed(() => optionsFor('style'))
const actionOptions = computed(() => selectOptions(optionsFor('action'), '全部动作分类'))
const hairstyleOptions = computed(() => selectOptions(optionsFor('hairstyle'), '全部发型'))
const outfitTagOptions = computed(() => selectOptions(
  [...optionsFor('garment'), ...optionsFor('color')].sort((left, right) => left.sortOrder - right.sortOrder), '全部单品与颜色标签'))
const outfitTag = computed(() => filters.value.find(value => value.startsWith('garment:') || value.startsWith('color:')) ?? '_all')

watch(query, () => {
  stopLoadMore()
  page.value = 1
  pages.value = []
  latestTotal.value = undefined
  preview.value = undefined
})
watch(safe, () => { source.value = '_all'; filters.value = [] })
onBeforeUnmount(stopLoadMore)

/** 筛选指定维度分组下的可用选项（动作库安全模式下过滤敏感标签） */
function optionsFor(group: string) {
  return (facets.value?.values ?? []).filter(value => value.groupKey === group
    && (library !== 'pose' || !safe.value || !value.contentSensitive))
}

/** 构造带「全部」兜底项的下拉筛选选项数组 */
function selectOptions(values: ReferenceFacetOption[], all: string) {
  return [{ value: '_all', label: all }, ...values.filter(value => !safe.value || !value.contentSensitive)
    .map(value => ({ value: value.groupKey + ':' + value.valueKey, label: value.label }))]
}

/** 读取指定筛选组当前已选值（未选时返回 `_all`） */
function selected(group: string) {
  return filters.value.find(value => value.startsWith(group + ':')) ?? '_all'
}

/** 替换指定筛选组集合的选中值 */
function setFacet(groups: string[], value: string) {
  const rest = filters.value.filter(item => !groups.some(group => item.startsWith(group + ':')))
  filters.value = value === '_all' ? rest : [...rest, value]
}

/** 切换一级标签胶囊的选中/取消状态 */
function togglePrimary(option: ReferenceFacetOption) {
  const value = option.groupKey + ':' + option.valueKey
  setFacet([option.groupKey], selected(option.groupKey) === value ? '_all' : value)
}

/** 重置全部搜索词、来源、变体、视角与标签筛选条件 */
function reset() {
  search.value = ''
  term.value = ''
  source.value = '_all'
  variant.value = '_all'
  view.value = '_all'
  popular.value = false
  filters.value = []
}

const cards = computed(() => items.value.flatMap(item => {
  const matching = item.images.filter(image =>
    (variant.value === '_all' || image.variant === variant.value) && (view.value === '_all' || image.view === view.value))
  const image = referenceCoverImage(library, matching)
  if (!image) return []
  if (single.value) return matching.map(image => ({ item, image, related: [], key: item.id + '-' + item.images.indexOf(image) }))
  return [{ item, image, related: library === 'pose' ? matching : [], key: String(item.id) }]
}))
const portraitGrid = useTemplateRef<HTMLElement>('portraitGrid')
const portraitPlacement = useGalleryMasonry(portraitGrid, () => cards.value)
const previewCardIndex = computed(() => cards.value.findIndex(card => card.item.id === preview.value?.item.id))
const hasNextPreview = computed(() => previewCardIndex.value >= 0
  && (previewCardIndex.value < cards.value.length - 1 || (hasMore.value && !loading.value)))

/** 打开参考素材详情弹窗并定位到指定图片索引 */
function openItem(item: ReferenceItem, image: ReferenceImage) {
  preview.value = { item, start: item.images.indexOf(image) }
}

/** 在详情弹窗内切换上一条/下一条参考素材；翻到已加载末尾时自动触发下一页加载 */
async function stepPreview(direction: -1 | 1) {
  const current = preview.value
  const nextIndex = previewCardIndex.value + direction
  if (!current || previewCardIndex.value < 0 || nextIndex < 0) return
  if (direction === 1 && nextIndex >= cards.value.length && hasMore.value) {
    await loadMore()
    if (preview.value !== current) return
    if (moreError.value) notify({ status: 'error', title: '下一张加载失败，请重试' })
  }
  const next = cards.value[nextIndex]
  if (next) openItem(next.item, next.image)
}

/** 将当前参考素材及视角图加入 AI 合成台对应槽位 */
function pick(item: ReferenceItem, image: ReferenceImage) {
  add(item, image.url)
  notify({ status: 'success', title: '已加入合成台' })
}

/** 中止在途的「加载更多」请求并重置加载态 */
function stopLoadMore() {
  moreRequest?.abort()
  moreRequest = undefined
  loading.value = false
  moreError.value = false
}

/** 增量拉取下一页参考素材，仅当筛选条件未发生变化时追加到列表 */
async function loadMore() {
  if (!hasMore.value || loading.value || status.value !== 'success') return
  const request = query.value
  const controller = new AbortController()
  moreRequest = controller
  loading.value = true
  moreError.value = false
  try {
    const next = await $fetch<AdminPage<ReferenceItem>>('/api/v1/references', {
      query: { ...request, page: page.value + 1 },
      signal: controller.signal,
    })
    if (moreRequest !== controller || request !== query.value) return
    latestTotal.value = next.total
    if (next.page > page.value) {
      const seen = new Set(items.value.map(item => item.id))
      pages.value = [...pages.value, ...next.items.filter(item => !seen.has(item.id))]
      page.value = next.page
    }
  } catch {
    if (moreRequest === controller) moreError.value = true
  } finally {
    if (moreRequest === controller) {
      moreRequest = undefined
      loading.value = false
    }
  }
}
</script>

<template>
  <section class="reference-workspace reference-library">
    <h1 class="sr-only">{{ info.navLabel }}</h1>
    <GalleryToolbar :preview-open="!!preview">
      <div class="reference-search-panel">
        <InspiraHaloSearch v-model="search" appearance="toolbar" class="reference-search" :maxlength="120" :has-applied-query="!!term"
                           label="搜索参考素材" placeholder="搜索标题、编号、标签…" @submit="term = search.trim()" @clear="term = ''" />
        <div class="reference-select-pair">
          <UiSelect v-model="source" size="sm" appearance="filter" :options="sourceOptions" label="素材来源" class="reference-select" />
          <UiSelect v-if="library === 'pose'" :model-value="selected('action')" size="sm" appearance="filter" :options="actionOptions" label="动作分类"
                    class="reference-select" @update:model-value="setFacet(['action'], $event)" />
          <UiSelect v-else-if="library === 'costume'" :model-value="outfitTag" size="sm" appearance="filter" :options="outfitTagOptions" label="单品与颜色标签"
                    class="reference-select" @update:model-value="setFacet(['garment', 'color'], $event)" />
          <UiSelect v-else :model-value="selected('hairstyle')" size="sm" appearance="filter" :options="hairstyleOptions" label="发型"
                    class="reference-select" @update:model-value="setFacet(['hairstyle'], $event)" />
        </div>
        <div v-if="library === 'pose'" class="reference-chips">
          <UiSegmentedControl v-model="view" label="镜头视角" appearance="sort" class="gallery-sort reference-angle-selector"
                              :options="[{ value: '_all', label: '全部视角' }, ...referenceViewOptions]" />
        </div>
        <UiButton v-if="hasFilters || search" type="button" size="sm" variant="ghost" @click="reset"><RotateCcw aria-hidden="true" /> 重置</UiButton>
        <UiButton :to="{ path: '/favorites', query: { tab: library } }" size="sm" variant="outline" class="ms-auto gap-1.5">
          <Bookmark class="size-3.5" aria-hidden="true" />
          我的{{ info.short }}收藏
          <span v-if="favoriteCount" class="tabular-nums text-muted-foreground">({{ favoriteCount }})</span>
        </UiButton>
      </div>
      <ReferenceNavigation :class="{ 'reference-costume-toolbar': library === 'costume' }">
        <div v-if="library === 'costume'" class="reference-chips" role="group" aria-label="服装风格">
          <UiButton type="button" size="sm" variant="ghost" class="reference-filter-choice" :aria-pressed="selected('style') === '_all'"
                    @click="setFacet(['style'], '_all')">全部</UiButton>
          <UiButton v-for="option in styleOptions" :key="option.valueKey" type="button" size="sm" variant="ghost" class="reference-filter-choice"
                    :aria-pressed="selected('style') === 'style:' + option.valueKey" @click="setFacet(['style'], 'style:' + option.valueKey)">
            {{ option.label }}
          </UiButton>
        </div>
        <div class="reference-chips reference-primary-filters" role="group" aria-label="主分类">
          <UiButton type="button" size="sm" variant="ghost" class="reference-filter-choice" :aria-pressed="!activePrimary"
                    @click="setFacet(primaryGroups, '_all')">{{ allLabel }}</UiButton>
          <UiButton v-if="photoFilter" type="button" size="sm" variant="ghost" class="reference-filter-choice"
                    :aria-pressed="selected('type') === photoFilter.value"
                    @click="setFacet(['type'], selected('type') === photoFilter.value ? '_all' : photoFilter.value)">
            {{ photoFilter.label }}
          </UiButton>
          <UiButton v-for="option in primaryOptions" :key="option.groupKey + ':' + option.valueKey" type="button" size="sm"
                    variant="ghost" class="reference-filter-choice" :disabled="safe && option.contentSensitive"
                    :aria-pressed="selected(option.groupKey) === option.groupKey + ':' + option.valueKey" @click="togglePrimary(option)">
            <Lock v-if="safe && option.contentSensitive" aria-hidden="true" />
            {{ option.label }} <small>{{ option.itemCount }}</small>
          </UiButton>
        </div>
        <template #actions>
          <div v-if="library === 'pose'" class="reference-nav-actions">
            <UiSegmentedControl v-model="variant" label="姿势图像类型" class="reference-variant-selector"
                                :options="[{ value: '_all', label: '全部图像' }, ...referenceVariantOptions]" />
            <UiSegmentedControl v-model="displayMode" label="展示方式" appearance="sort" class="gallery-sort"
                                :options="[{ value: 'group', label: '分组' }, { value: 'single', label: '单张' }]" />
          </div>
          <UiButton v-if="library === 'portrait'" type="button" variant="ghost" size="sm" class="reference-filter-choice"
                    :aria-pressed="popular" @click="popular = !popular">Top 10 热门</UiButton>
        </template>
      </ReferenceNavigation>
    </GalleryToolbar>
    <p v-if="results" class="sr-only" aria-live="polite">{{ total }} 条参考</p>
    <UiEmptyState v-if="error" role="alert">
      <ImageOff aria-hidden="true" />
      <h2>图库加载失败</h2>
      <UiButton type="button" variant="outline" @click="refresh()">重试</UiButton>
    </UiEmptyState>
    <div v-else-if="status === 'pending' && !items.length" class="reference-grid" role="status" aria-label="正在加载参考素材">
      <UiCard v-for="index in 10" :key="index" class="reference-card overflow-hidden">
        <ShadcnSkeleton class="aspect-[4/5] w-full rounded-none" aria-hidden="true" />
        <div class="grid gap-2 p-2.5">
          <ShadcnSkeleton class="h-4 w-4/5 rounded" aria-hidden="true" />
          <ShadcnSkeleton class="h-3 w-1/2 rounded" aria-hidden="true" />
        </div>
      </UiCard>
    </div>
    <UiEmptyState v-else-if="!cards.length">
      <SearchX aria-hidden="true" />
      <h2>{{ hasFilters ? '暂无符合条件的参考素材' : '暂无已发布的参考素材' }}</h2>
      <UiButton v-if="hasFilters" type="button" variant="outline" @click="reset">清除筛选条件</UiButton>
    </UiEmptyState>
    <div v-else :ref="library === 'portrait' ? 'portraitGrid' : undefined" class="reference-grid"
         :class="{ 'reference-grid-portrait': library === 'portrait', 'reference-grid-positioned': portraitPlacement }"
         :style="portraitPlacement ? { height: `${portraitPlacement.height}px` } : undefined" :aria-busy="status === 'pending'">
      <ReferenceCard v-for="entry in cards" :key="entry.key" :item="entry.item" :image="entry.image" :related="entry.related"
                     :data-gallery-card="library === 'portrait' ? entry.key : undefined"
                     :data-positioned="library === 'portrait' ? Boolean(portraitPlacement?.cards.has(entry.key)) : undefined"
                     :style="portraitPlacement?.cards.get(entry.key)"
                     @preview="openItem(entry.item, $event)" @pick="pick(entry.item, $event)" />
    </div>
    <ReferenceRecipeDock />
    <template v-if="status === 'success' && hasMore && !preview">
      <GalleryLoading v-if="loading" label="正在加载更多参考素材" />
      <div v-else-if="moreError" class="reference-more">
        <span role="status">更多参考素材加载失败</span>
        <UiButton type="button" variant="outline" @click="loadMore">重试</UiButton>
      </div>
      <div v-else-if="mounted && !canObserve" class="reference-more">
        <UiButton type="button" variant="outline" @click="loadMore">加载更多</UiButton>
      </div>
      <div v-else ref="sentinel" class="gallery-sentinel" aria-hidden="true" />
    </template>
    <ReferenceDetailDialog v-if="preview" :item="preview.item" :start="preview.start"
                           :can-previous="previewCardIndex > 0" :can-next="hasNextPreview" @step="stepPreview" @close="preview = undefined" />
  </section>
</template>

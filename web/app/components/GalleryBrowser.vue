<script setup lang="ts">
import { ChevronDown, ImageOff, SearchX } from '@lucide/vue'
import { useIntersectionObserver, useMounted } from '@vueuse/core'
import type { CatalogCard, CatalogPage, Facets, TagFacet } from '~/types/catalog'

/**
 * 公开图库瀑布流浏览核心组件。
 * 负责首屏 SSR 加载筛选项与第一页卡片、多条件筛选联动、游标无限滚动加载（带页面状态缓存）及页内详情弹窗打开。
 */
const route = useRoute()
const { get, update } = useGalleryFilters()
const filters = computed(() => get(route.query))
const requestFilters = computed(() => {
  const { models, tags, ...rest } = filters.value
  return { ...rest, model: models, tag: tags }
})
const filterKey = computed(() => JSON.stringify(filters.value))
const hasFilters = computed(() => Boolean(
  filters.value.q || filters.value.category || filters.value.models.length || filters.value.tags.length,
))
const oldPages = useState<{ key: string; pages: CatalogPage[] }>('gallery-pages', () => ({ key: '', pages: [] }))
const appendedPages = computed(() => oldPages.value.key === filterKey.value ? oldPages.value.pages : [])
const requestFetch = useRequestFetch()
const pageSize = 12
const previewSlug = useGalleryPreview()

const [{ data: facets, error: facetsError, refresh: refreshFacets }, firstPage] = await Promise.all([
  useAsyncData('catalog-facets', (_app, { signal }) => requestFetch<Facets>('/api/v1/facets', {
    query: { compact: true, tag: filters.value.tags }, signal,
  })),
  useAsyncData(() => 'catalog:' + filterKey.value, async (_app, { signal }) => {
    const key = filterKey.value
    const page = await requestFetch<CatalogPage>('/api/v1/cases', { query: { ...requestFilters.value, limit: pageSize }, signal })
    return { key, page }
  }),
])
const { data, status, error, refresh } = firstPage
const currentPage = computed(() => data.value?.key === filterKey.value ? data.value.page : null)
const items = computed(() => {
  if (!currentPage.value) return []
  const cards = [...currentPage.value.items, ...appendedPages.value.flatMap(page => page.items)]
  const unique = new Map(cards.map(card => [card.slug, card]))
  return [...unique.values()]
})
const displayedResults = computed<{ key: string; cards: CatalogCard[]; query: string; filtered: boolean } | undefined>((previous) => {
  if (!currentPage.value) return previous
  return { key: filterKey.value, cards: items.value, query: filters.value.q, filtered: hasFilters.value }
})
const cursor = computed(() => currentPage.value && (appendedPages.value.at(-1) ?? currentPage.value).nextCursor)
const categoryOptions = computed(() => [
  { value: 'all', label: '全部' },
  ...(facets.value?.categories ?? []).map(category => ({ value: category.slug, label: category.name })),
])
const modelOptions = computed(() => (facets.value?.models ?? []).map(model => ({ value: model.slug, label: model.name })))
const selectedTags = computed(() => new Set(filters.value.tags))
const { data: popularTags, status: tagStatus, execute: fetchTags } = useFetch<TagFacet[]>('/api/v1/tags', {
  query: { minCases: 10 }, immediate: false, server: false,
})
const availableTags = computed(() => {
  const initial = facets.value?.tags ?? []
  if (!popularTags.value) return initial
  return [...popularTags.value, ...initial.filter(tag => tag.caseCount < 10)]
})
// 详情或分享链接可以选中不在热门列表中的标签。普通的筛选切换无需重查聚合。
watch(() => filters.value.tags.join(','), () => {
  if (filters.value.tags.some(slug => !availableTags.value.some(tag => tag.slug === slug))) void refreshFacets()
})
const tagBatchSize = 80
const tagsExpanded = ref(false)
const expandedTagLimit = ref(tagBatchSize)
const tagGroupId = useId()
const hasMoreTags = computed(() => availableTags.value.some((tag, index) =>
  index >= 8 && tag.caseCount >= 10 && (!popularTags.value || !selectedTags.value.has(tag.slug))))
const visibleTagOptions = computed(() => {
  const limit = tagsExpanded.value ? expandedTagLimit.value : 8
  return availableTags.value
    .filter((tag, index) => (index < limit && tag.caseCount >= 10) || selectedTags.value.has(tag.slug))
    .map(tag => ({ value: tag.slug, label: tag.name, caseCount: tag.caseCount }))
})

watch(tagsExpanded, (expanded) => {
  expandedTagLimit.value = tagBatchSize
  if (expanded && !popularTags.value && tagStatus.value !== 'pending') void fetchTags()
})
const tagSentinel = useTemplateRef<HTMLElement>('tag-sentinel')
useIntersectionObserver(tagSentinel, ([entry]) => {
  if (entry?.isIntersecting && tagsExpanded.value) expandedTagLimit.value += tagBatchSize
}, { rootMargin: '0px 0px 160px 0px' })

const sortOptions = [
  { value: 'latest', label: '最新收录' },
  { value: 'popular', label: '热门推荐' },
]

let request: AbortController | undefined
const loadingMore = ref(false)
const loadFailure = ref(false)
const sentinel = useTemplateRef<HTMLElement>('sentinel')
const mounted = useMounted()
const { isSupported: canObserve } = useIntersectionObserver(sentinel, ([entry]) => {
  if (entry?.isIntersecting) void loadNext()
}, { rootMargin: '0px 0px 340px 0px' })

/** 中止进行中的翻页请求并复位加载/报错状态 */
function stopLoading() {
  request?.abort()
  request = undefined
  loadingMore.value = false
  loadFailure.value = false
}
watch(filterKey, stopLoading)
onBeforeUnmount(stopLoading)

/** 清空关键词、分类、模型和标签筛选条件 */
function clearFilters() {
  update({ q: '', category: '', models: [], tags: [] }, route.query)
}

/** 在切换筛选结果的离场动画期间禁用旧列表交互，防止误触 */
function hideLeavingResults(element: Element) {
  element.setAttribute('inert', '')
}

/** 基于当前末页游标向后端拉取下一页公开案例并追加到缓存 */
async function loadNext() {
  const next = cursor.value
  if (!next || loadingMore.value || status.value !== 'success' || previewSlug.value) return
  const controller = new AbortController()
  const key = filterKey.value
  request = controller
  loadingMore.value = true
  loadFailure.value = false
  try {
    const page = await $fetch<CatalogPage>('/api/v1/cases', {
      query: { ...requestFilters.value, cursor: next, limit: pageSize },
      signal: controller.signal,
    })
    if (request === controller && key === filterKey.value) {
      if (page.nextCursor === next) {
        loadFailure.value = true
        return
      }
      oldPages.value = { key, pages: [...appendedPages.value, page] }
    }
  } catch {
    if (request === controller) loadFailure.value = true
  } finally {
    if (request === controller) {
      request = undefined
      loadingMore.value = false
    }
  }
}

/** 丢弃分页缓存并重新请求筛选项与第一页案例 */
async function reload() {
  stopLoading()
  oldPages.value = { key: '', pages: [] }
  await Promise.all([refresh(), refreshFacets()])
}
</script>

<template>
  <h1 class="sr-only">图库总览</h1>
  <GalleryToolbar v-slot="{ expand }" :tags-expanded="tagsExpanded" :preview-open="!!previewSlug">
    <div class="gallery-toolbar-top">
      <div class="gallery-toolbar-search">
        <NuxtLink to="/" class="mobile-brand" aria-label="帧集首页"><FrameSetMark class="size-7" /></NuxtLink>
        <GallerySearch appearance="toolbar" @shortcut="expand" />
      </div>
      <UiSegmentedControl :model-value="filters.sort" :options="sortOptions" label="排序"
                          class="gallery-sort" appearance="sort"
                          @update:model-value="update({ sort: $event === 'popular' ? 'popular' : 'latest' }, route.query)" />
    </div>
    <div class="gallery-facet-panel">
      <span class="gallery-facet-label" aria-hidden="true">分类</span>
      <UiSegmentedControl :model-value="filters.category || 'all'" :options="categoryOptions"
                          label="按分类筛选" class="category-row" appearance="category"
                          @update:model-value="update({ category: $event === 'all' ? '' : $event }, route.query)" />
      <span class="gallery-facet-label" aria-hidden="true">模型</span>
      <GalleryFacetFilters :model-value="filters.models" :options="modelOptions" label="按模型筛选" show-all
                           @update:model-value="update({ models: $event }, route.query)" />
      <span class="gallery-facet-label" aria-hidden="true">标签</span>
      <div class="gallery-tags">
        <UiButton v-if="hasMoreTags || tagsExpanded" type="button" variant="ghost" size="sm"
                  class="gallery-tag-toggle gap-1 px-2 text-muted-foreground" :aria-controls="tagGroupId"
                  :aria-expanded="tagsExpanded" @click="tagsExpanded = !tagsExpanded">
          {{ tagsExpanded ? '收起标签' : '更多标签' }}
          <ChevronDown class="size-3.5 motion-safe:transition-transform" :class="{ 'rotate-180': tagsExpanded }" aria-hidden="true" />
        </UiButton>
        <GalleryFacetFilters :id="tagGroupId" :model-value="filters.tags" :options="visibleTagOptions" label="按标签筛选" removable
                             @update:model-value="update({ tags: $event }, route.query)" />
        <template v-if="tagsExpanded">
          <span v-if="tagStatus === 'pending'" role="status" class="text-sm text-muted-foreground">正在加载标签…</span>
          <UiButton v-else-if="tagStatus === 'error'" size="sm" variant="outline" @click="fetchTags()">重试加载标签</UiButton>
          <div v-else-if="popularTags && expandedTagLimit < popularTags.length" :key="expandedTagLimit" ref="tag-sentinel">
            <UiButton type="button" size="sm" variant="ghost" @click="expandedTagLimit += tagBatchSize">加载更多标签</UiButton>
          </div>
        </template>
      </div>
      <div v-if="hasFilters" class="gallery-filter-summary" :aria-busy="!currentPage && !error">
        <span v-if="displayedResults?.filtered && !error" role="status">
          {{ displayedResults.query ? `搜索「${displayedResults.query}」 · ` : '' }}已显示 {{ displayedResults.cards.length }} 件作品
        </span>
        <UiButton type="button" variant="outline" size="sm" @click="clearFilters">清除筛选</UiButton>
      </div>
    </div>
  </GalleryToolbar>

  <UiEmptyState v-if="error" role="alert">
    <ImageOff aria-hidden="true" />
    <h2>图库暂时无法加载</h2>
    <UiButton type="button" @click="reload">重试</UiButton>
  </UiEmptyState>
  <template v-else>
    <div v-if="facetsError" class="inline-status" role="status">
      部分筛选项加载失败
      <UiButton type="button" size="sm" variant="outline" @click="refreshFacets()">重试</UiButton>
    </div>
    <GalleryLoading v-if="!displayedResults" />
    <template v-else>
      <div class="gallery-results" :aria-busy="!currentPage">
        <Transition name="gallery-result" @before-leave="hideLeavingResults">
          <div :key="displayedResults.key" class="gallery-result">
            <GalleryMasonry v-if="displayedResults.cards.length" :items="displayedResults.cards" />
            <UiEmptyState v-else>
              <SearchX aria-hidden="true" />
              <h2>{{ displayedResults.filtered ? '没有找到匹配的作品' : '暂无已发布作品' }}</h2>
            </UiEmptyState>
          </div>
        </Transition>
      </div>
      <GalleryLoading v-if="loadingMore" />
      <div v-else-if="loadFailure" class="gallery-footer">
        <span role="status">更多作品加载失败</span>
        <UiButton type="button" variant="outline" @click="loadNext">重试</UiButton>
      </div>
      <div v-else-if="cursor && mounted && !canObserve" class="gallery-footer">
        <UiButton type="button" variant="outline" @click="loadNext">加载更多</UiButton>
      </div>
      <div v-else-if="cursor && !previewSlug" ref="sentinel" class="gallery-sentinel" aria-hidden="true" />
    </template>
  </template>
</template>

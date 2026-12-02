<script setup lang="ts">
import { ImageOff, SearchX } from '@lucide/vue'
import { useIntersectionObserver, useMounted } from '@vueuse/core'
import type { CatalogPage, Facets } from '~/types/catalog'

const route = useRoute()
const filterPath = computed(() => route.path === '/explore' ? '/explore' : '/')
const { get, update, reset } = useGalleryFilters()
const filters = computed(() => get(filterPath.value, route.query))
const filterKey = computed(() => JSON.stringify(filters.value))
const hasFilters = computed(() => Boolean(
  filters.value.q || filters.value.category || filters.value.model || filters.value.tag
  || filters.value.sort === 'popular',
))
const oldPages = useState<{ key: string; pages: CatalogPage[] }>('gallery-pages', () => ({ key: '', pages: [] }))
const appendedPages = computed(() => oldPages.value.key === filterKey.value ? oldPages.value.pages : [])
const requestFetch = useRequestFetch()
const pageSize = 12
const previewSlug = useGalleryPreview()

const [{ data: facets, error: facetsError, refresh: refreshFacets }, firstPage] = await Promise.all([
  useFetch<Facets>('/api/v1/facets', { key: 'catalog-facets' }),
  useAsyncData(() => 'catalog:' + filterKey.value, async (_app, { signal }) => {
    const key = filterKey.value
    const page = await requestFetch<CatalogPage>('/api/v1/cases', { query: { ...filters.value, limit: pageSize }, signal })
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
const cursor = computed(() => currentPage.value && (appendedPages.value.at(-1) ?? currentPage.value).nextCursor)
const categoryOptions = computed(() => [
  { value: 'all', label: '全部' },
  ...(facets.value?.categories ?? []).map(category => ({ value: category.slug, label: category.name })),
])
const modelOptions = computed(() => [
  { value: 'all', label: '全部模型' },
  ...(facets.value?.models ?? []).map(model => ({ value: model.slug, label: model.name })),
])
const tagOptions = computed(() => [
  { value: 'all', label: '全部标签' },
  ...(facets.value?.tags ?? []).map(tag => ({ value: tag.slug, label: tag.name })),
])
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

function setFilter(name: 'category' | 'model' | 'tag' | 'sort', value: string) {
  if (!value) return
  const patch = name === 'sort'
    ? { sort: value === 'popular' ? 'popular' as const : 'latest' as const }
    : { [name]: value === 'all' ? '' : value }
  update(filterPath.value, patch, route.query)
}

function stopLoading() {
  request?.abort()
  request = undefined
  loadingMore.value = false
  loadFailure.value = false
}
watch(filterKey, stopLoading)
onBeforeUnmount(stopLoading)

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
      query: { ...filters.value, cursor: next, limit: pageSize },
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

async function reload() {
  stopLoading()
  oldPages.value = { key: '', pages: [] }
  await Promise.all([refresh(), refreshFacets()])
}
</script>

<template>
  <h1 class="sr-only">{{ route.path === '/explore' ? '探索图库' : '发现作品' }}</h1>
  <div class="gallery-filters">
    <UiSegmentedControl :model-value="filters.category || 'all'" :options="categoryOptions"
                        label="按分类筛选" class="category-row" @update:model-value="setFilter('category', $event)" />
    <div class="facet-row">
      <UiSelect :model-value="filters.model || 'all'" :options="modelOptions" label="筛选模型"
                @update:model-value="setFilter('model', $event)" />
      <UiSelect :model-value="filters.tag || 'all'" :options="tagOptions" label="筛选标签"
                @update:model-value="setFilter('tag', $event)" />
      <UiSelect :model-value="filters.sort" :options="sortOptions" label="排序"
                @update:model-value="setFilter('sort', $event)" />
    </div>
  </div>

  <div v-if="error" class="empty-state" role="alert">
    <ImageOff aria-hidden="true" />
    <h2>图库暂时无法加载</h2>
    <UiButton type="button" @click="reload">重试</UiButton>
  </div>
  <template v-else>
    <div v-if="facetsError" class="inline-status" role="status">
      部分筛选项加载失败
      <UiButton type="button" size="sm" variant="outline" @click="refreshFacets()">重试</UiButton>
    </div>
    <GalleryLoading v-if="status === 'pending' && !currentPage" />
    <template v-else>
      <div v-if="hasFilters" class="results-bar">
        <span role="status">
          {{ filters.q ? `搜索「${filters.q}」 · ` : '' }}已显示 {{ items.length }} 件作品
        </span>
        <UiButton type="button" variant="outline" size="sm" @click="reset(filterPath)">清除筛选</UiButton>
      </div>
      <GalleryMasonry v-if="items.length" :items="items" />
      <div v-else class="empty-state">
        <SearchX aria-hidden="true" />
        <h2>{{ hasFilters ? '没有找到匹配的作品' : '暂无已发布作品' }}</h2>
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

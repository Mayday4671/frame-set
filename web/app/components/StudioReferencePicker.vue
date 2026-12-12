<script setup lang="ts">
import { Plus, RotateCcw } from '@lucide/vue'
import { useRafFn, watchDebounced } from '@vueuse/core'
import type { AdminPage } from '~/types/admin'
import type { ReferenceFacets, ReferenceImage, ReferenceItem, ReferenceLibrary } from '~/types/reference'

const props = defineProps<{ library: ReferenceLibrary; safe: boolean }>()
const emit = defineEmits<{ close: []; pick: [item: ReferenceItem, image: ReferenceImage] }>()
const libraryInfo = getReferenceLibrary(props.library)
const search = ref('')
const term = ref('')
const source = ref('_all')
const selectedFacets = ref<Record<string, string>>({})
const page = ref(1)
const pageSize = 12
const preview = shallowRef<{ item: ReferenceItem; image: ReferenceImage }>()
const previewSize = useImagePreviewSize(() => {
  const image = preview.value?.image
  return image && { src: image.url, width: image.width, height: image.height }
})
const libraryQuery = computed(() => ({ library: props.library, safe: props.safe }))
const { data: facets, status: facetStatus, error: facetError, refresh: refreshFacets } = useLazyFetch<ReferenceFacets>('/api/v1/references/facets',
  { query: libraryQuery, server: false })
const sourceOptions = computed(() => referenceSourceOptions(facets.value?.sources))
const visibleGroups = computed(() => referenceFacetGroups[props.library])
const facetGroups = computed(() => visibleGroups.value.flatMap(group => {
  const options = (facets.value?.values ?? [])
    .filter(value => value.groupKey === group.key && (!props.safe || !value.contentSensitive))
    .map(value => ({ value: `${value.groupKey}:${value.valueKey}`, label: value.label }))
  return options.length ? [{ ...group, options: [{ value: '_all', label: `全部${group.label}` }, ...options] }] : []
}))
const facetQuery = computed(() => Object.values(selectedFacets.value).filter(value => value !== '_all').join(','))
const hasFilters = computed(() => source.value !== '_all' || Boolean(facetQuery.value))
const query = computed(() => ({
  ...libraryQuery.value, q: term.value, source: source.value === '_all' ? undefined : source.value,
  facet: facetQuery.value || undefined, page: page.value, pageSize,
}))
const { data, status, error, refresh } = useLazyFetch<AdminPage<ReferenceItem>>('/api/v1/references', { query, server: false })
const loadingCards = computed(() => status.value === 'idle' || status.value === 'pending')
const cards = computed(() => (data.value?.items ?? []).flatMap(item => {
  if (props.safe && item.sensitive) return []
  const image = referenceCoverImage(item.library, item.images)
  return image ? [{ item, image }] : []
}))
const cardsPerFrame = 4
const visibleCardCount = ref(cardsPerFrame)
const { pause: pauseCards, resume: resumeCards } = useRafFn(() => {
  visibleCardCount.value = Math.min(visibleCardCount.value + cardsPerFrame, cards.value.length)
  if (visibleCardCount.value >= cards.value.length) pauseCards()
}, { immediate: false })
watch([cards, loadingCards, preview], ([items, busy, currentPreview]) => {
  pauseCards()
  visibleCardCount.value = cardsPerFrame
  if (!busy && !currentPreview && items.length > cardsPerFrame) resumeCards()
}, { immediate: true })
const listTop = useTemplateRef<HTMLElement>('list-top')

function applySearch() {
  const next = search.value.trim()
  if (term.value === next) return
  term.value = next
  goToPage(1)
}
watchDebounced(search, applySearch, { debounce: 250 })
watch(() => props.safe, () => {
  preview.value = undefined
  clearFilters()
})

function selectSource(value: string) {
  source.value = value
  goToPage(1)
}

function selectFacet(group: string, value: string) {
  selectedFacets.value = { ...selectedFacets.value, [group]: value }
  goToPage(1)
}

function clearFilters() {
  source.value = '_all'
  selectedFacets.value = {}
  goToPage(1)
}

function goToPage(next: number) {
  page.value = next
  listTop.value?.scrollIntoView({ block: 'start' })
}

const highlightedId = ref<number>()
watch(query, () => { highlightedId.value = undefined })

function showPreview(item: ReferenceItem, image: ReferenceImage) {
  preview.value = { item, image }
  listTop.value?.scrollIntoView({ block: 'start' })
}
</script>

<template>
  <UiDialog :open="true" :title="`选择${libraryInfo.short}`" :wide="!!preview"
            :panel-style="previewSize.style.value"
            :panel-class="preview ? 'studio-reference-picker admin-media-dialog' : 'studio-reference-picker h-[90dvh] max-w-5xl'"
            @update:open="value => { if (!value) emit('close') }">
    <div v-if="preview" class="admin-media-split">
      <div class="admin-media-art">
        <ReferenceImageViewer :src="preview.image.url" :alt="preview.image.alt || preview.item.title"
                              class="h-full" fill @size="previewSize.measure" />
      </div>
      <div class="admin-media-fields space-y-5">
        <h3 class="text-xl font-semibold">{{ preview.item.title }}</h3>
        <div class="flex flex-wrap items-center gap-3 text-sm text-muted-foreground">
          <span>{{ preview.item.source.name }}</span>
          <span v-if="previewSize.size.value">{{ previewSize.size.value.width }} × {{ previewSize.size.value.height }}</span>
        </div>
        <div v-if="preview.item.facets.length" class="flex flex-wrap gap-2">
          <UiBadge v-for="facet in preview.item.facets" :key="`${facet.group}:${facet.key}`" variant="outline">{{ facet.label }}</UiBadge>
        </div>
        <div v-if="preview.item.images.length > 1" class="flex flex-wrap gap-2" role="group" aria-label="选择参考图视角">
          <UiButton v-for="(image, index) in preview.item.images" :key="index" type="button" size="sm"
                    :variant="preview.image === image ? 'default' : 'outline'"
                    :aria-pressed="preview.image === image" @click="preview = { item: preview.item, image }">
            {{ referenceImageLabel(image) }}
          </UiButton>
        </div>
        <p v-if="preview.item.description" class="whitespace-pre-wrap leading-relaxed">{{ preview.item.description }}</p>
        <p v-if="preview.item.prompt" class="whitespace-pre-wrap leading-relaxed text-muted-foreground">{{ preview.item.prompt }}</p>
      </div>
    </div>
    <div v-else ref="list-top" class="space-y-4 pt-2 pb-5">
      <div class="flex items-center gap-4">
        <InspiraHaloSearch v-model="search" appearance="toolbar" class="min-w-0 flex-1" :label="`搜索${libraryInfo.short}`"
                           :placeholder="`搜索${libraryInfo.short}…`" :maxlength="120" :has-applied-query="Boolean(term)"
                           @submit="applySearch" @clear="applySearch" />
        <span class="hidden text-xs text-muted-foreground sm:inline pointer-coarse:hidden">双击卡片直接选用</span>
      </div>
      <div v-if="sourceOptions.length > 1 || facetGroups.length" class="flex flex-wrap items-center gap-2" role="group" aria-label="图库筛选">
        <UiSelect v-if="sourceOptions.length > 1" :model-value="source" :options="sourceOptions" label="素材来源"
                  appearance="filter" size="sm" lazy-options portal-to=".studio-reference-picker" class="w-36 max-w-full sm:w-40"
                  @update:model-value="selectSource" />
        <UiSelect v-for="group in facetGroups" :key="group.key" :model-value="selectedFacets[group.key] ?? '_all'"
                  :options="group.options" :label="group.label" appearance="filter" size="sm" lazy-options
                  portal-to=".studio-reference-picker" class="w-36 max-w-full sm:w-40"
                  @update:model-value="selectFacet(group.key, $event)" />
        <UiButton v-if="hasFilters" type="button" size="sm" variant="ghost" @click="clearFilters">
          <RotateCcw aria-hidden="true" /> 清空筛选
        </UiButton>
      </div>
      <div v-else-if="facetStatus === 'idle' || facetStatus === 'pending'" class="flex flex-wrap gap-2" aria-hidden="true">
        <ShadcnSkeleton v-for="group in visibleGroups" :key="group.key" :animated="false" class="h-8 w-36 max-w-full sm:w-40" />
      </div>
      <div v-else-if="facetError" class="flex items-center gap-2 text-sm text-muted-foreground" role="status">
        分类暂时无法加载。
        <UiButton type="button" size="sm" variant="ghost" @click="refreshFacets()">重试分类</UiButton>
      </div>
      <p v-if="loadingCards" class="sr-only" role="status">正在加载参考素材…</p>
      <div :aria-busy="loadingCards">
        <div v-if="loadingCards" class="grid grid-cols-2 gap-3 md:grid-cols-3 lg:grid-cols-4" aria-hidden="true">
          <ShadcnSkeleton v-for="index in 8" :key="index" :animated="false" class="aspect-[4/5] rounded-xl" />
        </div>
        <div v-else-if="error" class="space-y-2 py-8 text-center" role="alert">
          <p class="text-sm text-muted-foreground">参考图库暂时无法加载。</p>
          <UiButton type="button" size="sm" variant="outline" @click="refresh()">重试</UiButton>
        </div>
        <p v-else-if="!cards.length" class="py-8 text-center text-sm text-muted-foreground">
          {{ term || hasFilters ? '没有匹配的参考素材。' : '图库暂无可选素材。' }}
        </p>
        <div v-else class="grid grid-cols-2 items-start gap-3 md:grid-cols-3 lg:grid-cols-4">
          <ReferenceCard v-for="{ item, image } in cards.slice(0, visibleCardCount)" :key="item.id" :item="item" :image="image"
                         :related="item.images" compact class="cursor-pointer select-none"
                         :highlighted="highlightedId === item.id" @click="highlightedId = item.id"
                         @pick="emit('pick', item, $event)" @dblclick.prevent="emit('pick', item, image)"
                         @preview="showPreview(item, $event)" />
        </div>
      </div>
      <UiPagination v-if="data && data.total > pageSize" :page="data.page" :page-size="pageSize" :total="data.total"
                    :page-sizes="[]" :busy="loadingCards" label="参考图库分页" @page="goToPage" />
    </div>
    <template v-if="preview" #footer>
      <UiButton type="button" variant="outline" @click="preview = undefined">返回图库</UiButton>
      <UiButton type="button" @click="emit('pick', preview.item, preview.image)">
        <Plus aria-hidden="true" /> 选用这张
      </UiButton>
    </template>
  </UiDialog>
</template>

<style scoped>
:deep(.reference-card :is(.reference-media-badge, .reference-card-actions button)) {
  backdrop-filter: none;
}
</style>

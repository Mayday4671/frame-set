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
const selectedFacets = ref<Record<string, string>>({})
const page = ref(1)
const pageSize = 12
const preview = shallowRef<{ item: ReferenceItem; image: ReferenceImage }>()
const libraryQuery = computed(() => ({ library: props.library, safe: props.safe }))
const { data: facets, status: facetStatus, error: facetError, refresh: refreshFacets } = useLazyFetch<ReferenceFacets>('/api/v1/references/facets',
  { query: libraryQuery, server: false })
const visibleGroups = computed(() => referenceFacetGroups[props.library])
const facetGroups = computed(() => visibleGroups.value.flatMap(group => {
  const options = (facets.value?.values ?? [])
    .filter(value => value.groupKey === group.key && (!props.safe || !value.contentSensitive))
    .map(value => ({ value: `${value.groupKey}:${value.valueKey}`, label: value.label }))
  return options.length ? [{ ...group, options: [{ value: '_all', label: `全部${group.label}` }, ...options] }] : []
}))
const facetQuery = computed(() => Object.values(selectedFacets.value).filter(value => value !== '_all').join(','))
const query = computed(() => ({
  ...libraryQuery.value, q: term.value, facet: facetQuery.value || undefined, page: page.value, pageSize,
}))
const { data, status, error, refresh } = useLazyFetch<AdminPage<ReferenceItem>>('/api/v1/references', { query, server: false })
const loadingCards = computed(() => status.value === 'idle' || status.value === 'pending')
const cards = computed(() => (data.value?.items ?? []).flatMap(item => {
  if (props.safe && item.sensitive) return []
  const image = (item.library === 'pose' ? item.images.find(image => image.variant === 'mannequin') : undefined) ?? item.images[0]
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
  clearFacets()
})

function selectFacet(group: string, value: string) {
  selectedFacets.value = { ...selectedFacets.value, [group]: value }
  goToPage(1)
}

function clearFacets() {
  selectedFacets.value = {}
  goToPage(1)
}

function goToPage(next: number) {
  page.value = next
  listTop.value?.scrollIntoView({ block: 'start' })
}

function showPreview(item: ReferenceItem, image: ReferenceImage) {
  preview.value = { item, image }
  listTop.value?.scrollIntoView({ block: 'start' })
}
</script>

<template>
  <UiDialog :open="true" :title="`选择${libraryInfo.short}`"
            :panel-class="preview ? 'studio-reference-picker max-w-5xl' : 'studio-reference-picker h-[90dvh] max-w-5xl'"
            @update:open="value => { if (!value) emit('close') }">
    <div ref="list-top" class="space-y-4 pt-2 pb-5">
      <template v-if="preview">
        <div class="flex flex-wrap items-center gap-2">
          <UiButton type="button" variant="ghost" size="sm" @click="preview = undefined">
            返回图库
          </UiButton>
          <span class="min-w-0 flex-1 break-words text-sm font-medium">{{ preview.item.title }}</span>
          <UiButton type="button" size="sm" @click="emit('pick', preview.item, preview.image)">
            <Plus aria-hidden="true" /> 选用这张
          </UiButton>
        </div>
        <div class="h-[min(50dvh,480px)] overflow-hidden rounded-lg border border-border bg-muted">
          <ReferenceImageViewer :src="preview.image.url" :alt="preview.image.alt || preview.item.title" class="h-full" fill />
        </div>
        <div v-if="preview.item.images.length > 1" class="flex flex-wrap gap-2" role="group" aria-label="选择参考图视角">
          <UiButton v-for="(image, index) in preview.item.images" :key="index" type="button" variant="outline" size="sm"
                    :aria-pressed="preview.image === image" @click="preview = { item: preview.item, image }">
            {{ referenceImageLabel(image) }}
          </UiButton>
        </div>
      </template>
      <template v-else>
        <InspiraHaloSearch v-model="search" appearance="toolbar" :label="`搜索${libraryInfo.short}`"
                           :placeholder="`搜索${libraryInfo.short}…`" :maxlength="120" :has-applied-query="Boolean(term)"
                           @submit="applySearch" @clear="applySearch" />
        <div v-if="facetGroups.length" class="flex flex-wrap items-center gap-2" role="group" aria-label="图库分类">
          <UiSelect v-for="group in facetGroups" :key="group.key" :model-value="selectedFacets[group.key] ?? '_all'"
                    :options="group.options" :label="group.label" appearance="filter" size="sm" lazy-options
                    portal-to=".studio-reference-picker" class="w-36 max-w-full sm:w-40"
                    @update:model-value="selectFacet(group.key, $event)" />
          <UiButton v-if="facetQuery" type="button" size="sm" variant="ghost" @click="clearFacets">
            <RotateCcw aria-hidden="true" /> 清空分类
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
            {{ term || facetQuery ? '没有匹配的参考素材。' : '图库暂无可选素材。' }}
          </p>
          <div v-else class="grid grid-cols-2 items-start gap-3 md:grid-cols-3 lg:grid-cols-4">
            <ReferenceCard v-for="{ item, image } in cards.slice(0, visibleCardCount)" :key="item.id" :item="item" :image="image"
                           :related="item.images" compact
                           @pick="emit('pick', item, $event)" @preview="showPreview(item, $event)" />
          </div>
        </div>
        <UiPagination v-if="data && data.total > pageSize" :page="data.page" :page-size="pageSize" :total="data.total"
                      :page-sizes="[]" :busy="loadingCards" label="参考图库分页" @page="goToPage" />
      </template>
    </div>
  </UiDialog>
</template>

<style scoped>
:deep(.reference-card :is(.reference-media-badge, .reference-card-actions button)) {
  backdrop-filter: none;
}
</style>

<script setup lang="ts">
/**
 * AI 角色合成台「从图库或收藏选择主图/底图」弹窗。
 * 支持按关键词检索、滚动加载公开案例、多图案例逐图选图并转换为合成台底图输入。
 */
import { useToastManager } from 'reka-ui'

import { ArrowLeft } from '@lucide/vue'
import { useIntersectionObserver, watchDebounced } from '@vueuse/core'
import type { CatalogCard, CatalogDetail, CatalogPage, Cover } from '~/types/catalog'
import type { LocalReferenceUpload } from '~/utils/localReferenceImage'

export type StudioBaseImageSource = 'gallery' | 'favorites'

const open = defineModel<boolean>('open', { required: true })
const props = defineProps<{ initialSource: StudioBaseImageSource; admin?: boolean }>()
const emit = defineEmits<{ pick: [image: LocalReferenceUpload] }>()
const { slugs, ready, busy, problem, sync } = useFavorites()
const { requireFavoriteAccess } = useFavoriteAccess()
const source = ref<string>(props.initialSource)
function selectSource(value: string) {
  if (value === 'favorites' && !requireFavoriteAccess()) return
  source.value = value
}

const sourceOptions = [
  { value: 'gallery', label: '图库' },
  { value: 'favorites', label: '收藏作品' },
]
const search = ref('')
const keyword = ref('')
function applySearch() {
  keyword.value = search.value.trim()
}
watchDebounced(search, applySearch, { debounce: 250 })
const detail = shallowRef<CatalogDetail>()
const selecting = ref(false)
const { add: notify } = useToastManager()
let selectionRequest: AbortController | undefined

const galleryKey = computed(() => `studio-base-gallery:${source.value === 'gallery' ? keyword.value : 'closed:'}`)
const { data: gallery, status: galleryStatus, error: galleryError, refresh: refreshGallery } = useLazyAsyncData(
  galleryKey, (_app, { signal }) => source.value === 'gallery'
    ? $fetch<CatalogPage>('/api/v1/cases', { query: { q: keyword.value, limit: 16 }, signal })
    : Promise.resolve({ items: [], nextCursor: null }),
  { server: false, default: () => ({ items: [], nextCursor: null }) },
)
const extraPages = shallowRef<CatalogPage[]>([])
const loadingMore = ref(false)
const loadMoreError = ref(false)
let pageRequest: AbortController | undefined

const favoritesKey = computed(() => `studio-base-saved:${source.value === 'favorites' && ready.value ? slugs.value.join(',') : ''}`)
const { data: saved, status: savedStatus, error: savedError, refresh: refreshSaved } = useLazyAsyncData(
  favoritesKey, async (_app, { signal }) => {
    if (source.value !== 'favorites' || !ready.value) return []
    const wanted = [...slugs.value]
    const batches: Promise<CatalogCard[]>[] = []
    for (let offset = 0; offset < wanted.length; offset += 24) {
      batches.push($fetch('/api/v1/saved-cases', {
        query: { slugs: wanted.slice(offset, offset + 24).join(',') }, signal,
      }))
    }
    const cards = new Map((await Promise.all(batches)).flat().map(card => [card.slug, card]))
    return wanted.flatMap(slug => cards.get(slug) ?? [])
  },
  { server: false, default: () => [] },
)

const cards = computed(() => {
  if (source.value === 'gallery') return [...gallery.value.items, ...extraPages.value.flatMap(page => page.items)]
  const q = keyword.value.toLowerCase()
  return saved.value.filter(card => !q || [card.title, card.category.name, card.model?.name]
    .some(text => text?.toLowerCase().includes(q)))
})
const nextCursor = computed(() => (extraPages.value.at(-1) ?? gallery.value).nextCursor)
const loading = computed(() => source.value === 'gallery' ? galleryStatus.value === 'pending'
  : busy.value || savedStatus.value === 'pending')
const loadError = computed(() => source.value === 'gallery' ? Boolean(galleryError.value)
  : Boolean(problem.value || savedError.value))

// 弹窗独立滚动，以内容区为观察范围，提前约一行加载。追加后重新观察，首屏未满时继续补齐。
const sentinel = useTemplateRef<HTMLElement>('sentinel')
const scrollRoot = computed(() => sentinel.value?.closest<HTMLElement>('.studio-base-scroll'))
const { isSupported: canObserve } = useIntersectionObserver(sentinel, ([entry]) => {
  if (entry?.isIntersecting && entry.target === sentinel.value) void loadMore()
}, { root: scrollRoot, rootMargin: '0px 0px 300px 0px' })

function resetPages() {
  pageRequest?.abort()
  pageRequest = undefined
  extraPages.value = []
  loadingMore.value = false
  loadMoreError.value = false
}

function resetSelection() {
  selectionRequest?.abort()
  selectionRequest = undefined
  detail.value = undefined
  selecting.value = false
}

watch(galleryKey, resetPages)
watch(source, resetSelection)
onBeforeUnmount(() => {
  resetPages()
  resetSelection()
})

async function retryList() {
  if (source.value === 'gallery') return refreshGallery()
  if (problem.value) await sync()
  return refreshSaved()
}

async function loadMore() {
  const cursor = nextCursor.value
  if (!open.value || source.value !== 'gallery' || detail.value || galleryStatus.value !== 'success'
    || !cursor || loadingMore.value) return
  const controller = new AbortController()
  pageRequest = controller
  loadingMore.value = true
  loadMoreError.value = false
  try {
    const page = await $fetch<CatalogPage>('/api/v1/cases', {
      query: { q: keyword.value, cursor, limit: 16 }, signal: controller.signal,
    })
    if (controller.signal.aborted) return
    // 游标未推进时停止自动翻页，避免重复追加同一批作品。
    if (page.nextCursor === cursor) {
      loadMoreError.value = true
      return
    }
    extraPages.value = [...extraPages.value, page]
  } catch {
    if (!controller.signal.aborted) loadMoreError.value = true
  } finally {
    if (pageRequest === controller) {
      pageRequest = undefined
      loadingMore.value = false
    }
  }
}

async function select(action: (signal: AbortSignal) => Promise<void>) {
  if (selecting.value) return
  const controller = new AbortController()
  selectionRequest = controller
  selecting.value = true
  try {
    await action(controller.signal)
  } catch (error) {
    if (!controller.signal.aborted) {
      notify({ status: 'error', title: error instanceof Error ? error.message : '无法读取所选图片，请重试。' })
    }
  } finally {
    if (selectionRequest === controller) {
      selectionRequest = undefined
      selecting.value = false
    }
  }
}

async function loadImage(card: CatalogCard, cover: Cover, signal: AbortSignal) {
  const directSignal = AbortSignal.any([signal, AbortSignal.timeout(10_000)])
  let response = await fetch(cover.url, { signal: directSignal }).catch(() => null)
  if (signal.aborted) return
  if (!response?.ok) {
    const params = new URLSearchParams({ slug: card.slug, position: String(cover.position) })
    const proxySignal = AbortSignal.any([signal, AbortSignal.timeout(18_000)])
    response = await fetch(`/api/studio/reference-image?${params}`, { signal: proxySignal }).catch(() => null)
  }
  if (response?.status === 413) throw new Error('这张图片超过 15 MB，请选择其他图片。')
  if (!response?.ok) throw new Error('暂时无法读取该图片，请重试或选择其他图片。')
  const blob = await response.blob()
  const image = await readLocalReferenceFile(new File([blob], `${card.title}.image`, { type: blob.type }))
  if (!image.width || !image.height) throw new Error('这张图片无法解码，请选择其他图片。')
  if (signal.aborted) return
  emit('pick', image)
  open.value = false
}

function chooseCard(card: CatalogCard) {
  return select(async signal => {
    const result = await $fetch<CatalogDetail>(`/api/v1/cases/${card.slug}`, { signal })
      .catch(() => { throw new Error('暂时无法读取作品图片，请重试。') })
    if (signal.aborted) return
    if (result.images.length > 1) detail.value = result
    else await loadImage(card, result.images[0]?.media ?? card.cover, signal)
  })
}
</script>

<template>
  <UiDialog v-model:open="open" title="选择主图" panel-class="max-w-4xl" body-class="studio-base-scroll">
    <div class="space-y-3 pt-2 pb-5" :aria-busy="loading || selecting">
      <div v-if="detail" class="flex flex-wrap items-center gap-2">
        <UiButton type="button" variant="ghost" size="sm" @click="resetSelection()">
          <ArrowLeft v-if="!admin" aria-hidden="true" /> 返回作品
        </UiButton>
        <p class="min-w-0 break-words text-sm font-medium">{{ detail.summary.title }}</p>
      </div>
      <div v-else class="flex flex-wrap items-center gap-3">
        <UiSegmentedControl :model-value="source" :options="sourceOptions" label="主图来源" @update:model-value="selectSource" />
        <InspiraHaloSearch v-model="search" appearance="toolbar" class="min-w-52 flex-1" label="搜索作品"
                           placeholder="搜索作品…" :maxlength="120" :has-applied-query="Boolean(keyword)"
                           @submit="applySearch" @clear="applySearch" />
      </div>

      <p v-if="selecting" class="text-sm text-muted-foreground" role="status">正在读取图片…</p>

      <div v-if="detail" class="grid grid-cols-2 gap-3 sm:grid-cols-4">
        <GalleryCardSurface v-for="({ media }, index) in detail.images" :key="media.position"
                            :slug="`${detail.summary.slug}-${media.position}`" class="m-0 min-w-0">
          <button type="button" class="gallery-card-link focus-visible:outline-2 focus-visible:outline-primary"
                  :disabled="selecting" @click="select(signal => loadImage(detail!.summary, media, signal))">
            <UiImageReveal class="gallery-card-cover">
              <ReferencePicture :image="media" alt="" loading="lazy" decoding="async" class="aspect-[4/5] w-full object-cover text-xs">
                图片暂不可用
              </ReferencePicture>
            </UiImageReveal>
            <span class="card-copy"><span class="card-title">选用第 {{ index + 1 }} 张</span></span>
          </button>
        </GalleryCardSurface>
      </div>
      <p v-else-if="loading" class="py-8 text-center text-sm text-muted-foreground" role="status">正在加载作品…</p>
      <div v-else-if="loadError" class="space-y-2 py-8 text-center" role="alert">
        <p class="text-sm text-muted-foreground">{{ source === 'favorites' ? '收藏暂时无法加载。' : '图库暂时无法加载。' }}</p>
        <UiButton type="button" size="sm" variant="outline" @click="retryList()">重试</UiButton>
      </div>
      <p v-else-if="!cards.length" class="py-8 text-center text-sm text-muted-foreground">
        {{ keyword ? '没有匹配的作品。' : source === 'favorites' ? '还没有收藏的图库作品。' : '图库暂无作品。' }}
      </p>
      <template v-else>
        <div class="grid grid-cols-2 gap-3 sm:grid-cols-4">
          <GalleryCardSurface v-for="card in cards" :key="card.slug" :slug="card.slug" class="m-0 min-w-0">
            <button type="button" class="gallery-card-link focus-visible:outline-2 focus-visible:outline-primary"
                    :disabled="selecting" @click="chooseCard(card)">
              <UiImageReveal class="gallery-card-cover">
                <ReferencePicture :image="card.cover" alt="" loading="lazy" decoding="async" class="aspect-[4/5] w-full object-cover text-xs">
                  封面暂不可用
                </ReferencePicture>
              </UiImageReveal>
              <span class="card-copy"><span class="card-title truncate" :title="card.title">{{ card.title }}</span></span>
            </button>
          </GalleryCardSurface>
        </div>
        <template v-if="source === 'gallery' && nextCursor">
          <p v-if="loadingMore" class="text-center text-sm text-muted-foreground" role="status">正在加载更多作品…</p>
          <div v-else-if="loadMoreError || !canObserve" class="flex justify-center">
            <UiButton type="button" variant="outline" size="sm" @click="loadMore()">
              {{ loadMoreError ? '重试加载更多' : '加载更多' }}
            </UiButton>
          </div>
          <div v-else ref="sentinel" class="gallery-sentinel" aria-hidden="true" />
        </template>
      </template>
    </div>
  </UiDialog>
</template>

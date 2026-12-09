<script setup lang="ts">
import { useEventListener, useResizeObserver } from '@vueuse/core'
import type { PromptDetail, PromptPage } from '~/types/catalog'

/**
 * 前台纯提示词浏览页（/prompts）。
 * 根据视口高度与网格列数动态计算每页条数与行高，支持关键词检索、页码分页及页内详情弹窗。
 */
useSeoMeta({ title: '纯提示词', description: '浏览并复制创作提示词，使用自己的生图工具生成作品。' })
const route = useRoute()
const baseRowHeight = 200
const pageSize = ref(1)
const fittedRows = ref(1)
const fittedColumns = ref(1)
const fittedRowHeight = ref<number | null>(null)
const grid = useTemplateRef<HTMLUListElement>('grid')
const pagination = useTemplateRef<HTMLDivElement>('pagination')
const q = computed(() => queryValue(route.query.q))
const page = computed(() => {
  const value = Number(queryValue(route.query.page))
  return Number.isInteger(value) && value >= 1 && value <= 2_147_483_647 ? value : 1
})
const search = ref(q.value)
watch(q, value => { search.value = value })
watch([page, q], () => { window.scrollTo({ top: 0, behavior: 'instant' }) }, { flush: 'post' })
const { data, status, error, refresh } = await useFetch<PromptPage>('/api/v1/prompts', {
  query: computed(() => ({ q: q.value || undefined, page: page.value, limit: pageSize.value })),
})
const gridRowHeight = computed(() => {
  if (!fittedRowHeight.value) return `${baseRowHeight}px`
  const count = data.value?.items.length ?? 0
  return count > (fittedRows.value - 1) * fittedColumns.value ? `${fittedRowHeight.value}px` : `${baseRowHeight}px`
})

/** 按当前容器可视高度与列数动态估算一屏正好容纳的行数、每页条数与自适应行高 */
function fitPage() {
  const list = grid.value
  const main = list?.closest('main')
  if (!list || !main) return

  const style = getComputedStyle(list)
  const columns = style.gridTemplateColumns.split(' ').length
  const gap = parseFloat(style.rowGap) || 18

  const gridTop = list.getBoundingClientRect().top + window.scrollY
  const bottomPadding = parseFloat(getComputedStyle(main).paddingBottom)
  const minimumFooter = list.clientWidth < 520 ? 96 : 64
  const footerHeight = Math.max(minimumFooter, pagination.value?.offsetHeight ?? 0)
  const available = document.documentElement.clientHeight - gridTop - bottomPadding - footerHeight
  const rows = Math.max(1, Math.floor((available + gap) / (baseRowHeight + gap)))
  fittedRows.value = rows
  fittedColumns.value = columns
  pageSize.value = Math.min(rows, Math.floor(50 / columns)) * columns
  const stretched = Math.floor((available - (rows - 1) * gap) / rows)
  fittedRowHeight.value = list.clientWidth >= 520 && stretched > baseRowHeight
    ? Math.min(260, stretched)
    : null
}

onMounted(fitPage)
useEventListener('resize', fitPage)
useResizeObserver([grid, pagination], fitPage)

const activePrompt = ref<PromptPage['items'][number] | null>(null)
const { data: preview, error: previewError, refresh: refreshPreview } = useLazyAsyncData(
  () => `prompt-preview:${activePrompt.value?.slug ?? ''}`,
  async (_app, { signal }) => {
    const slug = activePrompt.value?.slug
    if (!slug) return null
    const detail = await $fetch<PromptDetail>(`/api/v1/prompts/${encodeURIComponent(slug)}`, { signal })
    return { slug, detail }
  },
  { server: false },
)
const detail = computed(() => preview.value?.slug === activePrompt.value?.slug ? preview.value?.detail : null)

/** 切换页码并同步到 URL 查询参数 */
function goToPage(value: number) {
  return navigateTo({ path: '/prompts', query: { q: q.value || undefined, page: value > 1 ? value : undefined } })
}

/** 提交或清空搜索关键词并重置回第 1 页 */
function applySearch(value: string) {
  return navigateTo({ path: '/prompts', query: { q: value.trim() || undefined } })
}

/** 关闭纯提示词详情弹窗 */
function closePreview(open: boolean) {
  if (!open) activePrompt.value = null
}
</script>

<template>
  <section class="prompts-page">
    <h1 class="sr-only">纯提示词</h1>
    <UiCard class="mb-4 px-4 py-3">
      <InspiraHaloSearch v-model="search" appearance="toolbar" class="max-w-xl" label="搜索纯提示词"
                         placeholder="搜索提示词、标题或作者…" :maxlength="120" :has-applied-query="!!q"
                         @submit="applySearch(search)" @clear="applySearch('')" />
    </UiCard>

    <ul ref="grid" class="prompt-card-grid grid grid-cols-1 gap-[18px] min-[480px]:grid-cols-2 md:grid-cols-3 lg:grid-cols-4 xl:grid-cols-5"
        :style="{ '--prompt-row-height': gridRowHeight }">
      <GalleryCardSurface v-for="item in status === 'success' ? data?.items : []" :key="item.slug" :slug="item.slug" as="li" class="m-0 min-w-0">
        <button type="button" class="gallery-card-link h-full focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-primary"
                :aria-labelledby="`prompt-${item.slug}`" aria-haspopup="dialog" @click="activePrompt = item">
          <InspiraCard3dItem as="span" class="card-copy flex h-full flex-col" :translate-z="10">
            <span :id="`prompt-${item.slug}`" class="card-title line-clamp-2 [overflow-wrap:anywhere]">{{ item.title }}</span>
            <span class="mt-2 line-clamp-5 text-[13px] leading-5 text-muted-foreground [overflow-wrap:anywhere]">{{ item.preview }}</span>
            <span v-if="item.author || item.category !== '未分类'" class="card-meta mt-auto truncate pt-2">
              <template v-if="item.category !== '未分类'">{{ item.category }}<template v-if="item.author"> · </template></template>{{ item.author }}
            </span>
          </InspiraCard3dItem>
        </button>
      </GalleryCardSurface>
    </ul>
    <UiEmptyState v-if="error" role="alert">
      <h2>提示词暂时无法加载</h2>
      <UiButton type="button" variant="ghost" @click="refresh()">重试</UiButton>
    </UiEmptyState>
    <GalleryLoading v-else-if="status === 'pending'" label="正在搜索提示词" />
    <UiEmptyState v-else-if="!data?.items.length">
      <h2>{{ q ? '没有匹配的提示词' : '暂无已发布的提示词' }}</h2>
      <UiButton v-if="q" type="button" variant="ghost" @click="applySearch('')">清空搜索</UiButton>
    </UiEmptyState>

    <div v-if="data?.total && !error" ref="pagination" class="mt-auto pt-4">
      <UiPagination label="提示词分页" :page="data.page" :page-size="pageSize" :total="data.total"
                    :page-sizes="[]" :busy="status === 'pending'" @page="goToPage" />
    </div>
  </section>

  <UiDialog :open="Boolean(activePrompt)" :title="detail?.title ?? activePrompt?.title ?? '提示词详情'"
            :body-key="activePrompt?.slug" panel-class="max-w-3xl" @update:open="closePreview">
    <div class="pb-6">
      <PromptDetailContent v-if="detail" :detail="detail" heading="h3" />
      <UiEmptyState v-else-if="previewError" role="alert">
        <h3>{{ previewError.statusCode === 404 ? '提示词已下架或不存在' : '提示词暂时无法加载' }}</h3>
        <UiButton v-if="previewError.statusCode !== 404" type="button" variant="ghost" @click="refreshPreview()">重试</UiButton>
      </UiEmptyState>
      <div v-else class="mt-4" role="status" aria-label="正在加载提示词">
        <ShadcnSkeleton class="h-44 w-full rounded-lg" aria-hidden="true" />
      </div>
    </div>
  </UiDialog>
</template>

<style scoped>
.prompts-page { display: flex; flex-direction: column; }
@media (min-width: 821px) {
  .prompts-page { min-height: calc(100dvh - var(--site-header-height) - 34px); }
}
.prompt-card-grid { grid-auto-rows: var(--prompt-row-height, 12.5rem); }
.prompt-card-grid :deep(.gallery-card-surface) { height: 100%; }
</style>

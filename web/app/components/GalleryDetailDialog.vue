<script setup lang="ts">
/** 在保留图库位置和筛选条件的情况下展示作品详情。 */
import type { CatalogDetail } from '~/types/catalog'

const route = useRoute()
const slug = useGalleryPreview()
watch(() => route.fullPath, () => { slug.value = legacyGalleryPreviewSlug(route) }, { immediate: true })
const { data, error, refresh } = useLazyAsyncData(
  () => 'gallery-preview:' + (slug.value ?? ''),
  (_app, { signal }) => {
    const current = slug.value
    return current
      ? $fetch<CatalogDetail>(`/api/v1/cases/${encodeURIComponent(current)}`, { signal })
      : Promise.resolve(null)
  },
  { server: false },
)
const detail = computed(() => data.value?.summary.slug === slug.value ? data.value : null)

function close(nextOpen: boolean) {
  if (!nextOpen) slug.value = null
}
</script>

<template>
  <UiDialog :open="Boolean(slug)" :body-key="slug ?? undefined" :title="detail?.summary.title ?? '作品详情'"
            description="查看作品图片和对应的提示词" wide @update:open="close">
    <CaseDetailContent v-if="detail" :key="detail.summary.slug" :detail="detail" in-dialog />
    <UiEmptyState v-else-if="error" role="alert">
      <h2>{{ error.statusCode === 404 ? '作品已下架或不存在' : '作品详情暂时无法加载' }}</h2>
      <UiButton v-if="error.statusCode !== 404" type="button" @click="refresh()">重试</UiButton>
    </UiEmptyState>
    <div v-else class="grid w-full grid-cols-1 gap-5 min-[651px]:grid-cols-[minmax(0,48%)_minmax(0,1fr)]" role="status" aria-label="正在加载作品">
      <ShadcnSkeleton class="h-[min(56dvh,480px)] w-full rounded-xl" aria-hidden="true" />
      <div class="grid content-start gap-4 py-1">
        <div class="flex items-center justify-between gap-3">
          <ShadcnSkeleton class="h-7 w-2/3 rounded-md" aria-hidden="true" />
          <ShadcnSkeleton class="size-9 rounded-md" aria-hidden="true" />
        </div>
        <div class="flex items-center justify-between gap-2">
          <ShadcnSkeleton class="h-8 w-36 rounded-md" aria-hidden="true" />
          <ShadcnSkeleton class="h-8 w-20 rounded-md" aria-hidden="true" />
        </div>
        <ShadcnSkeleton class="h-44 w-full rounded-lg" aria-hidden="true" />
        <div class="grid grid-cols-2 gap-3 border-t border-border pt-3 min-[651px]:grid-cols-4">
          <ShadcnSkeleton v-for="item in 4" :key="item" class="h-9 rounded-md" aria-hidden="true" />
        </div>
      </div>
    </div>
  </UiDialog>
</template>

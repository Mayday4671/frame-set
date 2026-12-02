<script setup lang="ts">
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
    <div v-else-if="error" class="empty-state" role="alert">
      <h2>{{ error.statusCode === 404 ? '作品已下架或不存在' : '作品详情暂时无法加载' }}</h2>
      <UiButton v-if="error.statusCode !== 404" type="button" @click="refresh()">重试</UiButton>
    </div>
    <div v-else class="empty-state" role="status">正在加载作品…</div>
  </UiDialog>
</template>

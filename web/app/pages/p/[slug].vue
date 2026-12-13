<script setup lang="ts">
/** 按作品标识加载公开案例详情。 */
import { ArrowLeft } from '@lucide/vue'
import type { CatalogDetail } from '~/types/catalog'

definePageMeta({ key: route => String(route.params.slug) })
const route = useRoute()
const router = useRouter()
const slug = String(route.params.slug)
const { data, error } = await useFetch<CatalogDetail>(`/api/v1/cases/${encodeURIComponent(slug)}`)
if (!data.value) {
  const missing = error.value?.statusCode === 404
  throw createError({
    statusCode: missing ? 404 : 502,
    statusMessage: missing ? '案例不存在' : '详情暂时无法加载',
    fatal: true,
  })
}
const detail = data.value
const returnTo = computed(() => galleryReturn(route.query.from))

useSeoMeta({
  title: detail.summary.title,
  description: detail.images[0]?.prompt.original.slice(0, 150),
})
useHead({ link: [{ rel: 'canonical', href: `/p/${slug}` }] })

function restoreGallery(event: MouseEvent) {
  if (event.button !== 0 || event.metaKey || event.ctrlKey || event.shiftKey || event.altKey) return
  if (router.options.history.state.back === returnTo.value) {
    event.preventDefault()
    router.back()
  }
}
</script>

<template>
  <div class="detail-page">
    <NuxtLink :to="returnTo" class="back-link" @click.capture="restoreGallery">
      <ArrowLeft :size="17" aria-hidden="true" />
      返回图库
    </NuxtLink>
    <CaseDetailContent :detail="detail" :return-to="returnTo" />
  </div>
</template>

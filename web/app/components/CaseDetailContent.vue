<script setup lang="ts">
import { Bookmark, ExternalLink } from '@lucide/vue'
import type { CatalogCard, CatalogDetail } from '~/types/catalog'

const props = defineProps<{ detail: CatalogDetail; returnTo?: string; inDialog?: boolean }>()
const route = useRoute()
const detail = computed(() => props.detail)
const slug = computed(() => detail.value.summary.slug)
const { data: related } = useLazyFetch<CatalogCard[]>(
  () => `/api/v1/cases/${encodeURIComponent(slug.value)}/related`,
)
const previewRecommendations = computed(() => related.value?.slice(0, 4) ?? [])
const { slugs, ready, busy, problem, toggle } = useFavorites()
const previewSlug = useGalleryPreview()
const { update, reset } = useGalleryFilters()
const saved = computed(() => slugs.value.includes(slug.value))
const images = computed(() => detail.value.images.map(entry => entry.media))
const selected = ref(images.value[0]!.position)
const image = computed(() => detail.value.images.find(entry => entry.media.position === selected.value) ?? detail.value.images[0]!)
const sourceUrl = computed(() => {
  const url = detail.value.source.url
  return url && /^https?:\/\//i.test(url) ? url : null
})

function filterByTag(tag: string) {
  if (isFilterableGalleryPath(route.path)) {
    update(route.path, { tags: [tag] }, route.query)
    previewSlug.value = null
    return
  }
  reset('/explore')
  update('/explore', { tags: [tag] })
  return navigateTo('/explore')
}

</script>

<template>
  <div class="detail-grid" :class="{ 'detail-grid-with-picker': images.length > 1 }"
       :style="{ '--detail-image-ratio': image.media.width / image.media.height }">
    <div class="detail-visual">
      <div class="detail-art">
        <a :href="image.media.url" target="_blank" rel="noopener noreferrer"
           :aria-label="`在新标签页查看原图：${image.media.alt}`">
          <img :src="image.media.url" :alt="image.media.alt" :width="image.media.width" :height="image.media.height">
        </a>
      </div>
      <UiImagePicker v-model="selected" :images="images" />
    </div>
    <section class="detail-panel" :aria-label="inDialog ? '作品详情内容' : undefined">
      <div class="detail-heading">
        <div>
          <UiBadge v-if="detail.summary.demo" variant="outline">演示案例</UiBadge>
          <component :is="inDialog ? 'h2' : 'h1'" class="detail-title">{{ detail.summary.title }}</component>
        </div>
        <UiButton type="button" variant="outline" size="icon" :aria-pressed="saved"
                  :disabled="!ready || busy"
                  :aria-label="saved ? '取消收藏' : '收藏作品'" @click="toggle(slug)">
          <Bookmark :fill="saved ? 'currentColor' : 'none'" aria-hidden="true" />
        </UiButton>
      </div>
      <p v-if="problem && inDialog" class="mt-2 text-xs text-destructive" role="alert">{{ problem }}</p>
      <CasePrompt :key="image.media.position" :prompt="image.prompt" :heading="inDialog ? 'h3' : 'h2'" :in-dialog="inDialog" />
      <dl class="detail-facts">
        <div>
          <dt>创作模型</dt>
          <dd>{{ detail.summary.model?.name ?? '未标注' }}</dd>
        </div>
        <div>
          <dt>图片尺寸</dt>
          <dd>{{ image.media.width }} × {{ image.media.height }}</dd>
        </div>
        <div>
          <dt>来源</dt>
          <dd>
            <a v-if="sourceUrl" :href="sourceUrl" target="_blank" rel="noopener noreferrer">
              {{ detail.source.name }} <ExternalLink :size="12" aria-hidden="true" />
            </a>
            <template v-else>{{ detail.source.name }}</template>
          </dd>
        </div>
        <div v-if="detail.source.author">
          <dt>作者</dt><dd>{{ detail.source.author }}</dd>
        </div>
      </dl>
      <div v-if="detail.tags.length" class="tag-row">
        <template v-for="tag in detail.tags" :key="tag.slug">
          <UiButton v-if="!inDialog || isFilterableGalleryPath(route.path)" type="button" variant="secondary"
                    size="sm" class="h-auto px-2 py-0.5 text-[11px]" @click="filterByTag(tag.slug)">
            {{ tag.name }}
          </UiButton>
          <UiBadge v-else>{{ tag.name }}</UiBadge>
        </template>
      </div>
      <section v-if="inDialog && previewRecommendations.length" class="detail-recommendations">
        <h3>相关推荐</h3>
        <div class="detail-recommendation-list">
          <GalleryCard v-for="item in previewRecommendations" :key="item.slug" :item="item" compact />
        </div>
      </section>
      <CaseFeedback v-if="!inDialog" :key="slug" :slug="slug" />
    </section>
  </div>
  <section v-if="!inDialog && related?.length" class="related-section">
    <h2>相关推荐</h2>
    <div class="gallery-grid">
      <GalleryCard v-for="item in related" :key="item.slug" :item="item" :return-to="returnTo" />
    </div>
  </section>
</template>

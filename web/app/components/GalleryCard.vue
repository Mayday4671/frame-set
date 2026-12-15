<script setup lang="ts">
/** 前台公开图库与收藏页单件作品卡片，支持快捷收藏与弹窗详情预览。 */
import { Bookmark } from '@lucide/vue'
import { NuxtLink, UiButton } from '#components'
import type { CatalogCard } from '~/types/catalog'

const props = defineProps<{ item: CatalogCard; returnTo?: string; priority?: boolean; compact?: boolean }>()
const route = useRoute()
const previewSlug = useGalleryPreview()
const { slugs, ready, busy, toggle } = useFavorites()
const saved = computed(() => slugs.value.includes(props.item.slug))
const opensPreview = computed(() => props.compact || isGalleryPath(route.path))
const detailLink = computed(() => ({
  path: `/p/${props.item.slug}`,
  query: props.returnTo ? { from: props.returnTo } : undefined,
}))
const cardAction = computed(() => opensPreview.value
  ? { type: 'button', 'aria-haspopup': 'dialog' }
  : { to: detailLink.value })

function openPreview() {
  if (opensPreview.value) previewSlug.value = props.item.slug
}
</script>

<template>
  <GalleryCardSurface :slug="item.slug" :compact="compact">
    <component :is="opensPreview ? 'button' : NuxtLink" v-bind="cardAction"
               class="gallery-card-link" :aria-label="item.title" @click="openPreview">
      <InspiraCard3dItem as="span" class="gallery-card-cover" :translate-z="22">
        <UiImageReveal :disabled="compact">
          <ReferencePicture :image="item.cover" :alt="item.cover.alt" :width="item.cover.width" :height="item.cover.height"
                            :loading="priority ? 'eager' : 'lazy'" decoding="async">
            <span v-if="!compact" class="text-xs">封面暂不可用</span>
          </ReferencePicture>
        </UiImageReveal>
        <UiBadge v-if="item.demo && !compact" variant="outline" class="demo-badge">示例素材</UiBadge>
      </InspiraCard3dItem>
      <InspiraCard3dItem as="span" class="card-copy" :translate-z="10">
        <span class="card-title">{{ item.title }}</span>
        <span v-if="!compact" class="card-meta">
          {{ item.category.name }}<template v-if="item.model"> · {{ item.model.name }}</template>
        </span>
      </InspiraCard3dItem>
    </component>
    <InspiraCard3dItem v-if="!compact" :as="UiButton" :translate-z="32" type="button" variant="ghost"
                       size="icon" class="absolute save-card bg-card text-foreground hover:bg-card aria-pressed:text-primary aria-pressed:hover:text-primary"
                       :disabled="!ready || busy"
                       :aria-pressed="saved" :aria-label="saved ? '取消收藏' : '收藏'" @click="toggle(item.slug)">
      <Bookmark :fill="saved ? 'currentColor' : 'none'" aria-hidden="true" />
    </InspiraCard3dItem>
  </GalleryCardSurface>
</template>

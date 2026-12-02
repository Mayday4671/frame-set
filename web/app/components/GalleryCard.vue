<script setup lang="ts">
import { Bookmark } from '@lucide/vue'
import { NuxtLink } from '#components'
import type { CatalogCard } from '~/types/catalog'

const props = defineProps<{ item: CatalogCard; returnTo?: string; priority?: boolean; compact?: boolean }>()
const route = useRoute()
const previewSlug = useGalleryPreview()
const { slugs, toggle } = useFavorites()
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
  <InspiraCardSpotlight as="article" flat class="gallery-card" :class="{ 'gallery-card-compact': compact }"
                        gradient-color="var(--primary)" :gradient-size="240" :gradient-opacity="0.16">
    <component :is="opensPreview ? 'button' : NuxtLink" v-bind="cardAction"
               class="gallery-card-link" :aria-label="item.title" @click="openPreview">
      <img :src="item.cover.url" :alt="item.cover.alt" :width="item.cover.width" :height="item.cover.height"
           :loading="priority ? 'eager' : 'lazy'" decoding="async">
      <UiBadge v-if="item.demo && !compact" variant="outline" class="demo-badge">示例素材</UiBadge>
      <span class="card-copy">
        <span class="card-title">{{ item.title }}</span>
        <span v-if="!compact" class="card-meta">
          {{ item.category.name }}<template v-if="item.model"> · {{ item.model.name }}</template>
        </span>
      </span>
    </component>
    <UiButton v-if="!compact" type="button" variant="outline" size="icon" class="absolute save-card" :class="{ saved }"
              :aria-pressed="saved" :aria-label="saved ? '取消收藏' : '收藏'"
              @click="toggle(item.slug)">
      <Bookmark :fill="saved ? 'currentColor' : 'none'" aria-hidden="true" />
    </UiButton>
  </InspiraCardSpotlight>
</template>

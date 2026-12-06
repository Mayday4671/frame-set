<script setup lang="ts">
import { Bookmark } from '@lucide/vue'
import { InspiraCard3dContainer, InspiraFloatingCard, NuxtLink, UiButton } from '#components'
import type { CatalogCard } from '~/types/catalog'

const props = defineProps<{ item: CatalogCard; returnTo?: string; priority?: boolean; compact?: boolean }>()
const route = useRoute()
const previewSlug = useGalleryPreview()
const { slugs, ready, busy, toggle } = useFavorites()
const saved = computed(() => slugs.value.includes(props.item.slug))
const effectSeed = useState('gallery-card-effect-seed', () => Math.floor(Math.random() * 2 ** 32))
const floating = computed(() => {
  if (props.compact) return false

  let hash = effectSeed.value ^ 0x811c9dc5
  for (let index = 0; index < props.item.slug.length; index++) {
    hash = Math.imul(hash ^ props.item.slug.charCodeAt(index), 0x01000193)
  }
  return hash < 0
})
const floatingProps = { rotateDepth: 5, translateDepth: 5, hoverLift: 7, hoverScale: 1.012, glareOpacity: 0.18 }
const glowColors = ['#A07CFE', '#FE8FB5', '#FFBE7B']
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
  <component :is="floating ? InspiraFloatingCard : InspiraCard3dContainer" as="article" class="gallery-card"
             :class="{ 'gallery-card-compact': compact, 'gallery-card-floating': floating }"
             surface-class="gallery-card-surface" :disabled="compact" v-bind="floating ? floatingProps : {}">
    <component :is="opensPreview ? 'button' : NuxtLink" v-bind="cardAction"
               class="gallery-card-link" :aria-label="item.title" @click="openPreview">
      <InspiraCard3dItem as="span" class="gallery-card-cover" :translate-z="22">
        <img :src="item.cover.url" :alt="item.cover.alt" :width="item.cover.width" :height="item.cover.height"
             :loading="priority ? 'eager' : 'lazy'" decoding="async">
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
    <InspiraGlowBorder v-if="!compact" class="gallery-card-glow" :border-radius="12" :border-width="2"
                       :color="glowColors" :duration="5" />
  </component>
</template>

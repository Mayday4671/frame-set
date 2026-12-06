<script setup lang="ts">
import type { CatalogCard } from '~/types/catalog'

const props = defineProps<{ items: CatalogCard[] }>()
const container = useTemplateRef<HTMLElement>('container')
const placement = useGalleryMasonry(container, () => props.items)
</script>

<template>
  <div ref="container" class="gallery-grid gallery-stream" :class="{ 'gallery-stream-positioned': placement }"
       :style="placement ? { height: `${placement.height}px` } : undefined">
    <TransitionGroup name="gallery-card-entry">
      <GalleryCard v-for="(item, index) in items" :key="item.slug" :item="item"
                   :priority="index < 4" :data-gallery-card="item.slug" :data-positioned="Boolean(placement?.cards.get(item.slug))"
                   :style="{ ...placement?.cards.get(item.slug), '--cover-ratio': item.cover.width / item.cover.height }" />
    </TransitionGroup>
  </div>
</template>

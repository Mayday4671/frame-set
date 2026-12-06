<script setup lang="ts">
import type { Cover } from '~/types/catalog'

const position = defineModel<number>('position', { required: true })
defineProps<{ image?: Cover; images: Cover[]; inDialog?: boolean }>()
</script>

<template>
  <div class="detail-grid" :class="{ 'detail-grid-with-picker': images.length > 1, 'detail-grid-no-image': !image }"
       :style="{ '--detail-image-ratio': image ? image.width / image.height : 1 }">
    <div v-if="image" class="detail-visual">
      <div class="detail-art">
        <ReferenceImageViewer v-if="inDialog" :src="image.url" :alt="image.alt" plain />
        <a v-else :href="image.url" target="_blank" rel="noopener noreferrer"
           :aria-label="`在新标签页查看原图：${image.alt}`">
          <img :src="image.url" :alt="image.alt" :width="image.width" :height="image.height">
        </a>
      </div>
      <UiImagePicker v-model="position" :images="images" />
    </div>
    <section class="detail-panel" :aria-label="inDialog ? '作品详情内容' : undefined">
      <slot />
    </section>
  </div>
</template>

<style scoped>
.wide-dialog .detail-grid-no-image { grid-template-columns: minmax(0, 1fr); grid-template-rows: minmax(0, 1fr); }
</style>

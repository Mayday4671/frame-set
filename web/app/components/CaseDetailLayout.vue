<script setup lang="ts">
/** 编排作品详情的图片浏览区与信息操作区。 */
import type { Cover } from '~/types/catalog'

const position = defineModel<number>('position', { required: true })
const props = defineProps<{ image?: Cover; images: Cover[]; inDialog?: boolean }>()
const { measure, ratio } = useImagePreviewSize(() => {
  const image = props.image
  return image && { src: image.url, width: image.width, height: image.height }
})
</script>

<template>
  <div class="detail-grid" :class="{
         'detail-grid-standalone': !inDialog && image,
         'detail-grid-landscape': inDialog && ratio > 1,
         'detail-grid-with-picker': images.length > 1,
         'detail-grid-no-image': !image,
       }"
       :style="{ '--detail-image-ratio': ratio }">
    <div v-if="image" class="detail-visual">
      <div class="detail-art">
        <ReferenceImageViewer v-if="inDialog" :src="image.url" :alt="image.alt" plain @size="measure" />
        <a v-else :href="image.url" target="_blank" rel="noopener noreferrer"
           :aria-label="`在新标签页查看原图：${image.alt}`">
          <ReferencePicture :image="image" :alt="image.alt" :width="image.width" :height="image.height" @size="measure">
            图片暂不可用
          </ReferencePicture>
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

/* 横图弹窗放宽画面，按实际图高收起底部空白。短屏和超宽图仍为操作区保留可滚动空间。 */
@media (width > 650px) {
  :global(.wide-dialog:has(.detail-grid-landscape)) { width: min(1400px, 100vw - 48px); }
  :global(.wide-dialog-body:has(.detail-grid-landscape)) { container-type: inline-size; }
  .wide-dialog .detail-grid-landscape {
    --detail-image-width: min(calc(100cqw - clamp(19rem, 38cqw, 32rem) - 20px), calc(var(--detail-image-height) * var(--detail-image-ratio)));
    height: calc(var(--detail-image-width) / var(--detail-image-ratio) + var(--detail-picker-space));
    min-height: min(380px, var(--detail-image-height));
  }
}
.wide-dialog .detail-panel { overflow-y: auto; }
.wide-dialog .detail-panel :deep(.case-prompt) { min-height: 10rem; }
@media (width <= 650px) {
  .wide-dialog .detail-grid { --detail-image-height: min(42dvh, 400px); }
}

/* 独立详情与弹窗一样按原图比例分配左栏，竖图不用横向底板。 */
.detail-grid-standalone {
  --art-width: calc(min(78svh, 920px) * var(--detail-image-ratio));
  grid-template-columns: min(59%, var(--art-width)) minmax(0, 1fr);
}
.detail-grid-standalone .detail-art { padding: 0; min-height: 0; background: transparent; }
.detail-grid-standalone .detail-art a { width: 100%; }
.detail-grid-standalone .detail-art :deep(img) { border-radius: 12px; }
.detail-grid-standalone .detail-art :deep(.picture-unavailable) { width: 100%; min-height: 12rem; }
.detail-grid-standalone .detail-visual { min-width: 0; }
@media (width <= 1080px) {
  .detail-grid-standalone { grid-template-columns: min(51%, var(--art-width)) minmax(0, 1fr); }
}
@media (width <= 650px) {
  .detail-grid-standalone { grid-template-columns: minmax(0, 1fr); }
  .detail-grid-standalone .detail-visual { width: min(100%, calc(58svh * var(--detail-image-ratio))); justify-self: center; }
}
</style>

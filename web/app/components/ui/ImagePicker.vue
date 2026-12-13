<script setup lang="ts">
/** 前后台案例详情共用的组图选择器，按图片原始序号切换。 */
import { Check } from '@lucide/vue'

const position = defineModel<number>({ required: true })
defineProps<{ images: { position: number; url: string; alt: string; width: number; height: number }[]; admin?: boolean }>()
</script>

<template>
  <UiThumbnailPager v-if="images.length > 1" v-slot="{ start, end }" class="image-picker" aria-label="切换组图"
                    :count="images.length" :active-index="images.findIndex(image => image.position === position)">
    <UiButton v-for="(image, index) in images.slice(start, end)" :key="image.position" type="button" size="icon" :variant="admin ? 'ghost' : 'outline'"
              class="relative size-full min-w-0"
              :class="admin ? 'overflow-hidden rounded-lg bg-muted p-0' : 'p-0.5'"
              :aria-label="`第 ${start + index + 1} 张：${image.alt}`" :aria-pressed="position === image.position"
              @click="position = image.position">
      <AdminMediaGlow v-if="admin" :radius="8" />
      <ReferencePicture :image="image" alt="" :width="image.width" :height="image.height" />
      <span v-if="position === image.position" class="image-picker-check" aria-hidden="true"><Check /></span>
    </UiButton>
  </UiThumbnailPager>
</template>

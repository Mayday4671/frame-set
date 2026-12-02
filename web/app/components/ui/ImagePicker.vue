<script setup lang="ts">
import { Check } from '@lucide/vue'

const position = defineModel<number>({ required: true })
defineProps<{ images: { position: number; url: string; alt: string; width: number; height: number }[] }>()
</script>

<template>
  <div v-if="images.length > 1" class="image-picker" role="group" aria-label="切换组图"
       :style="{ '--image-picker-count': images.length }">
    <UiButton v-for="(image, index) in images" :key="image.position" type="button" size="icon" variant="outline"
              class="relative h-[var(--image-picker-size)] w-full min-w-0 p-0.5"
              :aria-label="`第 ${index + 1} 张：${image.alt}`" :aria-pressed="position === image.position"
              @click="position = image.position">
      <img :src="image.url" alt="" :width="image.width" :height="image.height">
      <span v-if="position === image.position" class="image-picker-check" aria-hidden="true"><Check /></span>
    </UiButton>
  </div>
</template>

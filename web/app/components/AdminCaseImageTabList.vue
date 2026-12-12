<script setup lang="ts">
import { Image as ImageIcon } from '@lucide/vue'

const image = defineModel<string>({ required: true })
defineProps<{ items: { key: string; src?: string | null }[] }>()
</script>

<template>
  <div class="admin-case-image-tabbar">
    <div class="admin-case-image-tabs" role="group" aria-label="选择图片">
      <AdminMediaThumbnail v-for="(item, index) in items" :key="item.key" class="admin-case-image-tab"
                           :active="image === item.key" :aria-label="index ? '图片 ' + (index + 1) : '封面'"
                           :title="index ? '图片 ' + (index + 1) : '封面'" @click="image = item.key">
        <img v-if="item.src" :src="item.src" alt="" loading="lazy" referrerpolicy="no-referrer">
        <ImageIcon v-else class="size-5 text-muted-foreground" aria-hidden="true" />
      </AdminMediaThumbnail>
    </div>
    <slot />
  </div>
</template>

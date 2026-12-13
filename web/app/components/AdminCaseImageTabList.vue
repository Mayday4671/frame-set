<script setup lang="ts">
/** 后台新增、编辑案例的图片分页与封面标记。 */
import { Image as ImageIcon } from '@lucide/vue'

const image = defineModel<string>({ required: true })
defineProps<{ items: { key: string; src?: string | null }[] }>()
</script>

<template>
  <div class="admin-case-image-tabbar">
    <UiThumbnailPager v-slot="{ start, end }" class="admin-case-image-tabs" aria-label="选择图片"
                      :count="items.length" :active-index="items.findIndex(item => item.key === image)">
      <AdminMediaThumbnail v-for="(item, index) in items.slice(start, end)" :key="item.key" class="admin-case-image-tab"
                           :active="image === item.key" :aria-label="start + index ? '图片 ' + (start + index + 1) : '封面'"
                           :title="start + index ? '图片 ' + (start + index + 1) : '封面'" @click="image = item.key">
        <img v-if="item.src" :src="item.src" alt="" loading="lazy" referrerpolicy="no-referrer">
        <ImageIcon v-else class="size-5 text-muted-foreground" aria-hidden="true" />
      </AdminMediaThumbnail>
    </UiThumbnailPager>
    <slot />
  </div>
</template>

<script setup lang="ts">
import { Image as ImageIcon } from '@lucide/vue'
import { TabsList, TabsTrigger } from 'reka-ui'

defineProps<{ items: { key: string; src?: string | null }[] }>()
</script>

<template>
  <div class="admin-case-image-tabbar">
    <TabsList aria-label="选择图片" class="admin-case-image-tabs">
      <TabsTrigger v-for="(item, index) in items" :key="item.key" :value="item.key" type="button" class="admin-case-image-tab">
        <span class="admin-case-image-thumb">
          <img v-if="item.src" :src="item.src" alt="" loading="lazy" />
          <ImageIcon v-else class="size-4 text-muted-foreground" aria-hidden="true" />
        </span>
        {{ index === 0 ? '封面' : `图片 ${index + 1}` }}
      </TabsTrigger>
    </TabsList>
    <slot />
  </div>
</template>

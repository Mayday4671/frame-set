<!-- Adapted from https://registry.inspira-ui.com/card-3d.json. See LICENSE. -->
<script setup lang="ts">
import type { Component, Ref } from 'vue'

withDefaults(defineProps<{ as?: string | Component; translateZ?: number }>(), { as: 'div', translateZ: 0 })
const hovered = inject<Readonly<Ref<boolean>> | null>('inspira-card-3d-hover', null)
</script>

<template>
  <component :is="as" class="motion-safe:transition-[transform,opacity,color,background-color,border-color] motion-safe:duration-200"
             :style="{ transform: hovered && translateZ ? `translateZ(${translateZ}px)` : undefined }">
    <slot />
  </component>
</template>

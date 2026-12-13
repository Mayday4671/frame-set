<script setup lang="ts">
/** 后台多图切换缩略图按钮，带选中态勾选标识。 */
import { Check } from '@lucide/vue'

defineProps<{ active: boolean }>()
</script>

<template>
  <button type="button" class="media-thumbnail" :aria-pressed="active">
    <slot />
    <AdminMediaGlow :radius="8" />
    <span v-if="active" class="image-picker-check" aria-hidden="true"><Check :size="12" :stroke-width="3" /></span>
  </button>
</template>

<style scoped>
.media-thumbnail {
  position: relative;
  display: grid;
  place-items: center;
  grid-template: minmax(0, 1fr) / minmax(0, 1fr);
  overflow: hidden;
  border-radius: 8px;
  background: var(--muted);
}
.media-thumbnail[aria-pressed=true] { background: var(--selected); }
.media-thumbnail:focus-visible { outline: 2px solid var(--ring); outline-offset: -2px; }
.media-thumbnail .image-picker-check {
  width: 16px;
  height: 16px;
  box-shadow: 0 1px 3px #0003;
}
</style>

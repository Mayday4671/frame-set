<script setup lang="ts">
/** 为后台媒体卡片和缩略图提供统一的渐变边框。 */
withDefaults(defineProps<{ radius?: number }>(), { radius: 12 })
const colors = ['#A07CFE', '#FE8FB5', '#FFBE7B']
</script>

<template>
  <InspiraGlowBorder class="media-glow" :border-radius="radius" :border-width="2" :duration="4" :color="colors" />
</template>

<style scoped>
/* 悬停与选中共用边缘光效，选中的缩略图在触屏上也保持高亮。 */
.media-glow {
  --glow-play-state: paused;
  --glow-start: 24% 27%;
  z-index: 2;
  opacity: var(--media-glow-idle-opacity, 0);
  transition: opacity .18s ease;
}
:focus-visible > .media-glow {
  opacity: 1;
}
[aria-pressed=true] > .media-glow {
  --glow-play-state: running;
  opacity: .84;
}
@media (hover: hover) {
  :hover:not(:disabled) > .media-glow {
    --glow-play-state: running;
    opacity: .84;
  }
}
@media (prefers-reduced-motion: reduce) {
  .media-glow { transition: none; }
}
</style>

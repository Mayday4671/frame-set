<!-- Adapted from https://inspira-ui.com/r/glow-border.json. See LICENSE. -->
<script setup lang="ts">
/** 使用可配置的渐变色绘制圆角高光边框。 */
import type { HTMLAttributes } from 'vue'
import { cn } from '@inspira-ui/plugins'
import { useEventListener } from '@vueuse/core'
import { computed, ref, useTemplateRef } from 'vue'

interface Props {
  borderRadius?: number
  color?: string | Array<string>
  borderWidth?: number
  duration?: number
  randomize?: boolean
  class?: HTMLAttributes['class']
}

const props = withDefaults(defineProps<Props>(), {
  borderRadius: 10,
  color: '#FFF',
  borderWidth: 2,
  duration: 10,
})

const palettes = [
  ['#5b54d5', '#ad71d9', '#748ef0'],
  ['#1383a4', '#64bbed', '#7767e4'],
  ['#c66d25', '#e6a744', '#c45279'],
  ['#188c69', '#68bd82', '#40aabb'],
  ['#b24f83', '#e38291', '#9461d9'],
  ['#2e63c7', '#44a8e0', '#3b9d92'],
]
const border = useTemplateRef<HTMLDivElement>('border')
const host = computed(() => (props.randomize ? border.value?.parentElement : undefined))
const paletteIndex = ref(-1)

function choosePalette() {
  const current = paletteIndex.value
  const count = palettes.length
  paletteIndex.value =
    current < 0 ? Math.floor(Math.random() * count) : (current + 1 + Math.floor(Math.random() * (count - 1))) % count
}

useEventListener(host, 'pointerenter', event => {
  if (event.pointerType !== 'touch') choosePalette()
})
useEventListener(host, 'focusin', event => {
  if (
    host.value?.matches(':hover') ||
    (event.relatedTarget instanceof Node && host.value?.contains(event.relatedTarget))
  )
    return
  if (event.target instanceof HTMLElement && event.target.matches(':focus-visible')) choosePalette()
})

const styles = computed(() => {
  const colors = props.randomize ? palettes[Math.max(0, paletteIndex.value)]! : props.color
  return {
    '--border-radius': `${props.borderRadius}px`,
    '--border-width': `${props.borderWidth}px`,
    '--duration': `${props.duration}s`,
    backgroundImage: `radial-gradient(transparent,transparent, ${
      Array.isArray(colors) ? colors.join(',') : colors
    },transparent,transparent)`,
    backgroundSize: '300% 300%',
    mask: `linear-gradient(#fff 0 0) content-box, linear-gradient(#fff 0 0)`,
    WebkitMask: `linear-gradient(#fff 0 0) content-box, linear-gradient(#fff 0 0)`,
    WebkitMaskComposite: 'xor',
    maskComposite: 'exclude',
    padding: 'var(--border-width)',
    borderRadius: 'var(--border-radius)',
  }
})
</script>

<template>
  <div
    ref="border"
    aria-hidden="true"
    :style="styles"
    :class="
      cn(
        `glow-border pointer-events-none absolute inset-0 size-full rounded-[inherit]`,
        props.class,
      )
    "
  />
</template>

<style scoped>
.glow-border {
  background-position: var(--glow-start, 0% 50%);
  animation: glow var(--duration) ease-in-out infinite alternate;
  animation-play-state: var(--glow-play-state, running);
}

@keyframes glow {
  to { background-position: 100% 50%; }
}

@media (prefers-reduced-motion: reduce) {
  .glow-border { animation: none; }
}
</style>

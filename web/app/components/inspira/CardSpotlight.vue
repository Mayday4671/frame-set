<!-- Adapted from https://registry.inspira-ui.com/card-spotlight.json. See LICENSE. -->
<script setup lang="ts">
/** 跟随指针在卡片表面显示局部高光。 */
import type { HTMLAttributes } from 'vue'
import { cn } from '@inspira-ui/plugins'
import { computed, ref } from 'vue'

const props = withDefaults(
  defineProps<{
    class?: HTMLAttributes['class']
    as?: string
    flat?: boolean
    slotClass?: HTMLAttributes['class']
    gradientSize?: number
    gradientColor?: string
    gradientOpacity?: number
  }>(),
  {
    class: '',
    slotClass: '',
    gradientSize: 200,
    gradientColor: '#262626',
    gradientOpacity: 0.8,
  },
)

const mouseX = ref(-props.gradientSize * 10)
const mouseY = ref(-props.gradientSize * 10)

function handleMouseMove(e: MouseEvent) {
  const target = e.currentTarget as HTMLElement
  const rect = target.getBoundingClientRect()
  mouseX.value = e.clientX - rect.left
  mouseY.value = e.clientY - rect.top
}

function handleMouseLeave() {
  mouseX.value = -props.gradientSize * 10
  mouseY.value = -props.gradientSize * 10
}

const backgroundStyle = computed(() => {
  return `radial-gradient(
    circle ${props.gradientSize}px at ${mouseX.value}px ${mouseY.value}px,
    ${props.gradientColor} 0%,
    rgba(0, 0, 0, 0) 70%
  )`
})
</script>

<template>
  <component
    :is="as || 'div'"
    :class="
      cn(
        'group/spotlight',
        flat && 'isolate',
        !flat && 'relative flex w-full overflow-hidden rounded-xl border border-border bg-card text-foreground',
        $props.class,
      )
    "
    @mousemove="handleMouseMove"
    @mouseleave="handleMouseLeave"
  >
    <slot v-if="flat" />
    <div v-else :class="cn(`relative z-10`, props.slotClass)">
      <slot />
    </div>
    <!-- 平铺卡片的光斑只照亮底色，不能覆盖照片和文字。 -->
    <div
      :class="{ '-z-10': flat }"
      class="pointer-events-none absolute inset-0 rounded-[inherit] opacity-0 transition-opacity duration-300 group-hover/spotlight:opacity-100 motion-reduce:transition-none"
      aria-hidden="true"
      :style="{
        background: backgroundStyle,
        opacity: gradientOpacity,
      }"
    />
  </component>
</template>

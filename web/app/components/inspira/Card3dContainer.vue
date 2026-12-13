<!-- Adapted from https://registry.inspira-ui.com/card-3d.json. See LICENSE. -->
<script setup lang="ts">
/** 将指针位置映射为卡片的透视倾斜角度。 */
import { cn } from '~/lib/utils'

const props = withDefaults(defineProps<{ as?: string; disabled?: boolean; surfaceClass?: string }>(), { as: 'div' })
const container = useTemplateRef<HTMLElement>('container')
const hovered = ref(false)
const rotation = ref<string>()
provide('inspira-card-3d-hover', readonly(hovered))

function handlePointerEnter(event: PointerEvent) {
  if (props.disabled || event.pointerType === 'touch' || window.matchMedia('(prefers-reduced-motion: reduce)').matches)
    return
  hovered.value = true
  handlePointerMove(event)
}

function handlePointerMove(event: PointerEvent) {
  if (!hovered.value || !container.value) return

  const { left, top, width, height } = container.value.getBoundingClientRect()
  if (!width || !height) return
  const x = (event.clientX - left) / width - 0.5
  const y = (event.clientY - top) / height - 0.5
  const rotateX = Math.max(-8, Math.min(8, -y * 16))
  const rotateY = Math.max(-8, Math.min(8, x * 16))
  rotation.value = `rotateX(${rotateX}deg) rotateY(${rotateY}deg)`
}

function reset() {
  hovered.value = false
  rotation.value = undefined
}
</script>

<template>
  <component :is="as" ref="container" :class="{ 'perspective-[1000px]': !disabled }"
             @pointerenter="handlePointerEnter" @pointermove="handlePointerMove" @pointerleave="reset" @pointercancel="reset">
    <div :class="cn('relative', !disabled && 'transform-3d', surfaceClass)" :style="{ transform: rotation }">
      <slot />
    </div>
  </component>
</template>

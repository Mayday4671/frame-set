<script setup lang="ts">
/** 保留原生图片的布局、懒加载和右键操作，只在封面首次可见时播放网点显影。 */
defineProps<{ disabled?: boolean }>()
const frame = useTemplateRef<HTMLElement>('frame')
const state = ref<'waiting' | 'developing' | undefined>('waiting')
const delay = ref(0)
let stop: (() => void) | undefined

function finish() {
  state.value = undefined
  stop?.()
  stop = undefined
}

function checkImage() {
  const element = frame.value
  if (!element || state.value !== 'waiting' || stop) return
  // 姿势卡片还包含一张模糊背景图，只按前景图的加载状态触发。
  const image = element.querySelector<HTMLImageElement>('img:not([aria-hidden="true"])')
  if (image && !image.complete) return
  if (!image?.naturalWidth || !window.IntersectionObserver
    || window.matchMedia('(prefers-reduced-motion: reduce)').matches) {
    finish()
    return
  }
  stop = observeImageReveal(element, stagger => {
    delay.value = stagger
    state.value = 'developing'
  })
}

// 水合前可能已命中缓存。失败时直接显示备用图片或错误占位，不让网点遮挡。
onMounted(checkImage)
onBeforeUnmount(() => stop?.())
</script>

<template>
  <slot v-if="disabled" />
  <span v-else ref="frame" class="relative block" :data-reveal="state"
        :style="state === 'developing' ? { '--reveal-delay': delay + 'ms' } : undefined"
        @load.capture="checkImage" @error.capture="finish" @animationend.self="finish">
    <slot />
  </span>
</template>

<style scoped>
@media (prefers-reduced-motion: no-preference) and (scripting: enabled) {
  [data-reveal]::after {
    content: '';
    position: absolute;
    inset: 0;
    pointer-events: none;
    border-radius: inherit;
    background-size: 7px 7px;
  }
  [data-reveal="waiting"]:has(img)::after {
    background-color: var(--muted);
    background-image: radial-gradient(circle, color-mix(in srgb, var(--muted-foreground) 26%, transparent) 1px, transparent 1.4px);
  }
  /* 将主题色径向渐变与原图等量叠加，再提升对比度，让网点随明暗变化，无需读取跨域像素。 */
  [data-reveal="developing"] {
    animation: develop 780ms ease-out var(--reveal-delay) both;
  }
  [data-reveal="developing"]::after {
    background-image: radial-gradient(circle, var(--foreground), var(--background) 85%);
    animation: dots 780ms ease-out var(--reveal-delay) both;
  }
  @keyframes develop {
    0% { opacity: 0; translate: 0 12px; filter: grayscale(1) contrast(16); }
    25% { opacity: .8; filter: grayscale(1) contrast(16); }
    55% { opacity: 1; translate: 0 0; filter: grayscale(.7) contrast(1.25); }
    100% { filter: grayscale(0) contrast(1); }
  }
  @keyframes dots {
    0%, 25% { opacity: .5; }
    100% { opacity: 0; }
  }
}
</style>

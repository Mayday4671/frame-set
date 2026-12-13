<!-- Adapted from https://inspira-ui.com/r/shimmer-button.json. See LICENSE. -->
<script setup lang="ts">
/** 为按钮内容提供循环流光效果。 */
import { cn } from '@inspira-ui/plugins'
interface ShimmerButtonProps {
  shimmerColor?: string
  shimmerSize?: string
  borderRadius?: string
  shimmerDuration?: string
  background?: string
  class?: string
}

withDefaults(defineProps<ShimmerButtonProps>(), {
  shimmerColor: '#ffffff',
  shimmerSize: '0.05em',
  shimmerDuration: '3s',
  borderRadius: '100px',
  background: 'rgba(0, 0, 0, 1)',
})
</script>

<template>
  <button
    :style="{
      '--spread': '90deg',
      '--shimmer-color': shimmerColor,
      '--radius': borderRadius,
      '--speed': shimmerDuration,
      '--cut': shimmerSize,
      '--bg': background,
    }"
    :class="
      cn(
        `group relative z-0 flex transform-gpu cursor-pointer items-center justify-center overflow-hidden [border-radius:var(--radius)] border border-white/10 px-6 py-3 whitespace-nowrap text-white transition duration-300 ease-in-out [background:var(--bg)] active:translate-y-px focus-visible:outline-2 focus-visible:outline-offset-4 focus-visible:outline-ring disabled:cursor-wait disabled:opacity-75`,
        $props.class,
      )
    "
  >
    <div class="@container-[size] pointer-events-none absolute inset-0 -z-30 overflow-visible blur-[2px]" aria-hidden="true">
      <div
        class="animate-shimmer-btn-shimmer-slide absolute inset-0 aspect-[1] h-[100cqh] rounded-none [mask:none]"
      >
        <div
          class="animate-shimmer-btn-spin-around absolute -inset-full w-auto [translate:0_0] rotate-0 [background:conic-gradient(from_calc(270deg-(var(--spread)*0.5)),transparent_0,var(--shimmer-color)_var(--spread),transparent_var(--spread))]"
        />
      </div>
    </div>
    <slot />

    <div
      class="pointer-events-none absolute inset-0 size-full transform-gpu [border-radius:var(--radius)] shadow-[inset_0_-8px_10px_#ffffff1f] transition-shadow duration-300 ease-in-out group-hover:shadow-[inset_0_-6px_10px_#ffffff3f] group-active:shadow-[inset_0_-10px_10px_#ffffff3f]"
      aria-hidden="true"
    />

    <div
      class="absolute inset-(--cut) -z-20 [border-radius:var(--radius)] [background:var(--bg)]"
    />
  </button>
</template>

<style scoped>
@keyframes shimmer-btn-shimmer-slide {
  to {
    transform: translate(calc(100cqw - 100%), 0);
  }
}

@keyframes shimmer-btn-spin-around {
  0% {
    transform: translateZ(0) rotate(0);
  }
  15%,
  35% {
    transform: translateZ(0) rotate(90deg);
  }
  65%,
  85% {
    transform: translateZ(0) rotate(270deg);
  }
  100% {
    transform: translateZ(0) rotate(360deg);
  }
}

.animate-shimmer-btn-shimmer-slide {
  animation: shimmer-btn-shimmer-slide var(--speed) ease-in-out infinite alternate;
}

.animate-shimmer-btn-spin-around {
  animation: shimmer-btn-spin-around calc(var(--speed) * 2) infinite linear;
}

@media (prefers-reduced-motion: reduce) {
  .animate-shimmer-btn-shimmer-slide,
  .animate-shimmer-btn-spin-around { animation: none; }
}
</style>

<!-- Adapted from https://registry.inspira-ui.com/ripple-button.json. See LICENSE. -->
<script lang="ts" setup>
import type { Component, HTMLAttributes } from "vue";
import { cn } from "@inspira-ui/plugins";
import { ref } from "vue";

interface RippleButtonProps {
  class?: HTMLAttributes["class"];
  as?: string | Component;
  unstyled?: boolean;
  rippleColor?: string;
  duration?: number;
}

const props = withDefaults(defineProps<RippleButtonProps>(), {
  rippleColor: "#ADD8E6",
  duration: 600,
  as: "button",
});

const emit = defineEmits<{
  (e: "click", event: MouseEvent): void;
}>();

const buttonRipples = ref<Array<{ x: number; y: number; size: number; key: number }>>([]);
let nextRippleKey = 0;

function handleClick(event: MouseEvent) {
  createRipple(event);
  emit("click", event);
}

function createRipple(event: MouseEvent) {
  const button = event.currentTarget as HTMLElement;
  if (window.matchMedia("(prefers-reduced-motion: reduce)").matches) return;

  const rect = button.getBoundingClientRect();
  const size = Math.max(rect.width, rect.height);
  const x = (event.detail ? event.clientX - rect.left : rect.width / 2) - size / 2;
  const y = (event.detail ? event.clientY - rect.top : rect.height / 2) - size / 2;

  const newRipple = { x, y, size, key: nextRippleKey++ };
  buttonRipples.value.push(newRipple);
}

function removeRipple(key: number) {
  buttonRipples.value = buttonRipples.value.filter(ripple => ripple.key !== key);
}
</script>

<template>
  <component
    :is="as"
    :type="as === 'button' ? 'button' : undefined"
    :style="{ '--duration': `${$props.duration}ms` }"
    :class="
      cn(
        'relative overflow-hidden',
        !unstyled && 'bg-background text-primary flex cursor-pointer items-center justify-center rounded-lg border-2 px-4 py-2 text-center',
        $props.class,
      )
    "
    @click="handleClick"
  >
    <slot />

    <span v-if="buttonRipples.length" class="pointer-events-none absolute inset-0" aria-hidden="true">
      <span
        v-for="ripple in buttonRipples"
        :key="ripple.key"
        class="ripple-animation bg-background absolute rounded-full opacity-30"
        @animationend="removeRipple(ripple.key)"
        :style="{
          width: `${ripple.size}px`,
          height: `${ripple.size}px`,
          top: `${ripple.y}px`,
          left: `${ripple.x}px`,
          backgroundColor: $props.rippleColor,
          transform: 'scale(0)',
          animationDuration: `${$props.duration}ms`,
        }"
      />
    </span>
  </component>
</template>

<style scoped>
@keyframes rippling {
  0% {
    opacity: 0.34;
  }
  100% {
    transform: scale(2);
    opacity: 0;
  }
}

.ripple-animation {
  animation: rippling var(--duration) ease-out;
}
</style>

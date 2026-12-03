<!-- Adapted from https://inspira-ui.com/r/lens.json. See LICENSE. -->
<script setup lang="ts">
import { Motion } from "motion-v";
import { usePreferredReducedMotion } from "@vueuse/core";
import { computed, ref } from "vue";

interface LensProps {
  zoomFactor?: number;
  lensSize?: number;
  position?: {
    x: number;
    y: number;
  };
  isStatic?: boolean;
  hovering?: boolean;
  restPosition?: { x: number; y: number };
}

const props = withDefaults(defineProps<LensProps>(), {
  zoomFactor: 1.5,
  lensSize: 170,
  isStatic: false,
  hovering: undefined,
  position: () => ({ x: 200, y: 150 }),
});

const emit = defineEmits<{
  (e: "hover-update", value: boolean): void;
}>();

const reducedMotion = usePreferredReducedMotion();
const localIsHovering = ref(false);
const mousePosition = ref({ x: 100, y: 100 });

const isHovering = computed(() => props.hovering ?? localIsHovering.value);

function setIsHovering(hover: boolean) {
  localIsHovering.value = hover;
  emit("hover-update", hover);
}

function handleMouseMove(e: MouseEvent) {
  const rect = (e.currentTarget as HTMLElement).getBoundingClientRect();
  mousePosition.value = {
    x: e.clientX - rect.left,
    y: e.clientY - rect.top,
  };
}

const lensPosition = computed(() => {
  if (!props.isStatic && props.restPosition && (!isHovering.value || reducedMotion.value === 'reduce')) {
    return { x: `${props.restPosition.x}%`, y: `${props.restPosition.y}%` };
  }
  const position = props.isStatic ? props.position : mousePosition.value;
  return { x: `${position.x}px`, y: `${position.y}px` };
});
const transformOrigin = computed(() => `${lensPosition.value.x} ${lensPosition.value.y}`);
const mask = computed(() => `circle(${props.lensSize / 2}px at ${transformOrigin.value})`);

</script>

<template>
  <div
    class="relative z-20 overflow-hidden rounded-lg"
    @mouseenter="setIsHovering(true)"
    @mouseleave="setIsHovering(false)"
    @mousemove="handleMouseMove"
  >
    <slot />

    <div v-if="props.isStatic || props.restPosition || isHovering" aria-hidden="true">
      <Motion
        :initial="reducedMotion === 'reduce' || props.restPosition ? false : { opacity: 0, scale: 0.58 }"
        :animate="{
          opacity: 1,
          scale: 1,
        }"
        :transition="{ duration: 0.3, ease: 'easeOut' }"
        :leave="{ opacity: 0, scale: 0.8 }"
        class="pointer-events-none absolute inset-0 overflow-hidden"
        :style="{
          clipPath: mask,
          transformOrigin,
        }"
      >
        <div
          class="absolute inset-0"
          :style="{ transform: `scale(${props.zoomFactor})`, transformOrigin }"
        >
          <slot />
        </div>
      </Motion>
      <div v-if="props.restPosition" class="lens-rim" :style="{
        left: lensPosition.x, top: lensPosition.y,
        width: `${props.lensSize}px`, height: `${props.lensSize}px`,
      }" />
    </div>
  </div>
</template>

<style scoped>
.lens-rim {
  position: absolute;
  pointer-events: none;
  transform: translate(-50%, -50%);
  border: 2px solid #f4f4f4a8;
  border-radius: 50%;
  box-shadow: 0 0 0 1px #1118, inset 0 0 0 3px #ededed55, inset 5px 7px 15px #fffa, 0 8px 28px #0005;
}
</style>

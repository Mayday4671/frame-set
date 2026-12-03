<!-- Adapted from https://inspira-ui.com/r/floating-card.json. See LICENSE. -->
<script lang="ts" setup>
import { cn } from "@inspira-ui/plugins";
import { useMotionTemplate, useMotionValue, useSpring, useTransform } from "motion-v";
import { onBeforeUnmount, onMounted, type HTMLAttributes } from "vue";

export interface Props {
  as?: string;
  disabled?: boolean;
  rotateDepth?: number;
  translateDepth?: number;
  hoverLift?: number;
  hoverScale?: number;
  glareOpacity?: number;
  class?: HTMLAttributes['class'];
  surfaceClass?: HTMLAttributes['class'];
}

const props = withDefaults(defineProps<Props>(), {
  as: 'div',
  rotateDepth: 17.5,
  translateDepth: 20,
  hoverLift: 0,
  hoverScale: 1.05,
  glareOpacity: 0.6,
});

const floatingCardRef = useTemplateRef<HTMLElement>("floatingCardRef");
const cardRef = useTemplateRef<HTMLElement>("cardRef");
const glareRef = useTemplateRef<HTMLElement>("glareRef");

const x = useMotionValue(0);
const y = useMotionValue(0);
const scaleTarget = useMotionValue(1);
const liftTarget = useMotionValue(0);
const glareOpacityTarget = useMotionValue(0);

const mouseXSpring = useSpring(x);
const mouseYSpring = useSpring(y);
const scale = useSpring(scaleTarget, { damping: 22, stiffness: 260 });
const lift = useSpring(liftTarget, { damping: 22, stiffness: 260 });
const glareOpacity = useSpring(glareOpacityTarget, { damping: 24, stiffness: 220 });

const rotateX = useTransform(
  mouseYSpring,
  [-0.5, 0.5],
  [`-${props.rotateDepth}deg`, `${props.rotateDepth}deg`],
);
const rotateY = useTransform(
  mouseXSpring,
  [-0.5, 0.5],
  [`${props.rotateDepth}deg`, `-${props.rotateDepth}deg`],
);

const translateX = useTransform(
  mouseXSpring,
  [-0.5, 0.5],
  [`-${props.translateDepth}px`, `${props.translateDepth}px`],
);
const translateY = useTransform(
  mouseYSpring,
  [-0.5, 0.5],
  [`${props.translateDepth}px`, `-${props.translateDepth}px`],
);

const glareX = useTransform(mouseXSpring, [-0.5, 0.5], [0, 100]);
const glareY = useTransform(mouseYSpring, [-0.5, 0.5], [0, 100]);

const glareBackground = useMotionTemplate`radial-gradient(circle at ${glareX}% ${glareY}%, rgba(255, 255, 255, 0.9) 10%, rgba(255, 255, 255, 0.75) 20%, rgba(255, 255, 255, 0) 80%)`;
const cardTransform = useMotionTemplate`translateX(${translateX}) translateY(${translateY}) translateY(${lift}px) rotateX(${rotateX}) rotateY(${rotateY}) scale(${scale})`;

const cleanupFns: Array<() => void> = [];
let hovering = false;

function bindMotionValue<T>(
  value: { get: () => T; on: (event: "change", handler: (latest: T) => void) => () => void },
  handler: (latest: T) => void,
) {
  handler(value.get());
  cleanupFns.push(value.on("change", handler));
}

onMounted(() => {
  if (props.disabled) return;
  if (cardRef.value) {
    bindMotionValue(cardTransform, (latest) => {
      cardRef.value!.style.transform = latest;
    });
  }

  if (glareRef.value) {
    bindMotionValue(glareBackground, (latest) => {
      glareRef.value!.style.background = latest;
    });
    bindMotionValue(glareOpacity, (latest) => {
      glareRef.value!.style.opacity = String(latest);
    });
  }
});

onBeforeUnmount(() => {
  cleanupFns.forEach((cleanup) => cleanup());
});

function handlePointerMove(e: PointerEvent) {
  if (!hovering || !floatingCardRef.value) return;

  const rect = floatingCardRef.value.getBoundingClientRect();

  const width = rect.width;
  const height = rect.height;

  if (!width || !height) return;

  const xPct = (e.clientX - rect.left) / width - 0.5;
  const yPct = (e.clientY - rect.top) / height - 0.5;

  x.set(xPct);
  y.set(yPct);
}

function handlePointerEnter(e: PointerEvent) {
  if (props.disabled || e.pointerType === 'touch' || window.matchMedia('(prefers-reduced-motion: reduce)').matches) return;

  hovering = true;
  scaleTarget.set(props.hoverScale);
  liftTarget.set(-props.hoverLift);
  glareOpacityTarget.set(props.glareOpacity);
}

function resetCard() {
  if (!hovering) return;
  hovering = false;
  x.set(0);
  y.set(0);
  scaleTarget.set(1);
  liftTarget.set(0);
  glareOpacityTarget.set(0);
}
</script>

<template>
  <component
    :is="as"
    ref="floatingCardRef"
    :class="cn(!disabled && 'perspective-distant', props.class)"
    @pointerenter="handlePointerEnter"
    @pointermove="handlePointerMove"
    @pointerleave="resetCard"
    @pointercancel="resetCard"
  >
    <div
      ref="cardRef"
      :class="cn('relative', props.surfaceClass)"
    >
      <slot />
      <div
        v-if="!disabled"
        ref="glareRef"
        class="pointer-events-none absolute inset-0 rounded-[inherit] opacity-0 mix-blend-overlay"
        aria-hidden="true"
      />
    </div>
  </component>
</template>

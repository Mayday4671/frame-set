<!-- Adapted from https://registry.inspira-ui.com/number-ticker.json. See LICENSE. -->
<script setup lang="ts">
import { cn } from "@inspira-ui/plugins";
import { TransitionPresets, useElementVisibility, usePreferredReducedMotion, useTransition } from "@vueuse/core";
import { computed, ref, watch } from "vue";

type TransitionsPresetsKeys = keyof typeof TransitionPresets;

interface NumberTickerProps {
  value?: number;
  direction?: "up" | "down";
  duration?: number;
  delay?: number;
  decimalPlaces?: number;
  class?: string;
  transition?: TransitionsPresetsKeys;
}

const props = withDefaults(defineProps<NumberTickerProps>(), {
  value: 0,
  direction: "up",
  delay: 0,
  duration: 1000,
  decimalPlaces: 2,
  transition: "easeOutCubic",
});

const spanRef = ref<HTMLSpanElement>();

const reducedMotion = usePreferredReducedMotion();
const transitionValue = ref(props.value);

const transitionOutput = useTransition(transitionValue, {
  delay: props.delay,
  duration: props.duration,
  disabled: computed(() => reducedMotion.value === "reduce"),
  transition: TransitionPresets[props.transition],
});

const output = computed(() => {
  return new Intl.NumberFormat("en-US", {
    minimumFractionDigits: props.decimalPlaces,
    maximumFractionDigits: props.decimalPlaces,
  }).format(Number(transitionOutput.value.toFixed(props.decimalPlaces)));
});

const isInView = useElementVisibility(spanRef, {
  threshold: 0,
});

const hasBeenInView = ref(false);

const stopIsInViewWatcher = watch(
  isInView,
  (isVisible) => {
    if (isVisible && !hasBeenInView.value) {
      hasBeenInView.value = true;
      transitionValue.value = props.direction === "down" ? 0 : props.value;
      stopIsInViewWatcher();
    }
  },
  { immediate: true },
);

watch(
  () => props.value,
  (newVal) => {
    if (hasBeenInView.value) {
      transitionValue.value = props.direction === "down" ? 0 : newVal;
    }
  },
);
</script>

<template>
  <span
    ref="spanRef"
    :class="cn(`inline-block tabular-nums`, props.class)"
  >
    {{ output }}
  </span>
</template>

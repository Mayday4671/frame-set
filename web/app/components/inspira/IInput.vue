<!-- Adapted from https://registry.inspira-ui.com/input.json. See LICENSE. -->
<!-- Uses base code from shadcn-vue Input component and extends it's functionality-->
<script setup lang="ts">
import type { HTMLAttributes } from "vue";
import { cn } from "@inspira-ui/plugins";
import { useVModel } from "@vueuse/core";
import { computed, ref } from "vue";

defineOptions({
  inheritAttrs: false,
});

const props = defineProps<{
  defaultValue?: string;
  modelValue?: string;
  class?: HTMLAttributes["class"];
  containerClass?: HTMLAttributes["class"];
}>();

const emits = defineEmits<{
  (e: "update:modelValue", payload: string): void;
}>();

const modelValue = useVModel(props, "modelValue", emits, {
  passive: true,
  defaultValue: props.defaultValue,
});

const inputContainerRef = ref<HTMLDivElement | null>(null);
const mouse = ref<{ x: number; y: number }>({ x: 0, y: 0 });
const radius = 100;
const visible = ref(false);

const containerBg = computed(() => {
  return `
        radial-gradient(
          ${visible.value ? `${radius}px` : "0px"} circle at ${mouse.value.x}px ${mouse.value.y}px,
          var(--primary),
          transparent 80%
        )
      `;
});

function handleMouseMove({ clientX, clientY }: MouseEvent) {
  if (!inputContainerRef.value) return;

  const { left, top } = inputContainerRef.value.getBoundingClientRect();
  mouse.value = { x: clientX - left, y: clientY - top };
}
</script>

<template>
  <div
    ref="inputContainerRef"
    :style="{
      background: containerBg,
    }"
    :class="cn('group/input rounded-lg p-[2px] transition duration-300', props.containerClass)"
    @mouseleave="() => (visible = false)"
    @mousemove="handleMouseMove"
    @mouseenter="() => (visible = true)"
  >
    <input
      v-bind="$attrs"
      v-model="modelValue"
      :class="
        cn(
          `flex h-10 w-full rounded-md border border-input bg-background px-3 py-2 text-sm text-foreground transition duration-300 placeholder:text-muted-foreground focus-visible:ring-2 focus-visible:ring-ring focus-visible:outline-none disabled:cursor-not-allowed disabled:opacity-50`,
          props.class,
        )
      "
    />
  </div>
</template>


<!-- Adapted from https://registry.inspira-ui.com/bento-grid.json. See LICENSE. -->
<script lang="ts" setup>
import type { HTMLAttributes } from "vue";
import { cn } from "@inspira-ui/plugins";

interface Props {
  class?: HTMLAttributes["class"];
}

const props = defineProps<Props>();
</script>

<template>
  <div
    :class="
      cn(
        `grid gap-4`,
        props.class,
      )
    "
  >
    <slot />
  </div>
</template>

<!-- Adapted from https://registry.inspira-ui.com/animated-modal.json. See LICENSE. -->
<script setup lang="ts">
import { cn } from "@inspira-ui/plugins";
interface Props {
  class?: string;
  padded?: boolean;
}

const props = withDefaults(defineProps<Props>(), {
  class: "",
  padded: true,
});
</script>

<template>
  <div :class="cn(`flex flex-1 flex-col`, props.padded && 'p-8 md:p-10', props.class)">
    <slot />
  </div>
</template>

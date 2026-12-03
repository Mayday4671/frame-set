<!-- Adapted from https://www.shadcn-vue.com/r/styles/new-york-v4/table.json. See ../LICENSE. -->
<script setup lang="ts">
import type { HTMLAttributes } from "vue"
import { cn } from "~/lib/utils"

const props = defineProps<{
  class?: HTMLAttributes["class"]
}>()
</script>

<template>
  <tr
    data-slot="table-row"
    :class="cn('data-[state=selected]:bg-muted transition-colors', props.class)"
  >
    <slot />
  </tr>
</template>

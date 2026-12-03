<!-- Adapted from https://www.shadcn-vue.com/r/styles/new-york-v4/table.json. See ../LICENSE. -->
<script setup lang="ts">
import type { HTMLAttributes } from "vue"
import { cn } from "~/lib/utils"

const props = defineProps<{
  class?: HTMLAttributes["class"]
  label: string
}>()
</script>

<template>
  <div data-slot="table-container" class="ui-table-scroll w-full overflow-x-auto"
       tabindex="0" role="region" :aria-label="label">
    <table data-slot="table" :aria-label="label" :class="cn('w-full caption-bottom text-sm', props.class)">
      <slot />
    </table>
  </div>
</template>

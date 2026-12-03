<!-- Adapted from https://www.shadcn-vue.com/r/styles/new-york-v4/empty.json. See ../LICENSE. -->
<script setup lang="ts">
import type { HTMLAttributes } from "vue"
import { cn } from "~/lib/utils"

const props = defineProps<{
  class?: HTMLAttributes["class"]
  bare?: boolean
}>()
</script>

<template>
  <div
    data-slot="empty"
    :class="cn(
      !bare && 'flex min-w-0 flex-1 flex-col items-center justify-center gap-6 text-balance rounded-lg border-dashed p-6 text-center md:p-12',
      props.class,
    )"
  >
    <slot />
  </div>
</template>

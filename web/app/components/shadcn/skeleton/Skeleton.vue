<!-- Adapted from https://www.shadcn-vue.com/r/styles/new-york-v4/skeleton.json. See ../LICENSE. -->
<script setup lang="ts">
import type { HTMLAttributes } from "vue"
import { cn } from "~/lib/utils"

interface SkeletonProps {
  class?: HTMLAttributes["class"]
  animated?: boolean
}

const props = withDefaults(defineProps<SkeletonProps>(), { animated: true })
</script>

<template>
  <div
    data-slot="skeleton"
    :class="cn('rounded-md bg-primary/10', animated && 'motion-safe:animate-pulse', props.class)"
  />
</template>

<script setup lang="ts">
import { cn } from '~/lib/utils'

const props = withDefaults(defineProps<{ as?: string; class?: string }>(), { as: 'section' })
</script>

<template>
  <InspiraCardSpotlight :as="as" flat gradient-color="var(--primary)" :gradient-opacity="0.08"
                        :class="cn('relative min-w-0 rounded-xl border border-border bg-card shadow-[0_1px_2px_rgb(20_20_50_/_0.04)]', props.class)">
    <slot />
  </InspiraCardSpotlight>
</template>

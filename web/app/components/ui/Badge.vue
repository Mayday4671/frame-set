<script setup lang="ts">
import type { BadgeVariants } from '../shadcn/badge/variants'
import { cn } from '~/lib/utils'

const props = withDefaults(defineProps<{ variant?: BadgeVariants['variant']; class?: string }>(), { variant: 'secondary' })
</script>
<template>
  <ShadcnBadge as="span" :variant="variant" :data-variant="variant"
               :class="cn('ui-badge rounded-md text-[11px]', variant === 'outline' && 'border-border bg-background', props.class)">
    <slot />
  </ShadcnBadge>
</template>


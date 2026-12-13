<script setup lang="ts">
/** 统一业务按钮的样式、尺寸与禁用反馈。 */
import { computed, type HTMLAttributes } from 'vue'
import { cva, type VariantProps } from 'class-variance-authority'
import { NuxtLink } from '#components'
import type { RouteLocationRaw } from 'vue-router'
import { cn } from '~/lib/utils'
const variants=cva('inline-flex shrink-0 items-center justify-center gap-2 whitespace-nowrap rounded-md text-sm font-medium transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring disabled:pointer-events-none disabled:opacity-50 [&_svg]:size-4 [&_svg]:shrink-0',{
 variants:{
   variant:{
     default:'bg-primary text-primary-foreground hover:bg-primary/90',
     outline:'border border-input bg-background hover:bg-muted aria-pressed:bg-accent aria-pressed:text-primary',
     secondary:'bg-secondary text-secondary-foreground hover:bg-secondary/80',
     ghost:'hover:bg-muted hover:text-foreground',
     'destructive-outline':'border border-destructive/25 bg-destructive/5 text-destructive hover:border-destructive/45 hover:bg-destructive/10 focus-visible:ring-destructive/40 dark:text-red-300',
     destructive:'bg-destructive text-white hover:bg-destructive/90'
   },
   size:{default:'h-9 px-4 py-2',sm:'h-8 rounded-md px-3 text-xs',lg:'h-10 rounded-md px-5',icon:'size-9'}
 },
 defaultVariants:{variant:'default',size:'default'}
})
type V=VariantProps<typeof variants>
const props=defineProps<{unstyled?:boolean;variant?:V['variant'];size?:V['size'];to?:RouteLocationRaw;class?:HTMLAttributes['class']}>()
const classes=computed(()=>props.unstyled ? props.class : cn(variants({variant:props.variant,size:props.size}),props.class))
</script>
<template>
  <InspiraRippleButton :as="to ? NuxtLink : 'button'" :to="to" :class="classes"
                       :data-ui-button="unstyled ? 'plain' : (variant || 'default')"
                       ripple-color="currentColor" :duration="420" unstyled>
    <slot />
  </InspiraRippleButton>
</template>

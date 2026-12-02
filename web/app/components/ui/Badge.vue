<script setup lang="ts">
import { cn } from '~/lib/utils'
const props=withDefaults(defineProps<{variant?:'default'|'secondary'|'outline'|'success'|'warning'|'destructive';class?:string}>(),{variant:'secondary'})
const styles={default:'bg-primary text-primary-foreground',secondary:'bg-secondary text-secondary-foreground',outline:'border border-border bg-background',success:'bg-emerald-50 text-emerald-700',warning:'bg-amber-50 text-amber-700',destructive:'bg-red-50 text-red-700'}
</script>
<template><span :data-variant="variant" :class="cn('ui-badge inline-flex items-center rounded-md px-2 py-0.5 text-[11px] font-medium whitespace-nowrap',styles[variant],props.class)"><slot/></span></template>


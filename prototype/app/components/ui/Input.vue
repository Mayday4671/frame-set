<script setup lang="ts">
import { cn } from '~/lib/utils'
const model=defineModel<string>({default:''})
const props=defineProps<{class?:string;type?:string}>()
</script>
<template><input v-model="model" :type="type || 'text'" :class="cn('h-9 w-full min-w-0 rounded-md border border-input bg-background px-3 text-sm shadow-xs placeholder:text-muted-foreground focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring disabled:opacity-50',props.class)"/></template>


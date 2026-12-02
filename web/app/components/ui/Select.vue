<script setup lang="ts">
import { SelectRoot,SelectTrigger,SelectValue,SelectPortal,SelectContent,SelectViewport,SelectItem,SelectItemText,SelectItemIndicator,SelectIcon } from 'reka-ui'
import { ChevronDown, Check } from '@lucide/vue'
import { cn } from '~/lib/utils'
const model=defineModel<string>({default:''})
defineProps<{options:{value:string;label:string}[];placeholder?:string;label: string;class?:string}>()
</script>
<template>
 <SelectRoot v-model="model"><SelectTrigger :aria-label="label" :class="cn('flex h-9 min-w-0 items-center justify-between gap-2 rounded-md border border-input bg-background px-3 text-sm font-medium focus-visible:ring-2 focus-visible:ring-ring', $props.class)"><SelectValue :placeholder="placeholder"/><SelectIcon><ChevronDown class="size-4 text-muted-foreground"/></SelectIcon></SelectTrigger>
 <SelectPortal><SelectContent position="popper" :side-offset="5" class="z-[100] min-w-[var(--reka-select-trigger-width)] rounded-md border border-border bg-popover p-1 text-popover-foreground shadow-lg"><SelectViewport><SelectItem v-for="option in options" :key="option.value" :value="option.value" class="relative flex cursor-pointer items-center rounded-sm py-2 pl-3 pr-8 text-sm outline-none data-[highlighted]:bg-muted"><SelectItemText>{{option.label}}</SelectItemText><SelectItemIndicator class="absolute right-2"><Check class="size-4"/></SelectItemIndicator></SelectItem></SelectViewport></SelectContent></SelectPortal></SelectRoot>
</template>


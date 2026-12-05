<script setup lang="ts">
import { X } from '@lucide/vue'

const selection = defineModel<string[]>({ required: true })
const props = defineProps<{
  label: string
  options: { value: string; label: string; caseCount?: number }[]
  showAll?: boolean
  removable?: boolean
}>()
const all = '__all__'
const countFormat = new Intl.NumberFormat('zh-CN')
const itemClass = 'gallery-facet-item h-auto min-h-8 max-w-full gap-1.5 rounded-md border-border bg-card px-3 py-1 text-[13px] font-medium text-foreground shadow-none transition-[background-color,border-color,color,box-shadow] motion-reduce:transition-none hover:bg-muted data-[state=on]:bg-accent data-[state=on]:text-primary'
const groupSelection = computed(() => props.showAll && !selection.value.length ? [all] : selection.value)

function select(values: unknown) {
  if (!Array.isArray(values)) return
  selection.value = props.showAll && selection.value.length && values.includes(all)
    ? []
    : values.filter((value): value is string => typeof value === 'string' && value !== all)
}
</script>

<template>
  <ShadcnToggleGroup type="multiple" variant="outline" :spacing="1" :aria-label="label"
                     :model-value="groupSelection" class="gallery-facet-options"
                     @update:model-value="select">
    <ShadcnToggleGroupItem v-if="showAll" :value="all" :class="itemClass">全部</ShadcnToggleGroupItem>
    <ShadcnToggleGroupItem v-for="option in options" :key="option.value" :value="option.value"
                           :class="[itemClass, showAll ? 'data-[state=on]:border-primary/60' : 'data-[state=on]:border-transparent']">
      <span class="min-w-0 whitespace-normal wrap-anywhere">{{ option.label }}</span>
      <span v-if="option.caseCount !== undefined" class="shrink-0 text-[11px] tabular-nums opacity-75">
        {{ countFormat.format(option.caseCount) }}<span class="sr-only"> 件作品</span>
      </span>
      <X v-if="removable && selection.includes(option.value)" class="size-3" aria-hidden="true" />
    </ShadcnToggleGroupItem>
  </ShadcnToggleGroup>
</template>

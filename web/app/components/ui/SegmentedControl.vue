<script setup lang="ts">
const value = defineModel<string>({ required: true })
const props = defineProps<{ label: string; options: { value: string; label: string }[]; appearance?: 'category' | 'sort' }>()
const tabs = computed(() => props.options.map(option => ({ value: option.value, title: option.label })))
const activeClass = computed(() => ({
  category: 'rounded-md bg-[#202329]',
  sort: 'rounded-md bg-card shadow-[0_2px_4px_#251f3229]',
  default: 'rounded-md bg-primary dark:bg-primary',
})[props.appearance ?? 'default'])
</script>

<template>
  <InspiraAnimatedTabs v-model="value" :label="label" :tabs="tabs" controls-only
                       :fade-indicator="appearance === 'category'"
                       :container-class-name="appearance === 'category' ? 'ui-segmented w-fit flex-wrap overflow-visible' : 'ui-segmented w-fit overflow-x-auto sm:overflow-x-auto'"
                       tab-class-name="ui-segmented-item rounded-md px-3 py-0"
                       :active-tab-class-name="activeClass" />
</template>

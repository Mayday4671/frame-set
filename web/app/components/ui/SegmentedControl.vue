<script setup lang="ts">
const value = defineModel<string>({ required: true })
const props = defineProps<{ label: string; options: { value: string; label: string }[] }>()
const tabs = computed(() => props.options.map(option => ({ value: option.value, title: option.label })))
</script>

<template>
  <InspiraAnimatedTabs v-model="value" :label="label" :tabs="tabs" controls-only
                       container-class-name="ui-segmented w-fit overflow-x-auto sm:overflow-x-auto"
                       tab-class-name="ui-segmented-item rounded-md px-3 py-0"
                       active-tab-class-name="rounded-md bg-primary dark:bg-primary" />
</template>

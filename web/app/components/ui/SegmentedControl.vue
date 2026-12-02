<script setup lang="ts">
import { ToggleGroupItem, ToggleGroupRoot } from 'reka-ui'

const value = defineModel<string>({ required: true })
defineProps<{ label: string; options: { value: string; label: string }[] }>()
</script>

<template>
  <ToggleGroupRoot type="single" :model-value="value" :aria-label="label" class="ui-segmented"
                   @update:model-value="typeof $event === 'string' && $event && (value = $event)">
    <ToggleGroupItem v-for="option in options" :key="option.value" type="button" :value="option.value"
                     class="ui-segmented-item">
      {{ option.label }}
    </ToggleGroupItem>
  </ToggleGroupRoot>
</template>

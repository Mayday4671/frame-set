<script setup lang="ts">
import { cn } from '~/lib/utils'

const model = defineModel<string>({ default: '' })
const props = defineProps<{
  options: { value: string; label: string }[]
  label: string
  placeholder?: string
  portalTo?: string
  size?: 'sm' | 'default'
  class?: string
}>()
</script>

<template>
  <ShadcnSelect v-model="model">
    <ShadcnSelectTrigger :aria-label="label" :size="size" :class="cn('min-w-0 bg-background font-medium dark:bg-background', props.class)">
      <ShadcnSelectValue :placeholder="placeholder" />
    </ShadcnSelectTrigger>
    <ShadcnSelectContent class="z-[100]" :side-offset="2" :portal-to="portalTo">
      <ShadcnSelectItem v-for="option in options" :key="option.value" :value="option.value"
                        class="cursor-pointer focus:bg-muted data-[highlighted]:bg-muted">
        {{ option.label }}
      </ShadcnSelectItem>
    </ShadcnSelectContent>
  </ShadcnSelect>
</template>


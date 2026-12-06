<script setup lang="ts">
import { cn } from '~/lib/utils'

const model = defineModel<string>({ default: '' })
const props = defineProps<{
  options: { value: string; label: string }[]
  label: string
  placeholder?: string
  portalTo?: string
  size?: 'sm' | 'default'
  appearance?: 'filter'
  class?: string
}>()
</script>

<template>
  <ShadcnSelect v-model="model">
    <ShadcnSelectTrigger :aria-label="label" :size="size"
                         :class="cn('min-w-0 bg-background font-medium dark:bg-background', appearance === 'filter' && 'ui-filter-select', props.class)">
      <ShadcnSelectValue :placeholder="placeholder" />
    </ShadcnSelectTrigger>
    <ShadcnSelectContent :class="cn('z-[100]', appearance === 'filter' && 'ui-filter-select-menu')"
                         :side-offset="appearance === 'filter' ? 5 : 2" :portal-to="portalTo">
      <ShadcnSelectItem v-for="option in options" :key="option.value" :value="option.value"
                        class="cursor-pointer focus:bg-muted data-[highlighted]:bg-muted">
        {{ option.label }}
      </ShadcnSelectItem>
    </ShadcnSelectContent>
  </ShadcnSelect>
</template>

<style>
.ui-filter-select {
  border-color: transparent;
  background: var(--muted);
  box-shadow: none;
  font-size: 13px;
}

.ui-filter-select:is(:hover, [data-state="open"]) {
  background: var(--selected);
  color: var(--primary);
}

.ui-filter-select:focus-visible { outline: 2px solid var(--primary); outline-offset: 2px; }
.ui-filter-select > svg { opacity: .75; }

.ui-filter-select-menu {
  min-width: var(--reka-select-trigger-width, 10rem);
  max-width: min(18rem, calc(100vw - 24px));
  max-height: min(360px, var(--reka-select-content-available-height, 360px));
  border-color: var(--border);
  border-radius: 8px;
  background: var(--card);
  box-shadow: 0 6px 20px rgb(36 32 67 / .12);
  outline: none;
  color: var(--foreground);
}

.ui-filter-select-menu [data-slot="select-item"] {
  min-height: 30px;
  border-radius: 5px;
  font-size: 13px;
  overflow-wrap: anywhere;
}

.ui-filter-select-menu [data-slot="select-item"][data-highlighted] { background: var(--muted); }
.ui-filter-select-menu [data-slot="select-item"][data-state="checked"] {
  background: var(--selected);
  color: var(--primary);
  font-weight: 600;
}
.ui-filter-select-menu [data-slot="select-item"][data-state="checked"] svg { color: currentColor; }
</style>


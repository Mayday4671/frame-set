<script setup lang="ts">
import { cn } from '~/lib/utils'

const props = defineProps<{ label: string; class?: string }>()
</script>

<template>
  <ShadcnTable :label="label" :class="cn('ui-data-table', props.class)">
    <ShadcnTableHeader><slot name="header" /></ShadcnTableHeader>
    <ShadcnTableBody><slot /></ShadcnTableBody>
  </ShadcnTable>
</template>

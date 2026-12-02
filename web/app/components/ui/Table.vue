<script setup lang="ts">
import { cn } from '~/lib/utils'

const props = defineProps<{ label: string; class?: string }>()
</script>

<template>
  <div class="ui-table-scroll overflow-x-auto" tabindex="0" role="region" :aria-label="label">
    <table :aria-label="label" :class="cn('ui-data-table', props.class)">
      <thead><slot name="header" /></thead>
      <tbody><slot /></tbody>
    </table>
  </div>
</template>

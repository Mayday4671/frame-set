<script setup lang="ts">
const value = defineModel<string | null>({ default: '' })
</script>

<template>
  <textarea v-model="value" class="min-w-0 w-full resize-y rounded-md border border-input bg-background px-3 py-2 text-sm focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring disabled:opacity-50" />
</template>

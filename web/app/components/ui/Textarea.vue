<script setup lang="ts">
const value = defineModel<string | null>({ default: '' })

function updateValue(next: string | number) {
  value.value = String(next)
}
</script>

<template>
  <ShadcnTextarea :model-value="value ?? ''" class="min-h-0 min-w-0 resize-y field-sizing-fixed bg-background text-sm dark:bg-background"
                  @update:model-value="updateValue" />
</template>

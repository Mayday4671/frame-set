<script setup lang="ts">
defineProps<{ label?: string }>()
</script>

<template>
  <div class="flex min-w-0 flex-col gap-1">
    <span v-if="label" class="text-xs text-muted-foreground">{{ label }}</span>
    <div class="studio-field relative flex min-w-0 flex-auto flex-col">
      <slot />
      <AdminMediaGlow :radius="8" />
    </div>
  </div>
</template>

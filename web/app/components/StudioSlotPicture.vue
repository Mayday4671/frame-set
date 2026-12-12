<script setup lang="ts">
defineProps<{ admin?: boolean; disabled: boolean; label: string }>()
defineEmits<{ choose: [] }>()
</script>

<template>
  <button v-if="admin" type="button" class="block size-full enabled:cursor-pointer focus-visible:-outline-offset-2"
          :disabled="disabled" :aria-label="label" :title="label" aria-haspopup="dialog" @click="$emit('choose')">
    <slot />
  </button>
  <slot v-else />
</template>

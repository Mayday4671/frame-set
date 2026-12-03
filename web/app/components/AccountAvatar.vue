<script setup lang="ts">
import { AvatarImage } from 'reka-ui'

const props = defineProps<{ name: string; src?: string | null }>()
const initial = computed(() => [...props.name.trim()][0]?.toLocaleUpperCase() ?? '帧')
</script>

<template>
  <ShadcnAvatar aria-hidden="true">
    <AvatarImage v-if="src" :key="src" :src="src" referrerpolicy="no-referrer" alt="" class="size-full object-cover" />
    <ShadcnAvatarFallback class="bg-accent font-semibold text-primary">{{ initial }}</ShadcnAvatarFallback>
  </ShadcnAvatar>
</template>

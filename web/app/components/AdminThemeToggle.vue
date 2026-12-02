<script setup lang="ts">
import { Moon, Sun } from '@lucide/vue'

const theme = defineModel<'light' | 'dark'>({ required: true })
const isDark = computed(() => theme.value === 'dark')
</script>

<template>
  <UiButton type="button" variant="outline" size="sm" aria-label="暗色模式"
            :aria-pressed="isDark" :title="isDark ? '切换到浅色' : '切换到暗色'"
            @click="theme = isDark ? 'light' : 'dark'">
    <Sun v-if="isDark" aria-hidden="true" />
    <Moon v-else aria-hidden="true" />
    <span aria-hidden="true">{{ isDark ? '浅色' : '深色' }}</span>
  </UiButton>
</template>

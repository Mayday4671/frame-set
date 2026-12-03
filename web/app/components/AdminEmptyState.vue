<script setup lang="ts">
import type { Component } from 'vue'
import { Inbox } from '@lucide/vue'

defineProps<{ title: string; icon?: Component }>()
</script>

<template>
  <ShadcnEmpty bare class="admin-empty">
    <span class="admin-empty-icon"><component :is="icon ?? Inbox" :size="21" aria-hidden="true" /></span>
    <p class="font-semibold text-foreground">{{ title }}</p>
    <slot />
  </ShadcnEmpty>
</template>

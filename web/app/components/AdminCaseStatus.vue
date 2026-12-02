<script setup lang="ts">
import type { CaseStatus } from '~/types/admin'

defineProps<{ status: CaseStatus }>()

const variants = {
  DRAFT: 'secondary',
  PENDING_REVIEW: 'warning',
  PUBLISHED: 'success',
  REJECTED: 'destructive',
  UNPUBLISHED: 'outline',
} as const
</script>

<template>
  <UiBadge :variant="variants[status]" class="gap-1.5 rounded-full px-2.5 py-1">
    <span class="size-1.5 rounded-full bg-current opacity-70" aria-hidden="true" />
    {{ caseStatusLabels[status] }}
  </UiBadge>
</template>

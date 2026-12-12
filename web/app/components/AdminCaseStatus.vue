<script setup lang="ts">
import type { CaseStatus } from '~/types/admin'

defineProps<{ status: CaseStatus }>()

const variants = {
  DRAFT: 'warning',
  PENDING_REVIEW: 'warning',
  PUBLISHED: 'success',
  REJECTED: 'destructive',
  UNPUBLISHED: 'secondary',
} as const
</script>

<template>
  <UiBadge :variant="variants[status]" class="admin-status gap-1.5 rounded-md px-2 py-0.5">
    <span class="size-1.5 rounded-full bg-current opacity-70" aria-hidden="true" />
    {{ caseStatusLabels[status] }}
  </UiBadge>
</template>
<style scoped>
.admin-status { flex: none; font-size: clamp(.75rem, .5rem + .28vw, .94rem); line-height: 1.5; }
</style>

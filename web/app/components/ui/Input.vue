<script setup lang="ts">
import { cn } from '~/lib/utils'
const model=defineModel<string>({default:''})
const props=defineProps<{class?:string;type?:string}>()
</script>
<template>
  <InspiraIInput v-model="model" :type="type || 'text'" container-class="min-w-0"
                 :class="cn('h-9 min-w-0 shadow-xs', props.class)" />
</template>


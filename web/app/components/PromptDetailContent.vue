<script setup lang="ts">
import type { PromptDetail } from '~/types/catalog'

const props = defineProps<{ detail: PromptDetail; heading: 'h2' | 'h3' }>()
const sourceLabel = computed(() => {
  const url = URL.parse(props.detail.source.url ?? '')
  return url && ['x.com', 'www.x.com', 'twitter.com', 'www.twitter.com'].includes(url.hostname) ? '去原帖返图' : '查看原始来源'
})
const metadata = computed(() => [
  props.detail.category === '未分类' ? null : props.detail.category,
  props.detail.model,
  props.detail.source.author,
  props.detail.source.url ? null : props.detail.source.name,
].filter(Boolean).join(' · '))
</script>

<template>
  <div v-if="metadata || detail.source.url" class="mt-2 flex flex-wrap items-baseline gap-x-4 gap-y-1 border-b border-border pb-4 text-sm text-muted-foreground">
    <span v-if="metadata">{{ metadata }}</span>
    <a v-if="detail.source.url" :href="detail.source.url" target="_blank" rel="noopener noreferrer"
       class="text-primary underline-offset-4 hover:underline">{{ sourceLabel }}</a>
  </div>
  <CasePrompt :prompt="detail.prompt" :heading="heading" full-text />
  <div v-if="detail.tags.length" class="mt-4 flex flex-wrap gap-2">
    <UiBadge v-for="tag in detail.tags" :key="tag.slug" variant="secondary">{{ tag.name }}</UiBadge>
  </div>
</template>

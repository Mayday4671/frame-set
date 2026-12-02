<script setup lang="ts">
import { Check, ChevronDown, Copy, FileText, Languages } from '@lucide/vue'
import { AccordionContent, AccordionHeader, AccordionItem, AccordionRoot, AccordionTrigger } from 'reka-ui'

const props = defineProps<{ original: string; language: string; chinese?: string | null }>()
const expanded = ref<string[]>([])
const copyStatus = ref<{ id: string; ok: boolean }>()
const sections = computed(() => [
  {
    id: 'original',
    label: /^en(?:-|$)/i.test(props.language) ? '英文原文' : '原文',
    language: props.language,
    text: props.original,
    icon: FileText,
  },
  { id: 'chinese', label: '中文译文', language: 'zh-CN', text: props.chinese ?? '', icon: Languages },
].filter(section => section.text.trim()))

async function copyPrompt(id: string, text: string) {
  copyStatus.value = undefined
  try {
    await navigator.clipboard.writeText(text)
    copyStatus.value = { id, ok: true }
  } catch {
    copyStatus.value = { id, ok: false }
  }
}
</script>

<template>
  <AccordionRoot v-model="expanded" type="multiple" class="admin-prompt-list">
    <AccordionItem v-for="section in sections" :key="section.id" :value="section.id" class="admin-prompt-item">
      <div class="admin-prompt-toolbar">
        <AccordionHeader as="h3" class="min-w-0 flex-1">
          <AccordionTrigger class="admin-prompt-trigger">
            <span class="admin-prompt-icon"><component :is="section.icon" :size="15" aria-hidden="true" /></span>
            <span class="flex-1">{{ section.label }}</span>
            <span class="admin-prompt-indicator">
              {{ expanded.includes(section.id) ? '收起' : '展开全文' }}
              <ChevronDown :size="14" aria-hidden="true" />
            </span>
          </AccordionTrigger>
        </AccordionHeader>
        <UiButton type="button" variant="outline" size="icon" class="size-8"
                  :aria-label="`复制${section.label}`" :title="`复制${section.label}`"
                  @click="copyPrompt(section.id, section.text)">
          <Check v-if="copyStatus?.id === section.id && copyStatus.ok" class="text-primary" aria-hidden="true" />
          <Copy v-else aria-hidden="true" />
        </UiButton>
      </div>
      <div v-if="!expanded.includes(section.id)" class="admin-prompt-excerpt" aria-hidden="true">
        <p :lang="section.language">{{ section.text.trim() }}</p>
      </div>
      <AccordionContent class="admin-prompt-expanded">
        <p :lang="section.language">{{ section.text }}</p>
      </AccordionContent>
      <p v-if="copyStatus?.id === section.id" class="admin-prompt-copy-status" :class="{ 'sr-only': copyStatus.ok }" role="status">
        {{ copyStatus.ok ? '已复制' : '复制失败，可展开全文后手动复制。' }}
      </p>
    </AccordionItem>
  </AccordionRoot>
</template>

<script setup lang="ts">
/** 展示后台提示词内容及复制操作。 */
import { Check, ChevronDown, Copy, FileText, Languages } from '@lucide/vue'
import { presentPrompt } from '~/utils/promptText'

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
].filter(section => section.text.trim()).map(section => ({
  ...section,
  presentation: presentPrompt(section.text, section.language),
})))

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
  <ShadcnAccordion v-model="expanded" type="multiple" class="admin-prompt-list">
    <ShadcnAccordionItem v-for="section in sections" :key="section.id" :value="section.id"
                        class="admin-prompt-item last:border-b">
      <div class="admin-prompt-toolbar">
        <ShadcnAccordionTrigger header-class="min-w-0 flex-1" class="admin-prompt-trigger items-center gap-2 px-[7px] py-1 hover:no-underline focus-visible:ring-2">
          <span class="admin-prompt-icon"><component :is="section.icon" :size="15" aria-hidden="true" /></span>
          <span class="flex-1">{{ section.label }}</span>
          <template #icon>
            <span class="admin-prompt-indicator">
              {{ expanded.includes(section.id) ? '收起' : '展开全文' }}
              <ChevronDown :size="14" aria-hidden="true" />
            </span>
          </template>
        </ShadcnAccordionTrigger>
        <UiButton type="button" variant="outline" size="icon" class="size-8"
                  :aria-label="`复制${section.label}`" :title="`复制${section.label}`"
                  @click="copyPrompt(section.id, section.presentation.text)">
          <Check v-if="copyStatus?.id === section.id && copyStatus.ok" class="text-primary" aria-hidden="true" />
          <Copy v-else aria-hidden="true" />
        </UiButton>
      </div>
      <div v-if="!expanded.includes(section.id)" class="admin-prompt-excerpt" aria-hidden="true">
        <PromptBody :presentation="section.presentation" :lang="section.language" />
      </div>
      <ShadcnAccordionContent class="admin-prompt-expanded pb-0">
        <PromptBody :presentation="section.presentation" :lang="section.language" />
      </ShadcnAccordionContent>
      <p v-if="copyStatus?.id === section.id" class="admin-prompt-copy-status" :class="{ 'sr-only': copyStatus.ok }" role="status">
        {{ copyStatus.ok ? '已复制' : '复制失败，可展开全文后手动复制。' }}
      </p>
    </ShadcnAccordionItem>
  </ShadcnAccordion>
</template>

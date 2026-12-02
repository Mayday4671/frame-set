<script setup lang="ts">
import { ChevronDown, Clipboard } from '@lucide/vue'
import { useResizeObserver } from '@vueuse/core'
import { CollapsibleContent, CollapsibleRoot, CollapsibleTrigger } from 'reka-ui'
import type { CatalogImage } from '~/types/catalog'

const props = defineProps<{ prompt: CatalogImage['prompt']; heading: 'h2' | 'h3'; inDialog?: boolean }>()
const original = computed(() => props.prompt.original.trim())
const chinese = computed(() => props.prompt.chinese?.trim())
const version = ref(original.value || !chinese.value ? 'original' : 'chinese')
const text = computed(() => version.value === 'chinese' ? props.prompt.chinese ?? '' : props.prompt.original)
const language = computed(() => version.value === 'chinese' ? 'zh-CN' : props.prompt.language)
const originalLabel = computed(() => /^en(?:-|$)/i.test(props.prompt.language) ? '英文原文' : '原文')
const variants = computed(() => [{ value: 'original', label: originalLabel.value }, { value: 'chinese', label: '中文译文' }])
const expanded = ref(false)
const copyStatus = ref('')
const promptId = useId()
const promptViewport = useTemplateRef<HTMLDivElement>('promptViewport')
const promptContent = useTemplateRef<HTMLParagraphElement>('promptContent')
const promptOverflows = ref(false)
const canFold = computed(() => text.value.trim().length > 220 || text.value.trim().split(/\r?\n/).length > 5)
const excerpt = computed(() => {
  const normalized = text.value.trim().replace(/\s+/g, ' ')
  return normalized.length > 240 ? normalized.slice(0, 240) + '…' : normalized
})

useResizeObserver([promptViewport, promptContent], () => {
  const viewport = promptViewport.value
  const content = promptContent.value
  promptOverflows.value = !!(viewport && content && content.offsetHeight > viewport.clientHeight)
  if (!promptOverflows.value) expanded.value = false
})

function resetPromptScroll() {
  if (promptViewport.value) promptViewport.value.scrollTop = 0
}

watch(version, () => {
  expanded.value = false
  copyStatus.value = ''
  resetPromptScroll()
})

function togglePrompt() {
  expanded.value = !expanded.value
  if (!expanded.value) resetPromptScroll()
}

async function copyPrompt() {
  const currentText = text.value
  try {
    await navigator.clipboard.writeText(currentText)
    if (text.value === currentText) copyStatus.value = '提示词已复制'
  } catch {
    if (text.value === currentText) copyStatus.value = '复制失败，请选中文字后手动复制。'
  }
}
</script>

<template>
  <CollapsibleRoot v-model:open="expanded" class="case-prompt">
    <div class="prompt-heading">
      <component :is="heading">对应提示词</component>
      <UiButton v-if="text.trim()" type="button" size="sm" @click="copyPrompt">
        <Clipboard aria-hidden="true" /> 复制提示词
      </UiButton>
    </div>
    <UiSegmentedControl v-if="original && chinese" v-model="version" :options="variants" label="提示词语言" class="prompt-versions" />
    <p v-else-if="text.trim()" class="prompt-language">{{ version === 'chinese' ? '中文译文' : originalLabel }}</p>
    <div v-if="inDialog && text.trim()" class="prompt-text prompt-text-frame"
         :data-expanded="expanded" :data-overflow="promptOverflows">
      <UiButton v-if="promptOverflows" type="button" variant="outline" size="icon" class="prompt-text-toggle size-7 bg-card"
                :aria-label="expanded ? '收起提示词' : '展开提示词'" :title="expanded ? '收起提示词' : '展开提示词'"
                :aria-expanded="expanded" :aria-controls="promptId" @click="togglePrompt">
        <ChevronDown :class="{ 'rotate-180': expanded }" aria-hidden="true" />
      </UiButton>
      <div :id="promptId" ref="promptViewport" class="prompt-text-viewport"
           :tabindex="expanded ? 0 : undefined" :role="expanded ? 'region' : undefined"
           :aria-label="expanded ? '提示词正文' : undefined">
        <p ref="promptContent" :lang="language">{{ text.trim() }}</p>
      </div>
    </div>
    <div v-else-if="canFold" class="prompt-text prompt-text-foldable">
      <CollapsibleTrigger as-child>
        <UiButton type="button" variant="outline" size="icon" class="prompt-text-toggle size-7 bg-card"
                  :aria-label="expanded ? '收起提示词' : '展开提示词'" :title="expanded ? '收起提示词' : '展开提示词'">
          <ChevronDown :class="{ 'rotate-180': expanded }" aria-hidden="true" />
        </UiButton>
      </CollapsibleTrigger>
      <p v-if="!expanded" class="prompt-excerpt" :lang="language">{{ excerpt }}</p>
      <CollapsibleContent as="p" :lang="language">{{ text }}</CollapsibleContent>
    </div>
    <p v-else-if="text.trim()" class="prompt-text" :lang="language">{{ text }}</p>
    <p v-else class="prompt-language">来源未提供提示词</p>
    <p v-if="copyStatus" class="inline-status" role="status">{{ copyStatus }}</p>
  </CollapsibleRoot>
</template>

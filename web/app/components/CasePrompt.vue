<script setup lang="ts">
import { Check, ChevronDown, Clipboard } from '@lucide/vue'
import { useResizeObserver } from '@vueuse/core'
import { useToastManager } from 'reka-ui'
import type { CatalogImage } from '~/types/catalog'
import { presentPrompt } from '~/utils/promptText'

/** 前台作品详情提示词展示与一键复制模块，支持中英文切换与超长正文折叠展开。 */
const props = defineProps<{ prompt: CatalogImage['prompt']; heading: 'h2' | 'h3'; inDialog?: boolean; fullText?: boolean; scrollable?: boolean }>()
const { add: notify } = useToastManager()
const original = computed(() => props.prompt.original.trim())
const chinese = computed(() => props.prompt.chinese?.trim())
const version = ref(chinese.value && (props.inDialog || !original.value) ? 'chinese' : 'original')
const text = computed(() => version.value === 'chinese' ? props.prompt.chinese ?? '' : props.prompt.original)
const language = computed(() => version.value === 'chinese' ? 'zh-CN' : props.prompt.language)
const presentation = computed(() => presentPrompt(text.value, language.value))
const originalLabel = computed(() => /^en(?:-|$)/i.test(props.prompt.language) ? '英文原文' : '原文')
const variants = computed(() => {
  const originalOption = { value: 'original', label: originalLabel.value }
  const chineseOption = { value: 'chinese', label: '中文译文' }
  return props.inDialog ? [chineseOption, originalOption] : [originalOption, chineseOption]
})
const expanded = ref(false)
const copied = ref(false)
let copiedTimer: ReturnType<typeof setTimeout> | undefined
const promptId = useId()
const promptFrame = useTemplateRef<HTMLDivElement>('promptFrame')
const promptContent = useTemplateRef<HTMLDivElement>('promptContent')
const promptOverflows = ref(false)
const canFold = computed(() => presentation.value.text.trim().length > 220 || presentation.value.text.trim().split(/\r?\n/).length > 5)
const excerpt = computed(() => {
  const normalized = presentation.value.text.trim().replace(/\s+/g, ' ')
  return normalized.length > 240 ? normalized.slice(0, 240) + '…' : normalized
})

useResizeObserver([promptFrame, promptContent], () => {
  const frame = promptFrame.value
  const content = promptContent.value
  if (!frame || !content) return

  const { paddingTop, paddingBottom } = getComputedStyle(frame)
  const availableHeight = frame.clientHeight - parseFloat(paddingTop) - parseFloat(paddingBottom)
  promptOverflows.value = content.offsetHeight > availableHeight
  if (!promptOverflows.value) expanded.value = false
})

function clearCopied() {
  if (copiedTimer) clearTimeout(copiedTimer)
  copiedTimer = undefined
  copied.value = false
}

watch(version, () => {
  expanded.value = false
  clearCopied()
})
onBeforeUnmount(clearCopied)

async function copyPrompt() {
  const currentText = text.value
  try {
    await navigator.clipboard.writeText(presentation.value.text)
    if (text.value === currentText) {
      clearCopied()
      copied.value = true
      copiedTimer = setTimeout(() => { copied.value = false }, 2000)
      notify({ status: 'success', title: '提示词已复制' })
    }
  } catch {
    if (text.value === currentText) notify({ status: 'error', title: '复制失败，请选中文字后手动复制' })
  }
}
</script>

<template>
  <ShadcnCollapsible v-model:open="expanded" class="case-prompt">
    <div v-if="!inDialog || text.trim() || $slots.heading" class="prompt-controls">
      <slot name="heading">
        <component :is="heading" v-if="!inDialog" class="prompt-heading">{{ fullText ? '提示词' : '对应提示词' }}</component>
      </slot>
      <UiSegmentedControl v-if="original && chinese" v-model="version" :options="variants" label="提示词语言" class="prompt-versions" />
      <p v-else-if="!fullText && text.trim()" class="prompt-versions prompt-language">{{ version === 'chinese' ? '中文译文' : originalLabel }}</p>
      <UiButton v-if="text.trim()" type="button" size="sm" class="prompt-copy" @click="copyPrompt">
        <template v-if="!fullText"><Check v-if="copied" aria-hidden="true" /><Clipboard v-else aria-hidden="true" /></template>
        {{ copied ? '已复制' : (inDialog ? '复制' : '复制提示词') }}
      </UiButton>
    </div>
    <div v-if="inDialog && text.trim()" ref="promptFrame" class="prompt-text prompt-text-frame"
         :data-expanded="scrollable || expanded" :data-overflow="promptOverflows">
      <UiButton v-if="promptOverflows && !scrollable" type="button" variant="ghost" size="icon"
                class="prompt-text-toggle h-6 w-11 bg-transparent text-muted-foreground hover:bg-transparent"
                :aria-label="expanded ? '收起提示词' : '展开提示词'"
                :aria-expanded="expanded" :aria-controls="promptId" @click="expanded = !expanded">
        <ChevronDown class="motion-safe:transition-[rotate] motion-safe:duration-200" :class="{ 'rotate-180': expanded }" aria-hidden="true" />
      </UiButton>
      <div :id="promptId" class="prompt-text-viewport"
           :tabindex="expanded || (scrollable && promptOverflows) ? 0 : undefined"
           :role="scrollable || expanded ? 'region' : undefined"
           :aria-label="scrollable || expanded ? '提示词正文' : undefined">
        <div ref="promptContent" :lang="language">
          <PromptBody :presentation="presentation" />
        </div>
      </div>
    </div>
    <div v-else-if="canFold && !fullText" class="prompt-text prompt-text-foldable">
      <ShadcnCollapsibleTrigger as-child>
        <UiButton type="button" variant="outline" size="icon" class="prompt-text-toggle size-7 bg-card"
                  :aria-label="expanded ? '收起提示词' : '展开提示词'" :title="expanded ? '收起提示词' : '展开提示词'">
          <ChevronDown :class="{ 'rotate-180': expanded }" aria-hidden="true" />
        </UiButton>
      </ShadcnCollapsibleTrigger>
      <p v-if="!expanded" class="prompt-excerpt" :lang="language">{{ excerpt }}</p>
      <ShadcnCollapsibleContent as-child>
        <PromptBody :presentation="presentation" :lang="language" />
      </ShadcnCollapsibleContent>
    </div>
    <PromptBody v-else-if="text.trim()" class="prompt-text" :presentation="presentation" :lang="language" />
    <p v-else class="prompt-language">来源未提供提示词</p>
  </ShadcnCollapsible>
</template>

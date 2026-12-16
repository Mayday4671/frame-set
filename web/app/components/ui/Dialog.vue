<script setup lang="ts">
/** 封装业务弹窗的标题、内容、操作区与关闭行为。 */
import type { StyleValue } from 'vue'
import { cn } from '~/lib/utils'

const open = defineModel<boolean>('open', { default: false })
withDefaults(defineProps<{
  title: string; description?: string; wide?: boolean; bodyKey?: string; bodyClass?: string; panelClass?: string; centeredTitle?: boolean; overlayClass?: string
  closeOnOutside?: boolean; closeOnEsc?: boolean; showClose?: boolean; panelStyle?: StyleValue
}>(), { closeOnOutside: true, closeOnEsc: true, showClose: true })
const titleId = useId()
const descriptionId = useId()

// 登录框可能从作品详情或选图弹窗内打开。按打开顺序叠放，仅最上层响应外部点击和 Esc。
const layers = useState<string[]>('ui-dialog-layers', () => [])
const topmost = computed(() => layers.value.at(-1) === titleId)
const zIndex = computed(() => 10000 + Math.max(0, layers.value.indexOf(titleId)))
if (import.meta.client) {
  watch(open, (visible, _, onCleanup) => {
    if (!visible) return
    layers.value.push(titleId)
    onCleanup(() => {
      layers.value = layers.value.filter(id => id !== titleId)
    })
  }, { immediate: true })
}
</script>

<template>
  <InspiraAnimatedModal v-model:open="open" :close-on-esc="closeOnEsc && topmost">
    <InspiraAnimatedModalBody
        class="min-h-0 border-border bg-card shadow-xl outline-none dark:border-border dark:bg-card"
        :class="cn(wide
          ? 'wide-dialog max-h-[calc(100dvh-48px)] w-[min(1060px,calc(100%-48px))] max-[650px]:h-dvh max-[650px]:max-h-none max-[650px]:w-full max-[650px]:rounded-none max-[650px]:border-0'
          : 'max-h-[90dvh] w-[calc(100%-32px)] max-w-md', panelClass)"
        content-class="min-h-0"
        :style="panelStyle"
        :show-close="showClose"
        close-label="关闭"
        :overlay-class="overlayClass"
        :z-index="zIndex"
        :close-on-outside="closeOnOutside && topmost"
        :aria-labelledby="titleId"
        :aria-describedby="description ? descriptionId : undefined"
      >
        <slot name="decoration" />
        <header :class="wide ? 'wide-dialog-header' : centeredTitle ? 'shrink-0 px-12 pt-8 text-center' : 'shrink-0 px-6 pt-6 pr-12'">
          <h2 :id="titleId" :class="wide ? 'sr-only' : centeredTitle ? 'text-2xl font-semibold tracking-tight' : 'text-lg font-semibold'">{{ title }}</h2>
          <p v-if="description" :id="descriptionId" :class="wide ? 'sr-only' : 'mt-1 text-sm text-muted-foreground'">{{ description }}</p>
        </header>
        <InspiraAnimatedModalContent :key="bodyKey" :padded="false" class="min-h-0"
                                    :class="cn(wide ? 'wide-dialog-body' : 'overflow-y-auto px-6 empty:hidden', bodyClass)">
          <slot />
        </InspiraAnimatedModalContent>
        <InspiraAnimatedModalFooter v-if="$slots.footer" class="mt-5 shrink-0 gap-2.5 bg-muted dark:bg-muted">
          <slot name="footer" />
        </InspiraAnimatedModalFooter>
    </InspiraAnimatedModalBody>
  </InspiraAnimatedModal>
</template>

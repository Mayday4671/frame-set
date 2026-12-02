<script setup lang="ts">
const open = defineModel<boolean>('open', { default: false })
defineProps<{ title: string; description: string; wide?: boolean; bodyKey?: string }>()
const titleId = useId()
const descriptionId = useId()
</script>

<template>
  <InspiraAnimatedModal v-model:open="open">
    <InspiraAnimatedModalBody
        class="min-h-0 border-border bg-card shadow-xl outline-none dark:border-border dark:bg-card"
        :class="wide
          ? 'wide-dialog max-h-[calc(100dvh-48px)] w-[min(1060px,calc(100%-48px))] max-[650px]:h-dvh max-[650px]:max-h-none max-[650px]:w-full max-[650px]:rounded-none max-[650px]:border-0'
          : 'max-h-[90dvh] w-[calc(100%-32px)] max-w-md'"
        content-class="min-h-0"
        close-label="关闭"
        :aria-labelledby="titleId"
        :aria-describedby="descriptionId"
      >
        <header :class="wide ? 'wide-dialog-header' : 'shrink-0 px-6 pt-6 pr-12'">
          <h2 :id="titleId" :class="wide ? 'sr-only' : 'text-lg font-semibold'">{{ title }}</h2>
          <p :id="descriptionId" :class="wide ? 'sr-only' : 'mt-1 text-sm text-muted-foreground'">{{ description }}</p>
        </header>
        <InspiraAnimatedModalContent :key="bodyKey" :padded="false" class="min-h-0"
                                    :class="wide ? 'wide-dialog-body' : 'overflow-y-auto px-6 empty:hidden'">
          <slot />
        </InspiraAnimatedModalContent>
        <InspiraAnimatedModalFooter v-if="$slots.footer" class="mt-5 shrink-0 gap-2.5 bg-muted dark:bg-muted">
          <slot name="footer" />
        </InspiraAnimatedModalFooter>
    </InspiraAnimatedModalBody>
  </InspiraAnimatedModal>
</template>

<script setup lang="ts">
/** 后台详情、新增与编辑通用居中弹窗容器（保留组件原名，关闭时恢复焦点至触发元素）。 */
import { X } from '@lucide/vue'
import { DialogClose, DialogContent, DialogDescription, DialogOverlay, DialogPortal, DialogRoot, DialogTitle } from 'reka-ui'

const open = defineModel<boolean>('open', { required: true })
withDefaults(defineProps<{ title: string; description?: string; width?: number; nested?: boolean }>(), { width: 460 })
const descriptionId = useId()
let opener: HTMLElement | undefined

watch(open, (visible) => {
  if (visible && import.meta.client && document.activeElement instanceof HTMLElement
      && document.activeElement !== document.body) opener = document.activeElement
}, { immediate: true })

function restoreFocus(event: Event) {
  event.preventDefault()
  void nextTick(() => {
    if (opener?.isConnected && !opener.matches(':disabled')) opener.focus({ preventScroll: true })
    else document.getElementById('admin-main')?.focus({ preventScroll: true })
  })
}
</script>

<template>
  <DialogRoot v-model:open="open">
    <DialogPortal>
      <DialogOverlay class="admin-overlay" :class="{ 'is-nested': nested }" />
      <DialogContent class="admin-drawer" :class="{ 'is-nested': nested }" :style="{ '--admin-drawer-width': `${width}px` }"
                     :aria-describedby="description ? descriptionId : undefined" @close-auto-focus="restoreFocus">
        <header class="admin-drawer-header">
          <DialogTitle>{{ title }}</DialogTitle>
          <DialogClose as-child>
            <UiButton type="button" variant="ghost" size="icon" aria-label="关闭"><X aria-hidden="true" /></UiButton>
          </DialogClose>
        </header>
        <div class="admin-drawer-body">
          <DialogDescription v-if="description" :id="descriptionId" class="mb-4 text-muted-foreground">{{ description }}</DialogDescription>
          <slot />
        </div>
        <footer v-if="$slots.footer" class="admin-drawer-footer"><slot name="footer" /></footer>
      </DialogContent>
    </DialogPortal>
  </DialogRoot>
</template>

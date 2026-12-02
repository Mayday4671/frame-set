<!-- Adapted from https://registry.inspira-ui.com/file-upload.json. See LICENSE. -->
<script setup lang="ts">
import { UploadCloud } from '@lucide/vue'
import { Motion } from 'motion-v'
import { usePreferredReducedMotion } from '@vueuse/core'
import FileUploadGrid from './FileUploadGrid.vue'

const props = defineProps<{
  id: string
  title: string
  description: string
  accept: string
  multiple?: boolean
  disabled?: boolean
}>()
const emit = defineEmits<{ invalid: [message: string] }>()
const files = defineModel<File[]>({ required: true })
const input = ref<HTMLInputElement>()
const isActive = ref(false)
const reducedMotion = usePreferredReducedMotion()

function choose(selected: File[]) {
  if (props.disabled || !selected.length) return
  const allowedExtensions = props.accept.split(',')
  if ((!props.multiple && selected.length !== 1)
      || selected.some(file => !allowedExtensions.some(extension => file.name.toLowerCase().endsWith(extension)))) {
    emit('invalid', props.multiple ? '请选择 JPG 或 PNG 图片。' : '请选择一个 JSON 文件。')
    return
  }
  files.value = selected
}

function change(event: Event) {
  const target = event.target as HTMLInputElement
  choose(Array.from(target.files ?? []))
  target.value = ''
}

function drop(event: DragEvent) {
  isActive.value = false
  choose(Array.from(event.dataTransfer?.files ?? []))
}
</script>

<template>
  <div class="relative" @dragover.prevent="isActive = !disabled" @dragleave.self="isActive = false" @drop.prevent="drop">
    <input :id="id" ref="input" type="file" class="hidden" :accept="accept" :multiple="multiple"
           :disabled="disabled" @change="change">
    <button type="button" class="inspira-upload" :class="{ 'inspira-upload-active': isActive }"
            :disabled="disabled" :aria-describedby="`${id}-description`" @click="input?.click()"
            @pointerenter="isActive = !disabled" @pointerleave="isActive = false">
      <div class="pointer-events-none absolute inset-0 overflow-hidden opacity-75 mask-[radial-gradient(ellipse_at_center,white,transparent)]" aria-hidden="true">
        <FileUploadGrid />
      </div>
      <Motion as="span" class="inspira-upload-icon" :initial="false"
              :animate="reducedMotion !== 'reduce' && isActive ? { y: -3 } : { y: 0 }"
              :transition="{ type: 'spring', stiffness: 285, damping: 21 }">
        <UploadCloud :size="21" aria-hidden="true" />
      </Motion>
      <strong class="relative">{{ title }}</strong>
      <span :id="`${id}-description`" class="relative text-sm text-muted-foreground">
        {{ files.length ? (multiple ? `已选择 ${files.length} 张图片` : files[0]?.name) : description }}
      </span>
    </button>
  </div>
</template>

<!-- Adapted from https://registry.inspira-ui.com/file-upload.json. See LICENSE. -->
<script setup lang="ts">
/** 统一处理本地文件选择与拖放事件。 */
import { UploadCloud } from '@lucide/vue'
import type { Component } from 'vue'

const props = defineProps<{
  id: string
  title: string
  description: string
  accept: string
  icon?: Component
  required?: boolean
  multiple?: boolean
  disabled?: boolean
}>()
const emit = defineEmits<{ invalid: [message: string] }>()
const files = defineModel<File[]>({ required: true })
const isActive = ref(false)

function choose(selected: File[]) {
  if (props.disabled || !selected.length) return
  const allowedExtensions = props.accept.split(',')
  if (
    (!props.multiple && selected.length !== 1) ||
    selected.some(file => !allowedExtensions.some(extension => file.name.toLowerCase().endsWith(extension)))
  ) {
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

function leave(event: DragEvent) {
  if (!(event.currentTarget as HTMLElement).contains(event.relatedTarget as Node | null)) {
    isActive.value = false
  }
}
</script>

<template>
  <div class="inspira-upload" :class="{ 'inspira-upload-active': isActive, 'inspira-upload-disabled': disabled }"
       @dragover.prevent="isActive = !disabled" @dragleave="leave" @drop.prevent="drop">
    <input :id="id" type="file" class="upload-input sr-only" :accept="accept" :multiple="multiple"
           :disabled="disabled" :aria-labelledby="`${id}-label`" :aria-describedby="`${id}-requirement ${id}-description`"
           @change="change">
    <label :for="id" class="upload-label">
      <span class="inspira-upload-icon">
        <component :is="icon ?? UploadCloud" :size="20" aria-hidden="true" />
        <span :id="`${id}-requirement`" class="upload-tag" :class="{ 'upload-tag-required': required }">
          {{ required ? '必选' : '可选' }}
        </span>
      </span>
      <span class="upload-copy">
        <strong :id="`${id}-label`">{{ title }}</strong>
        <span :id="`${id}-description`" class="upload-hint">
          {{ files.length ? (multiple ? `已选择 ${files.length} 张图片` : files[0]?.name) : description }}
        </span>
      </span>
    </label>
  </div>
</template>

<style scoped>
.inspira-upload {
  display: block;
  min-height: 82px;
  padding: 0;
  overflow: visible;
  border-color: color-mix(in srgb, var(--border) 80%, var(--muted-foreground));
  border-radius: 12px;
  background: var(--background);
}

.inspira-upload:not(.inspira-upload-disabled):hover,
.inspira-upload-active {
  border-color: var(--muted-foreground);
  background: var(--muted);
}

.inspira-upload:has(.upload-input:focus-visible) {
  outline: 2px solid var(--primary);
  outline-offset: 2px;
}

.upload-label {
  display: flex;
  min-height: 80px;
  align-items: center;
  justify-content: center;
  gap: 16px;
  padding: 14px 20px;
  cursor: pointer;
  text-align: start;
}

.inspira-upload-disabled {
  opacity: .66;
}

.inspira-upload-disabled .upload-label {
  cursor: default;
}

.inspira-upload-icon {
  flex: none;
  border-radius: 12px;
  color: var(--foreground);
  box-shadow: 0 1px 2px rgb(0 0 0 / .04);
}

.upload-tag {
  position: absolute;
  inset-block-start: -9px;
  inset-inline-end: -13px;
  padding: 2px 6px;
  border-radius: 999px;
  color: var(--foreground);
  background: var(--muted);
  font-size: 10px;
  font-weight: 600;
  line-height: 1.5;
}

.upload-tag-required {
  color: var(--primary-foreground);
  background: var(--primary);
}

.upload-copy {
  inline-size: min(210px, 100%);
  min-width: 0;
  display: grid;
  gap: 2px;
  overflow-wrap: anywhere;
  font-size: 13px;
}

.upload-copy strong { font-weight: 650; }
.upload-hint { color: var(--muted-foreground); font-size: 12px; }
</style>

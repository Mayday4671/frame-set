<script setup lang="ts">
/** 组合业务搜索框的输入、清空与提交交互。 */
import { X } from '@lucide/vue'

defineOptions({ inheritAttrs: false })

const props = defineProps<{ class?: string; inputClass?: string; appearance?: 'field'; hasAppliedQuery?: boolean }>()
const query = defineModel<string>({ default: '' })
const emit = defineEmits<{ clear: [] }>()
const field = useTemplateRef<HTMLInputElement>('field')

function focus() {
  field.value?.focus({ preventScroll: true })
}

function clear() {
  query.value = ''
  emit('clear')
  focus()
}

defineExpose({ focus })
</script>

<template>
  <div class="flex min-w-0 items-center gap-1" :class="[
    props.class,
    appearance === 'field' && 'h-8 rounded-md border border-input bg-background px-2 shadow-xs focus-within:ring-2 focus-within:ring-ring',
  ]">
    <input ref="field" v-bind="$attrs" v-model="query" type="search" class="min-w-0 flex-1"
           :class="[inputClass, appearance === 'field' && 'bg-transparent px-1 text-sm text-foreground outline-none placeholder:text-muted-foreground']">
    <UiButton v-if="query || hasAppliedQuery" type="button" variant="ghost" size="icon" aria-label="清空搜索" title="清空搜索"
              class="size-6 rounded-sm text-muted-foreground focus-visible:ring-inset [&_svg]:size-3.5" @click="clear">
      <X aria-hidden="true" />
    </UiButton>
  </div>
</template>

<style scoped>
input::-webkit-search-cancel-button { display: none; }
</style>

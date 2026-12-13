<script setup lang="ts">
/** 编辑纯提示词条目的正文、语言与来源资料。 */
import type { AdminPrompt } from '~/types/admin'

const prompt = defineModel<AdminPrompt>({ required: true })
defineProps<{ allowBlankOriginal?: boolean; compact?: boolean }>()
const languages = [
  { value: 'zh-CN', label: '简体中文' }, { value: 'zh-TW', label: '繁體中文' }, { value: 'zh', label: '中文' },
  { value: 'en', label: '英语' }, { value: 'ja', label: '日语' }, { value: 'ko', label: '韩语' },
  { value: 'fr', label: '法语' }, { value: 'es', label: '西班牙语' }, { value: 'de', label: '德语' },
  { value: 'ru', label: '俄语' }, { value: 'und', label: '未标注' },
]
const options = computed(() => {
  const current = prompt.value.language
  return current && !languages.some(item => item.value === current)
    ? [...languages, { value: current, label: current }] : languages
})
</script>

<template>
  <div class="admin-stack">
    <div class="admin-field max-w-64">原文语言
      <UiSelect v-model="prompt.language" :options="options" label="原文语言" placeholder="选择语言"
                portal-to=".admin-case-dialog-editor" class="w-full" />
    </div>
    <div class="admin-form-grid">
      <ShadcnLabel class="admin-field grid">原文
        <UiTextarea :model-value="prompt.original" maxlength="65535" :rows="compact ? 5 : 10" :required="!allowBlankOriginal"
                    @update:model-value="prompt.original = $event ?? ''" />
      </ShadcnLabel>
      <ShadcnLabel class="admin-field grid">中文译文
        <UiTextarea v-model="prompt.chinese" maxlength="65535" :rows="compact ? 5 : 10" />
      </ShadcnLabel>
    </div>
  </div>
</template>

<script setup lang="ts">
import type { AdminPrompt } from '~/types/admin'

const prompt = defineModel<AdminPrompt>({ required: true })
</script>

<template>
  <fieldset class="admin-fieldset">
    <legend>提示词</legend>
    <ShadcnLabel class="admin-field grid">原文语言 <UiInput v-model="prompt.language" placeholder="en 或 zh-CN" maxlength="35" required /></ShadcnLabel>
    <ShadcnLabel class="admin-field grid">原文 <UiTextarea :model-value="prompt.original" maxlength="15000" rows="5" required
                                           @update:model-value="prompt.original = $event ?? ''" /></ShadcnLabel>
    <ShadcnLabel class="admin-field grid">中文译文 <UiTextarea v-model="prompt.chinese" maxlength="15000" rows="4" /></ShadcnLabel>
  </fieldset>
</template>

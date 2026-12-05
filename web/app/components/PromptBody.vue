<script setup lang="ts">
import type { PromptPresentation } from '~/utils/promptText'

defineProps<{ presentation: PromptPresentation }>()
</script>

<template>
  <div class="prompt-body">
    <template v-if="presentation.paragraphs.length">
      <p v-for="(paragraph, index) in presentation.paragraphs" :key="index" class="prompt-paragraph">
        <strong v-if="paragraph.heading">{{ paragraph.heading }}</strong>
        <span>{{ paragraph.body }}</span>
      </p>
    </template>
    <p v-else>{{ presentation.text.trim() }}</p>
  </div>
</template>

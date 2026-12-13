<!-- Adapted from https://registry.inspira-ui.com/file-upload.json. See LICENSE. -->
<script setup lang="ts">
/** 为文件拖放区绘制装饰网格。 */
import type { HTMLAttributes } from 'vue'
import { cn } from '@inspira-ui/plugins'

interface FileUploadGridProps {
  class?: HTMLAttributes['class']
}

defineProps<FileUploadGridProps>()

const ROWS = 5
const COLUMNS = 14
</script>

<template>
  <div
    :class="
      cn(
        `flex shrink-0 scale-105 flex-wrap items-center justify-center gap-px bg-gray-100 dark:bg-neutral-900`,
        $props.class,
      )
    "
  >
    <template v-for="row in ROWS" :key="row">
      <template
        v-for="col in COLUMNS"
        :key="`${row}-${col}`"
      >
        <div
          :class="
            cn(
              `flex h-10 w-10 shrink-0 rounded-[2px]`,
              ((row - 1) * COLUMNS + (col - 1)) % 2 === 0
                ? 'bg-gray-50 dark:bg-neutral-950'
                : 'bg-gray-50 shadow-[0px_0px_1px_3px_rgba(255,255,255,1)_inset] dark:bg-neutral-950 dark:shadow-[0px_0px_1px_3px_rgba(0,0,0,1)_inset]',
            )
          "
        />
      </template>
    </template>
  </div>
</template>

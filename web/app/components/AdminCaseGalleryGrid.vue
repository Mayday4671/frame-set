<script setup lang="ts">
import { UploadCloud } from '@lucide/vue'
import { useResizeObserver } from '@vueuse/core'
import type { RouteLocationRaw } from 'vue-router'
import type { AdminCaseSummary } from '~/types/admin'

/**
 * 后台案例/纯提示词卡片画廊视图组件。
 * 支持多选勾选、封面图容错、纯提示词正文摘要展示及悬停/聚焦预取详情。
 */
defineProps<{
  items: AdminCaseSummary[]
  checkedIds: Set<number>
  failedCovers: Set<number>
  disabled: boolean
  caseLink: (id: number, edit?: boolean) => RouteLocationRaw
  coverUrl: (item: AdminCaseSummary) => string
}>()

const emit = defineEmits<{
  toggle: [id: number, checked: boolean | 'indeterminate']
  preload: [id: number]
  coverError: [id: number]
  fitSize: [size: number]
}>()

const gallery = useTemplateRef<HTMLElement>('gallery')
const rowHeight = ref<number>()
const minimumRowHeight = 180

useResizeObserver(gallery, ([entry]) => {
  if (!entry?.contentRect.width) return
  const styles = getComputedStyle(entry.target)
  const columns = styles.gridTemplateColumns.split(' ').length
  const rowGap = Number.parseFloat(styles.rowGap)
  const availableHeight = entry.contentRect.height
  const rows = availableHeight >= 2 * minimumRowHeight + rowGap ? 2 : 1
  const size = Math.min(10, columns * rows)
  const visibleRows = Math.ceil(size / columns)
  rowHeight.value = Math.floor((availableHeight - (visibleRows - 1) * rowGap) / visibleRows)
  emit('fitSize', size)
})
</script>

<template>
  <ul ref="gallery" class="case-gallery" :style="{ gridAutoRows: rowHeight === undefined ? undefined : `${rowHeight}px` }"
      aria-label="案例画廊">
    <li v-for="item in items" :key="item.id">
      <ShadcnCheckbox class="case-gallery-check" :model-value="checkedIds.has(item.id)" :aria-label="`选择 ${item.title}`"
                      :disabled="disabled" @update:model-value="emit('toggle', item.id, $event)" />
      <NuxtLink :to="caseLink(item.id)" class="case-gallery-card" aria-haspopup="dialog"
                :data-selected="checkedIds.has(item.id)"
                @pointerenter="emit('preload', item.id)" @focus="emit('preload', item.id)">
        <div class="case-gallery-cover">
          <p v-if="item.promptOnly" class="line-clamp-5 p-3 text-sm leading-relaxed text-muted-foreground break-words">{{ item.originalPrompt }}</p>
          <img v-else-if="item.mediaPosition !== null && !failedCovers.has(item.id)" :src="coverUrl(item)"
               alt="" loading="lazy" @error="emit('coverError', item.id)">
          <span class="admin-source-chip case-source" :title="item.sourceName">
            <UploadCloud v-if="item.sourceType === 'IMPORTED'" aria-hidden="true" />
            <span>{{ item.sourceName || '—' }}</span>
          </span>
        </div>
        <div class="case-gallery-body">
          <strong :title="item.title">{{ item.title }}</strong>
          <div class="case-gallery-meta">
            <span :title="item.modelName ?? undefined">{{ item.promptOnly ? '纯提示词' : item.modelName || '—' }}</span>
            <AdminCaseStatus :status="item.status" />
          </div>
        </div>
      </NuxtLink>
    </li>
  </ul>
</template>

<style scoped>
.case-gallery {
  display: grid;
  flex: 1;
  min-height: 0;
  grid-template-columns: repeat(auto-fill, minmax(min(144px, 100%), 1fr));
  align-content: start;
  gap: 14px;
  padding: 14px;
  overflow: auto;
  scrollbar-gutter: stable;
}

.case-gallery li {
  display: flex;
  flex-direction: column;
  position: relative;
  min-width: 0;
  min-height: 0;
}

.case-gallery-check {
  position: absolute;
  z-index: 1;
  top: 8px;
  right: 8px;
  width: 22px;
  height: 22px;
  background: var(--card);
}

.case-gallery-card {
  display: flex;
  flex-direction: column;
  min-height: 0;
  overflow: hidden;
  border: 1px solid var(--border);
  border-radius: 11px;
  background: var(--card);
}

.case-gallery-card:hover { background: var(--muted); }
.case-gallery-card[data-selected='true'] { background: var(--selected); }

.case-gallery-card:focus-visible {
  outline-offset: 2px;
}

.case-gallery-cover {
  position: relative;
  aspect-ratio: 4 / 3;
  min-height: 0;
  overflow: hidden;
  background: var(--muted);
}

.case-gallery-cover img {
  display: block;
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.case-source {
  max-width: 100%;
}

.case-source svg {
  flex: none;
  width: 12px;
  height: 12px;
}

.case-source span,
.case-gallery-body strong,
.case-gallery-meta > span:first-child {
  display: block;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.case-gallery-cover .case-source {
  position: absolute;
  top: 8px;
  left: 8px;
  max-width: calc(100% - 46px);
  background: var(--card);
}

.case-gallery-body {
  display: grid;
  flex: none;
  gap: 5px;
  padding: 10px 12px;
}

.case-gallery-body strong {
  font-size: 13px;
  font-weight: 600;
}

.case-gallery-meta {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 5px;
  color: var(--muted-foreground);
  font-size: 11px;
}

@media (min-width: 1250px) {
  .case-gallery {
    grid-template-columns: repeat(5, minmax(0, 1fr));
  }
}
</style>

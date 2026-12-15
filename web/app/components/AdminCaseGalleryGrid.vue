<script setup lang="ts">
/**
 * 后台案例/纯提示词卡片画廊视图组件。
 * 支持多选勾选、封面图容错、纯提示词正文摘要展示及悬停/聚焦预取详情。
 */
import { Ellipsis, ImageOff } from '@lucide/vue'
import type { RouteLocationRaw } from 'vue-router'
import type { CaseListAction } from '~/components/AdminCaseActionDialog.vue'
import type { AdminCaseSummary } from '~/types/admin'

const props = defineProps<{
  promptOnly: boolean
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
  action: [action: CaseListAction, item: AdminCaseSummary]
  fitSize: [size: number]
}>()

const gallery = useTemplateRef<HTMLElement>('gallery')
const moreFor = ref<number>()
const rowHeight = useAdminGalleryFit(gallery, {
  paused: () => !!props.checkedIds.size,
  minHeight: width => props.promptOnly ? 158 : Math.min(270, 65 + width * .59),
  maxRows: props.promptOnly ? 6 : 3,
  onFit: size => emit('fitSize', size),
})

function handleAction(action: CaseListAction, item: AdminCaseSummary) {
  moreFor.value = undefined
  emit('action', action, item)
}
</script>

<template>
  <ul ref="gallery" class="case-gallery" :class="{ 'prompt-gallery': promptOnly }"
      :style="{ '--row-height': rowHeight ? rowHeight + 'px' : undefined }"
      :aria-label="promptOnly ? '纯提示词卡片' : '案例画廊'">
    <li v-for="item in items" :key="item.id" :data-selected="checkedIds.has(item.id)">
      <ShadcnCheckbox class="case-gallery-check" :model-value="checkedIds.has(item.id)" :aria-label="'选择 ' + item.title"
                      :disabled="disabled" @update:model-value="emit('toggle', item.id, $event)" />
      <NuxtLink :to="caseLink(item.id)" class="case-gallery-card" :class="{ 'admin-media-card': promptOnly }"
                aria-haspopup="dialog" :aria-label="'查看 ' + item.title"
                @pointerenter="emit('preload', item.id)" @focus="emit('preload', item.id)">
        <AdminMediaGlow v-if="promptOnly" />
        <div v-else class="case-gallery-cover">
          <AdminMediaGlow />
          <UiImageReveal v-if="item.mediaPosition !== null && !failedCovers.has(item.id)" class="size-full">
            <img :src="coverUrl(item)" @vue:mounted="$event.el?.complete && !$event.el.naturalWidth && emit('coverError', item.id)"
                 alt="" loading="lazy" @error="emit('coverError', item.id)">
          </UiImageReveal>
          <span v-else class="flex items-center gap-2 text-muted-foreground">
            <ImageOff :size="18" aria-hidden="true" /> {{ item.mediaPosition === null ? '暂无封面' : '封面加载失败' }}
          </span>
        </div>
        <div class="case-gallery-heading">
          <strong :title="item.title">{{ item.title }}</strong>
          <AdminCaseStatus :status="item.status" />
        </div>
        <p v-if="promptOnly" class="case-gallery-prompt"><span>{{ item.originalPrompt || '来源未提供提示词' }}</span></p>
        <div class="case-gallery-meta">
          <span v-if="promptOnly" class="case-gallery-category">{{ item.category }}</span>
          <span :title="item.modelName ?? undefined">{{ item.modelName || '未标注' }}</span>
          <template v-if="!promptOnly">
            <i aria-hidden="true" />
            <span :title="item.sourceName">{{ item.sourceName || '—' }}</span>
          </template>
        </div>
      </NuxtLink>
      <ShadcnPopover :open="moreFor === item.id" @update:open="moreFor = $event ? item.id : undefined">
        <ShadcnPopoverTrigger as-child>
          <UiButton unstyled class="gallery-more" type="button" :aria-label="item.title + ' 的更多操作'" :disabled="disabled">
            <Ellipsis :size="18" aria-hidden="true" />
          </UiButton>
        </ShadcnPopoverTrigger>
        <ShadcnPopoverContent align="end" class="grid w-32 gap-1 p-1.5">
          <UiButton :to="caseLink(item.id, true)" variant="ghost" aria-haspopup="dialog" @click="moreFor = undefined">编辑</UiButton>
          <UiButton v-for="action in caseReviewActions(item.status)" :key="action" type="button" variant="ghost"
                    aria-haspopup="dialog" @click="handleAction(action, item)">{{ caseActionLabel(action) }}</UiButton>
          <UiButton type="button" variant="ghost" class="text-destructive" aria-haspopup="dialog" @click="handleAction('delete', item)">删除</UiButton>
        </ShadcnPopoverContent>
      </ShadcnPopover>
    </li>
  </ul>
</template>

<style scoped>
.case-gallery {
  --cols: 1;
  --inset: 12px;
  display: grid;
  flex: 1;
  min-height: 0;
  grid-template-columns: repeat(var(--cols), minmax(0, 1fr));
  grid-auto-rows: var(--row-height, 240px);
  align-content: start;
  gap: var(--case-gap);
  overflow: auto;
  overscroll-behavior: contain;
}

@container case-page (min-width: 465px) { .case-gallery { --cols: 2; } }
@container case-page (min-width: 690px) { .case-gallery { --cols: 3; } }
@container case-page (min-width: 980px) { .case-gallery { --cols: 4; } }
@container case-page (min-width: 1440px) { .case-gallery { --cols: 5; } }
@container case-page (min-width: 1860px) { .case-gallery { --cols: 6; } }

.case-gallery.prompt-gallery {
  --inset: 1em;
  gap: min(1em, var(--case-gap));
  grid-template-columns: repeat(auto-fill, minmax(min(100%, max(17.5em, 12%)), 1fr));
  grid-auto-rows: min(var(--row-height, 180px), 225px);
}

.case-gallery li { position: relative; min-width: 0; min-height: 0; }
.case-gallery :deep(.case-gallery-check) {
  position: absolute;
  z-index: 1;
  top: var(--inset);
  left: var(--inset);
  width: 20px;
  height: 20px;
  border-radius: 5px;
  border-color: color-mix(in srgb, var(--muted-foreground) 45%, transparent);
}

.case-gallery :deep(.case-gallery-check[data-state='unchecked']) { background: var(--card); }
.case-gallery-card {
  position: relative;
  display: flex;
  flex-direction: column;
  height: 100%;
  overflow: hidden;
  border-radius: 12px;
}

.case-gallery-card:focus-visible { outline-offset: -2px; outline: 2px solid var(--ring); }
.case-gallery-cover {
  position: relative;
  display: grid;
  flex: 1;
  place-items: center;
  min-height: 0;
  width: 100%;
  overflow: hidden;
  border-radius: 12px;
  background: var(--muted);
}

.case-gallery-cover img {
  position: absolute;
  inset: 0;
  display: block;
  width: 100%;
  height: 100%;
  object-fit: cover;
  object-position: center 30%;
}

[data-selected='true'] .case-gallery-heading, .case-gallery-card:hover .case-gallery-heading { color: var(--primary); }
.case-gallery-heading, .case-gallery-meta { display: flex; flex: none; align-items: center; gap: .7em; }
.case-gallery-heading { justify-content: space-between; margin-top: .7em; }
.case-gallery-heading strong { font-size: 1.055em; font-weight: 600; }
.case-gallery-heading strong,
.case-gallery-meta span { min-width: 0; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.case-gallery-meta {
  padding-right: 32px;
  min-height: 24px;
  margin-top: .26em;
  color: var(--muted-foreground);
  font-size: .89em;
}

.case-gallery-meta i { flex: none; width: 3px; height: 3px; border-radius: 50%; background: currentColor; }
.gallery-more {
  position: absolute;
  right: 0;
  bottom: 0;
  display: grid;
  place-items: center;
  width: 30px;
  height: 24px;
  color: var(--muted-foreground);
  border-radius: 5px;
}

.gallery-more:hover, .gallery-more[data-state='open'] { color: var(--foreground); background: var(--muted); }
.gallery-more:focus-visible { outline-offset: -2px; }
.prompt-gallery .case-gallery-card {
  padding: calc(var(--inset) * .85) var(--inset);
  gap: .5em;
}

.prompt-gallery :deep(.case-gallery-check) { top: calc(var(--inset) * .85 + 4px); width: 18px; height: 18px; }
.prompt-gallery .case-gallery-heading { padding-left: 26px; margin-top: 0; }
.prompt-gallery .case-gallery-heading strong { font-size: 1em; }
.case-gallery-prompt {
  container: excerpt / size;
  flex: 1;
  min-height: 0;
  overflow: hidden;
  overflow-wrap: anywhere;
  color: var(--muted-foreground);
  font-size: var(--admin-label);
  line-height: 1.55;
}
.case-gallery-prompt span { display: -webkit-box; -webkit-box-orient: vertical; -webkit-line-clamp: 2; overflow: hidden; }
@container excerpt (min-height: 4.65em) { .case-gallery-prompt span { -webkit-line-clamp: 3; } }
@container excerpt (min-height: 6.2em) { .case-gallery-prompt span { -webkit-line-clamp: 4; } }
@container excerpt (min-height: 7.75em) { .case-gallery-prompt span { -webkit-line-clamp: 5; } }
@container excerpt (min-height: 9.3em) { .case-gallery-prompt span { -webkit-line-clamp: 6; } }

.prompt-gallery .case-gallery-meta { margin: 0; }
.case-gallery-category { padding: .18em .65em; border-radius: 6px; background: var(--muted); }
.prompt-gallery .gallery-more { bottom: calc(var(--inset) * .85 + 2px); right: var(--inset); }
</style>

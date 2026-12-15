<script setup lang="ts">
/** 预检卡片与大图共用当前图片位置，移除始终作用于本批次的整组案例。 */
import { ChevronLeft, ChevronRight, ImageOff, Images, Trash2 } from '@lucide/vue'

const props = defineProps<{ sources: string[]; title: string; busy: boolean; duplicate: boolean }>()
const emit = defineEmits<{ remove: [] }>()
const selected = ref(0)
const items = computed(() => props.sources.map(src => ({ key: src, src })))
const active = computed(() => props.sources[selected.value]!)
const failed = ref('')
const open = ref(false)
const ratio = ref(.75)

// 列表内首尾循环，单张加载失败时仍可继续检查组内其他图片。
function step(direction: -1 | 1) {
  if (props.busy || props.sources.length < 2) return
  selected.value = (selected.value + direction + props.sources.length) % props.sources.length
}

// 只在打开时按当前图片确定弹窗宽度，切换横竖图时保持控件位置不变。
function showImage(event: MouseEvent) {
  const image = (event.currentTarget as HTMLButtonElement).querySelector('img')
  ratio.value = image?.naturalHeight ? Math.min(1.6, Math.max(.5, image.naturalWidth / image.naturalHeight)) : .75
  open.value = true
}
</script>

<template>
  <div class="import-images" @keydown.left.prevent="step(-1)" @keydown.right.prevent="step(1)">
    <button type="button" class="import-cover" :disabled="busy" aria-haspopup="dialog"
            :aria-label="'预览 ' + title + '，第 ' + (selected + 1) + ' 张，共 ' + sources.length + ' 张'"
            @click="showImage">
      <span class="import-photo">
        <AdminMediaGlow />
        <UiImageReveal v-if="active && failed !== active" class="size-full">
          <img :key="active" :src="active" :alt="title" loading="lazy" referrerpolicy="no-referrer" @error="failed = active">
        </UiImageReveal>
        <span v-else class="grid h-full content-center justify-items-center gap-2 text-muted-foreground">
          <ImageOff aria-hidden="true" /> 图片加载失败
        </span>
      </span>
      <span class="import-caption">
        <span class="truncate" :title="title">{{ title }}</span>
        <UiBadge v-if="duplicate" variant="warning">重复</UiBadge>
        <span v-else-if="sources.length > 1" class="import-count">
          <Images :size="14" aria-hidden="true" />
          <span class="tabular-nums">{{ selected + 1 }} / {{ sources.length }}</span>
        </span>
      </span>
    </button>
    <div v-if="sources.length > 1" class="import-switch" role="group" aria-label="切换组图">
      <UiButton type="button" variant="ghost" size="icon" class="slide-arrow" aria-label="上一张图片"
                :disabled="busy" @click="step(-1)"><ChevronLeft /></UiButton>
      <UiButton type="button" variant="ghost" size="icon" class="slide-arrow" aria-label="下一张图片"
                :disabled="busy" @click="step(1)"><ChevronRight /></UiButton>
    </div>
    <UiButton v-if="!duplicate" type="button" variant="outline" size="icon"
              class="remove-group absolute top-2 right-2 z-10 size-8 bg-card hover:text-destructive"
              :aria-label="'移除整组 ' + title" title="移除整组" :disabled="busy" @click="emit('remove')">
      <Trash2 aria-hidden="true" />
    </UiButton>
    <UiDialog v-if="open" v-model:open="open" wide :title="title" panel-class="reference-preview-dialog reference-detail-dialog"
              :panel-style="{ '--reference-preview-ratio': String(ratio) }">
      <div class="reference-preview-layout">
        <ReferenceImageViewer :src="active" :alt="title" fill :can-previous="selected > 0"
                              :can-next="selected + 1 < sources.length" @step="selected += $event" />
        <div class="reference-preview-info">
          <div class="reference-preview-content">
            <h3 class="reference-preview-title pr-8">{{ title }}</h3>
            <template v-if="sources.length > 1">
              <span class="text-sm text-muted-foreground">图片 {{ selected + 1 }} / {{ sources.length }}</span>
              <AdminCaseImageTabList class="import-thumbs" :model-value="active" :items="items"
                                     @update:model-value="selected = sources.indexOf($event)" />
            </template>
            <slot />
          </div>
          <div class="reference-preview-actions">
            <UiButton type="button" variant="outline" :class="{ 'col-span-2': duplicate }" @click="open = false">关闭</UiButton>
            <UiButton v-if="!duplicate" type="button" variant="destructive-outline" :disabled="busy"
                      @click="open = false; emit('remove')">
              <Trash2 aria-hidden="true" /> 移除整组
            </UiButton>
          </div>
        </div>
      </div>
    </UiDialog>
  </div>
</template>

<style scoped>
.import-images {
  position: relative;
  isolation: isolate;
  display: grid;
  height: 100%;
  grid-template: minmax(0, 1fr) 24px / minmax(0, 1fr);
  gap: 6px;
}
.import-cover {
  grid-area: 1 / 1 / -1 / -1;
  display: grid;
  grid-template-rows: subgrid;
  grid-template-columns: minmax(0, 1fr);
  width: 100%;
  min-height: 0;
  text-align: left;
  cursor: zoom-in;
}
.import-photo { position: relative; min-height: 0; overflow: hidden; border-radius: 12px; background: var(--muted); }
.import-photo img { position: absolute; inset: 0; width: 100%; height: 100%; object-fit: cover; object-position: center 30%; }
.import-switch {
  grid-area: 1 / 1;
  z-index: 3;
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding-inline: 6px;
  pointer-events: none;
}
.import-switch .slide-arrow {
  width: 30px;
  height: 30px;
  border-radius: 50%;
  background: rgb(0 0 0 / 52%);
  color: white;
  pointer-events: auto;
}
.import-switch .slide-arrow:hover { background: rgb(0 0 0 / 78%); }
.import-caption, .import-count { display: flex; align-items: center; }
.import-caption { justify-content: space-between; gap: 10px; font-size: var(--admin-label); font-weight: 500; }
.import-count { flex: none; gap: 4px; font-size: var(--admin-small); color: var(--muted-foreground); font-variant-numeric: tabular-nums; }
.import-thumbs { min-width: 0; margin: 0; }
/* 触屏保留操作入口，鼠标离开后收起按钮，键盘焦点仍可见。 */
@media (hover: hover) and (pointer: fine) {
  .import-images:not(:hover):not(:has(:focus-visible)) :is(.remove-group, .slide-arrow) {
    opacity: 0;
    pointer-events: none;
  }
}
</style>

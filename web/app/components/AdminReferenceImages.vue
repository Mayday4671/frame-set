<script setup lang="ts">
/** 在详情与编辑器间共用大图、缩略图导航和自适应尺寸。 */
import { ChevronLeft, ChevronRight } from '@lucide/vue'
import { useElementSize, useEventListener } from '@vueuse/core'
import type { ReferenceImage } from '~/types/reference'

const props = defineProps<{ images: ReferenceImage[]; title: string; dialogTitle: string; editing?: boolean; busy?: boolean }>()
const emit = defineEmits<{ close: []; files: [files: File[]] }>()
const dragging = ref(false)

function dragOver(event: DragEvent) {
  if (!props.editing || props.busy || !event.dataTransfer?.types.includes('Files')) return
  event.preventDefault()
  dragging.value = true
}

function drop(event: DragEvent) {
  dragging.value = false
  if (props.editing && !props.busy) emit('files', Array.from(event.dataTransfer?.files ?? []))
}
const active = defineModel<number>({ default: 0 })
const current = computed(() => props.images[active.value])
const views = useTemplateRef<HTMLElement>('views')
const { width: stripWidth } = useElementSize(views)
const { measure, size, ratio, style } = useImagePreviewSize(() => {
  const image = current.value
  return image && { src: image.url || image.thumbnailUrl, width: image.width, height: image.height }
})
// 老素材可能缺少尺寸，切换时沿用上一张的比例，避免先闪成方形。
const previewRatio = computed<number>(previous => size.value ? ratio.value : previous ?? .75)
const previewSources = computed(() => referenceImageSources(current.value))
const panelStyle = computed(() => ({
  ...(props.editing ? style.value : { '--reference-preview-ratio': previewRatio.value }),
  '--strip-height': props.images.length > 1 ? '67px' : '0px',
}))

function imageName(image: ReferenceImage) {
  if (image.view || image.variant !== 'reference') return referenceImageLabel(image)
  return image.alt?.split('·').at(-1)?.trim() || referenceImageLabel(image)
}

function step(direction: -1 | 1) {
  const index = active.value + direction
  if (props.images[index]) active.value = index
}

// 只移动缩略图条，避免切到不同宽高比的图片时滚动右栏或整个弹窗。
watch([active, stripWidth], () => {
  const strip = views.value
  const button = strip?.children[active.value] as HTMLElement | undefined
  if (!strip || !button) return
  const left = button.offsetLeft
  const right = left + button.offsetWidth
  if (left < strip.scrollLeft) strip.scrollLeft = left
  else if (right > strip.scrollLeft + strip.clientWidth) strip.scrollLeft = right - strip.clientWidth
}, { flush: 'post' })

function scrollViews(event: WheelEvent) {
  const strip = views.value
  if (!strip || event.ctrlKey || event.deltaX || !event.deltaY || strip.scrollWidth <= strip.clientWidth) return
  event.preventDefault()
  strip.scrollLeft += event.deltaY * (event.deltaMode === 1 ? 16 : 1)
}

useEventListener('keydown', event => {
  if (event.defaultPrevented || event.altKey || event.ctrlKey || event.metaKey || event.shiftKey) return
  if (event.key !== 'ArrowLeft' && event.key !== 'ArrowRight') return
  const strip = views.value
  const target = event.target
  if (!strip || !(target instanceof Element) || !strip.closest('[role="dialog"]')?.contains(target)) return
  if (props.editing && !strip.parentElement?.contains(target)) return
  event.preventDefault()
  step(event.key === 'ArrowLeft' ? -1 : 1)
  if (strip.contains(target)) (strip.children[active.value] as HTMLElement)?.focus({ preventScroll: true })
})
</script>

<template>
  <UiDialog :open="true" wide :title="dialogTitle" :panel-style="panelStyle"
            :panel-class="editing ? 'admin-media-dialog admin-reference-editor' : 'reference-preview-dialog reference-detail-dialog admin-reference-preview'"
            :close-on-outside="!editing" :close-on-esc="!busy" :show-close="!busy"
            @update:open="value => { if (!value && !busy) emit('close') }">
    <div :class="editing ? 'admin-media-split' : 'reference-preview-layout'">
      <figure class="reference-art" :class="{ 'admin-media-art': editing, 'is-dragging': dragging }"
              @dragover="dragOver" @dragleave.self="dragging = false" @drop.prevent="drop">
        <slot v-if="editing && !current?.url && !current?.thumbnailUrl" name="upload" />
        <ReferencePicture v-else-if="editing || !previewSources[0]" :image="current" :alt="current?.alt || title"
                          :local="editing && current?.url.startsWith('blob:')"
                          class="size-full min-h-0 object-contain" @size="measure">
          暂无可用预览
        </ReferencePicture>
        <ReferenceImageViewer v-else :src="previewSources[0]" :fallback-src="previewSources[1]"
                              :alt="current?.alt || title" fill @size="measure" />

        <div v-if="images.length > 1" class="reference-strip" role="group" aria-label="切换参考图片">
          <UiButton type="button" size="icon" variant="ghost" class="size-8" aria-label="上一张图片"
                    :disabled="active === 0" @click="step(-1)"><ChevronLeft /></UiButton>
          <div ref="views" class="reference-views" @wheel="scrollViews">
            <AdminMediaThumbnail v-for="(image, index) in images" :key="index" :active="index === active"
                                 :aria-label="'图片 ' + (index + 1) + ' ' + imageName(image)"
                                 :title="image.alt || imageName(image)" @click="active = index">
              <ReferencePicture :image="image" :local="editing && image.url.startsWith('blob:')" thumbnail alt="" loading="lazy" class="size-full object-contain" />
            </AdminMediaThumbnail>
          </div>
          <UiButton type="button" size="icon" variant="ghost" class="size-8" aria-label="下一张图片"
                    :disabled="active === images.length - 1" @click="step(1)"><ChevronRight /></UiButton>
        </div>
      </figure>
      <div :class="editing ? 'contents' : 'reference-preview-info'">
        <div :class="editing ? 'admin-media-fields' : 'reference-preview-content'">
          <slot name="heading" />
          <p v-if="current" class="flex items-center gap-2 text-xs text-muted-foreground tabular-nums" :class="{ 'mb-4': editing }" aria-live="polite">
            <span class="truncate" :title="current.alt || imageName(current)">{{ editing && !active ? '封面 · ' : '' }}{{ imageName(current) }}</span>
            <span v-if="images.length > 1" class="shrink-0">{{ active + 1 }} / {{ images.length }}</span>
            <span v-if="size" class="ml-auto shrink-0">{{ size.width }} × {{ size.height }}</span>
          </p>
          <slot />
        </div>
        <div v-if="!editing" class="reference-preview-actions"><slot name="footer" /></div>
      </div>
    </div>
    <template v-if="editing" #footer><slot name="footer" /></template>
  </UiDialog>
</template>

<style scoped>
.reference-art {
  display: grid;
  min-width: 0;
  min-height: 0;
  grid-template-columns: minmax(0, 1fr);
  grid-template-rows: minmax(0, 1fr) var(--strip-height);
}
.reference-art.is-dragging { outline: 2px dashed var(--primary); outline-offset: -6px; }
.reference-art.is-dragging > * { pointer-events: none; }
@media (width > 700px) {
  :global(.wide-dialog.reference-detail-dialog.admin-reference-preview) {
    --reference-preview-height: min(84dvh - var(--strip-height), 590px, 620px - var(--strip-height));
    --reference-info-width: clamp(320px, 29vw, 400px);
    border: 0;
    width: calc(var(--reference-image-width) + var(--reference-info-width));
    height: calc(max(220px, var(--reference-image-width) / var(--reference-preview-ratio)) + var(--strip-height));
  }
  .reference-preview-info { border-inline-start: 0; }
  .reference-preview-actions { min-height: var(--strip-height); }
}
@media (width <= 700px) {
  .reference-preview-layout {
    grid-template-rows: calc(var(--preview-height) + var(--strip-height)) auto;
  }
  .reference-art > .reference-preview-viewer {
    width: min(100%, var(--preview-height) * var(--reference-preview-ratio));
    justify-self: center;
  }
}
@media (width > 850px) {
  :global(.wide-dialog.admin-media-dialog.admin-reference-editor) {
    --media-width: min(var(--media-available), (var(--media-height) - var(--strip-height)) * var(--media-ratio));
  }
}
@media (width <= 850px) {
  .reference-art.admin-media-art {
    width: 100%;
    aspect-ratio: auto;
    grid-template-rows: min(52dvh, 100vw / var(--media-ratio)) var(--strip-height);
  }
}
@media (hover: hover) and (pointer: fine) {
  .reference-preview-layout :deep(.reference-preview-viewer:not(:hover):not(:focus-within) > .reference-preview-toolbar) {
    opacity: 0;
    pointer-events: none;
  }
}
.reference-strip {
  --thumb: 50px;
  --gap: 6px;
  --arrow: 32px;
  display: flex;
  align-items: center;
  justify-content: center;
  gap: var(--gap);
  padding-inline: 8px;
  border-top: 1px solid var(--border);
}
.reference-preview-layout .reference-strip { border-top: 0; }
.reference-strip > button { width: var(--arrow); }
.reference-views {
  position: relative;
  display: flex;
  gap: var(--gap);
  /* 给翻页按钮留出空间后，按整张缩略图的宽度取整。 */
  max-width: max(var(--thumb), round(down, 100% - 2 * var(--arrow) - var(--gap), var(--thumb) + var(--gap)) - var(--gap));
  overflow-x: auto;
  scroll-snap-type: x mandatory;
  scrollbar-width: none;
  overscroll-behavior-x: contain;
}
.reference-views button {
  flex: none;
  scroll-snap-align: start;
  width: var(--thumb);
  height: var(--thumb);
}
</style>

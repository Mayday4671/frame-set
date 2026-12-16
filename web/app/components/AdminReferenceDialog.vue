<script setup lang="ts">
/** 三个参考图库共用一个弹窗，切换右侧详情和表单时保留左侧预览与缩略图位置。 */
import { ChevronLeft, ChevronRight, ImagePlus, Pencil } from '@lucide/vue'
import { useElementSize, useEventListener } from '@vueuse/core'
import AdminReferenceEditor from './AdminReferenceEditor.vue'
import type { ReferenceImage, ReferenceInput, ReferenceItem, ReferenceLibrary } from '~/types/reference'

const props = defineProps<{
  library: ReferenceLibrary
  item?: ReferenceItem
  initialImage: number
  startEditing?: boolean
  busy: boolean
}>()
const emit = defineEmits<{ close: []; save: [body: ReferenceInput | FormData] }>()
const draft = ref<ReferenceInput>()
const active = ref(props.initialImage)
const editor = useTemplateRef<InstanceType<typeof AdminReferenceEditor>>('editor')
const fields = useTemplateRef<HTMLElement>('fields')
const formId = useId()
const locked = computed(() => props.busy || Boolean(editor.value?.reading))
const images = computed(() => draft.value?.images ?? props.item?.images ?? [])
const title = computed(() => draft.value?.title ?? props.item?.title ?? '')
const dialogTitle = computed(() => !props.item ? '新增参考素材' : draft.value ? '编辑参考素材' : '素材详情')
const dragging = ref(false)
let previewIndex = active.value

/** 隔离草稿与列表原件，取消时还原进入编辑前的图片，避免增删图片后下标错位。 */
function beginEdit() {
  previewIndex = active.value
  if (props.item) {
    const { id, published, ...input } = JSON.parse(JSON.stringify(props.item)) as ReferenceItem
    draft.value = input
  } else {
    draft.value = {
      library: props.library,
      externalId: '', title: '', source: { key: '', name: '', url: '' }, sensitive: false, facets: [],
      images: [{ url: '', variant: props.library === 'pose' ? 'mannequin' : 'reference' }],
    }
  }
}

function cancelEdit() {
  if (!props.item || props.startEditing) return emit('close')
  active.value = previewIndex
  draft.value = undefined
  dragging.value = false
}

if (!props.item || props.startEditing) beginEdit()

watch(draft, () => {
  fields.value?.scrollTo(0, 0)
  fields.value?.focus({ preventScroll: true })
}, { flush: 'post' })

function dragOver(event: DragEvent) {
  if (!draft.value || locked.value || !event.dataTransfer?.types.includes('Files')) return
  event.preventDefault()
  dragging.value = true
}

function drop(event: DragEvent) {
  dragging.value = false
  if (!locked.value) void editor.value?.selectFiles(Array.from(event.dataTransfer?.files ?? []))
}

const current = computed(() => images.value[active.value])
const views = useTemplateRef<HTMLElement>('views')
const { width: stripWidth } = useElementSize(views)
const { measure, size, ratio } = useImagePreviewSize(() => {
  const image = current.value
  return image && { src: image.url || image.thumbnailUrl, width: image.width, height: image.height }
})
// 老素材可能缺少尺寸，切换时沿用上一张的比例，避免先闪成方形。
const previewRatio = computed<number>(previous => size.value ? ratio.value : previous ?? .75)
const previewSources = computed(() => referenceImageSources(current.value))
const panelStyle = computed(() => ({
  '--media-ratio': previewRatio.value,
  '--strip-height': images.value.length > 1 ? '67px' : '0px',
}))

function imageName(image: ReferenceImage) {
  if (image.view || image.variant !== 'reference') return referenceImageLabel(image)
  return image.alt?.split('·').at(-1)?.trim() || referenceImageLabel(image)
}

function step(direction: -1 | 1) {
  const index = active.value + direction
  if (images.value[index]) active.value = index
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
  if (draft.value && !strip.parentElement?.contains(target)) return
  event.preventDefault()
  step(event.key === 'ArrowLeft' ? -1 : 1)
  if (strip.contains(target)) (strip.children[active.value] as HTMLElement)?.focus({ preventScroll: true })
})
</script>

<template>
  <UiDialog :open="true" wide :title="dialogTitle" :panel-style="panelStyle" panel-class="admin-media-dialog admin-reference-editor"
            :close-on-outside="!draft" :close-on-esc="!locked" :show-close="!locked"
            @update:open="value => { if (!value && !locked) emit('close') }">
    <div class="admin-media-split">
      <figure class="reference-art admin-media-art" :class="{ 'is-dragging': dragging }"
              @dragover="dragOver" @dragleave.self="dragging = false" @drop.prevent="drop">
        <button v-if="draft && !current?.url && !current?.thumbnailUrl" type="button" class="reference-upload"
                :disabled="locked" @click="editor?.openPicker()">
          <ImagePlus class="size-8 text-primary" aria-hidden="true" />
          <strong class="text-base text-foreground">{{ editor?.reading ? '正在读取图片…' : '点击上传或拖入图片' }}</strong>
          <span>JPG / PNG · 每张最多 6 MiB · 支持多选</span>
        </button>
        <ReferencePicture v-else-if="!previewSources[0] || current?.url.startsWith('blob:')" :image="current" :alt="current?.alt || title"
                          :local="current?.url.startsWith('blob:')"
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
              <ReferencePicture :image="image" :local="image.url.startsWith('blob:')" thumbnail alt="" loading="lazy" class="size-full object-contain" />
            </AdminMediaThumbnail>
          </div>
          <UiButton type="button" size="icon" variant="ghost" class="size-8" aria-label="下一张图片"
                    :disabled="active === images.length - 1" @click="step(1)"><ChevronRight /></UiButton>
        </div>
      </figure>
      <div ref="fields" class="admin-media-fields outline-none" :class="{ 'flex flex-col': draft }" tabindex="-1">
        <p v-if="current" class="mb-2 flex shrink-0 items-center gap-2 text-xs text-muted-foreground tabular-nums" aria-live="polite">
          <span v-if="draft" class="shrink-0 text-foreground">{{ getReferenceLibrary(library).navLabel }}</span>
          <span class="truncate" :title="current.alt || imageName(current)">{{ !active ? '封面 · ' : '' }}{{ imageName(current) }}</span>
          <span v-if="images.length > 1" class="shrink-0">{{ active + 1 }} / {{ images.length }}</span>
          <span v-if="size" class="ml-auto shrink-0">{{ size.width }} × {{ size.height }}</span>
        </p>
        <AdminReferenceEditor v-if="draft" ref="editor" v-model="draft" v-model:active-image="active"
                              :form-id="formId" :editing="Boolean(item)" :busy="busy" @save="emit('save', $event)" />
        <AdminReferenceDetail v-else-if="item" :item="item" />
      </div>
    </div>
    <template #footer>
      <template v-if="draft">
        <UiButton type="button" variant="outline" :disabled="locked" @click="cancelEdit">取消</UiButton>
        <UiButton type="submit" :form="formId" :disabled="locked">{{ busy ? '正在保存…' : '保存素材' }}</UiButton>
      </template>
      <UiButton v-else type="button" class="w-full" :disabled="locked" @click="beginEdit">
        <Pencil aria-hidden="true" /> 编辑素材
      </UiButton>
    </template>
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
.reference-upload {
  display: grid;
  place-content: center;
  justify-items: center;
  gap: 10px;
  cursor: pointer;
  color: var(--muted-foreground);
  background: var(--muted);
  font-size: 13px;
}
.reference-upload:is(:hover, :focus-visible) { background: var(--selected); }
@media (width > 850px) {
  :global(.wide-dialog.admin-media-dialog.admin-reference-editor) {
    /* 给双列表单留出完整高度，同时限制横图宽度，避免预览撑满屏幕。 */
    --media-inset: 16px;
    --media-sidebar: min(clamp(560px, 31dvw, 660px), 100dvw - 288px);
    --media-height: min(700px, 90dvh);
    --media-width: clamp(240px, (var(--media-height) - var(--strip-height)) * var(--media-ratio), min(560px, var(--media-available)));
  }
}
@media (width > 850px) and (height <= 760px) {
  .admin-media-fields { padding-block: 8px; }
}
@media (width <= 850px) {
  .reference-art.admin-media-art {
    width: 100%;
    aspect-ratio: auto;
    grid-template-rows: min(52dvh, 100vw / var(--media-ratio)) var(--strip-height);
  }
}
@media (hover: hover) and (pointer: fine) {
  .reference-art :deep(.reference-preview-viewer:not(:hover):not(:focus-within) > .reference-preview-toolbar) {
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

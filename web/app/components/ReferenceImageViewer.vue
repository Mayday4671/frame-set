<script setup lang="ts">
/**
 * 参考图高清预览与交互缩放组件。
 * 支持滚轮/双指捏合缩放、按舞台边界限幅拖拽平移，以及铺满/原图自适应布局。
 */
import { ChevronLeft, ChevronRight, Minus, Plus, RotateCcw } from '@lucide/vue'
import { useElementSize } from '@vueuse/core'

const props = defineProps<{ src: string; fallbackSrc?: string | null; alt: string; canPrevious?: boolean; canNext?: boolean; plain?: boolean; fill?: boolean }>()
const emit = defineEmits<{ step: [direction: -1 | 1]; size: [width: number, height: number] }>()
const stage = useTemplateRef<HTMLElement>('stage')
const imageEl = useTemplateRef<HTMLImageElement>('imageEl')
const { width: stageWidth, height: stageHeight } = useElementSize(stage)
const imageSize = ref({ width: 0, height: 0 })
const zoom = ref(1)
const pan = ref({ x: 0, y: 0 })
const dragging = ref(false)
const source = ref(props.src)
const failed = computed(() => !source.value)
const pointers = new Map<number, { x: number; y: number }>()

const fittedScale = computed(() => {
  const { width, height } = imageSize.value
  if (!width || !height) return 0
  const scale = Math.min(stageWidth.value / width, stageHeight.value / height)
  return props.plain || props.fill ? scale : Math.min(1, scale)
})
const fittedSize = computed(() => ({
  width: imageSize.value.width * fittedScale.value,
  height: imageSize.value.height * fittedScale.value,
}))
const maxZoom = computed(() => {
  if (!fittedScale.value) return 1
  const naturalZoom = Math.min(4, 1 / fittedScale.value)
  return props.fill ? Math.max(3, naturalZoom) : Math.max(1, naturalZoom)
})
const panLimits = computed(() => ({
  x: Math.max(0, (fittedSize.value.width * zoom.value - stageWidth.value) / 2),
  y: Math.max(0, (fittedSize.value.height * zoom.value - stageHeight.value) / 2),
}))
const canPan = computed(() => panLimits.value.x > 1 || panLimits.value.y > 1)

/** 在可平移边界范围内更新画面偏移坐标 */
function moveTo(x: number, y: number) {
  const limits = panLimits.value
  pan.value = { x: Math.max(-limits.x, Math.min(limits.x, x)), y: Math.max(-limits.y, Math.min(limits.y, y)) }
}

/** 按指定锚点缩放画面（钳制在 1x ~ maxZoom 之间）并保持锚点相对位置稳定 */
function scaleTo(value: number, anchor?: { x: number; y: number }) {
  const next = Math.min(maxZoom.value, Math.max(1, Math.round(value * 100) / 100))
  const ratio = next / zoom.value
  const rect = stage.value?.getBoundingClientRect()
  const x = anchor && rect ? anchor.x - rect.left - rect.width / 2 : 0
  const y = anchor && rect ? anchor.y - rect.top - rect.height / 2 : 0
  zoom.value = next
  moveTo(x + (pan.value.x - x) * ratio, y + (pan.value.y - y) * ratio)
}

/** 复位缩放比例和平移偏移量到适应窗口状态 */
function resetView() {
  zoom.value = 1
  pan.value = { x: 0, y: 0 }
}

watch(() => props.src, () => {
  source.value = props.src
  imageSize.value = { width: 0, height: 0 }
  resetView()
  emit('size', 0, 0)
})
watch([stageWidth, stageHeight, fittedScale], () => {
  if (zoom.value > maxZoom.value) scaleTo(maxZoom.value)
  else moveTo(pan.value.x, pan.value.y)
})

/** 图片加载完成时记录原始像素宽高并上报给父组件 */
function readSize(event: Event) {
  const image = event.currentTarget as HTMLImageElement
  imageSize.value = { width: image.naturalWidth, height: image.naturalHeight }
  emit('size', image.naturalWidth, image.naturalHeight)
}

/** 兜底同步已从浏览器缓存加载完毕的图片尺寸（避免缓存命中时错过 load 事件） */
function syncLoadedImage() {
  const image = imageEl.value
  if (image?.complete && !image.naturalWidth) loadFallback(image)
  if (image?.complete && image.naturalWidth > 0 && image.naturalHeight > 0 && !imageSize.value.width) {
    imageSize.value = { width: image.naturalWidth, height: image.naturalHeight }
    emit('size', image.naturalWidth, image.naturalHeight)
  }
}

function loadFallback(image: HTMLImageElement) {
  if (image.getAttribute('src') !== source.value) return
  source.value = source.value === props.src && props.fallbackSrc !== props.src ? props.fallbackSrc || '' : ''
}

onMounted(syncLoadedImage)
watch(() => props.src, () => { nextTick(syncLoadedImage) })

/** 响应鼠标滚轮以光标位置为锚点缩放图片 */
function wheel(event: WheelEvent) {
  if (!event.deltaY || failed.value) return
  scaleTo(zoom.value * (event.deltaY < 0 ? 1.12 : 1 / 1.12), { x: event.clientX, y: event.clientY })
}

/** 计算当前触控/指针集合的中心点与双指间距 */
function gesture() {
  const [first, second] = pointers.values()
  if (!first) return
  return second ? {
    x: (first.x + second.x) / 2,
    y: (first.y + second.y) / 2,
    distance: Math.hypot(second.x - first.x, second.y - first.y),
  } : { ...first, distance: 0 }
}

/** 开始单指/鼠标拖拽或双指缩放手势并捕获指针事件 */
function pointerDown(event: PointerEvent) {
  if (event.button !== 0 || failed.value || pointers.size === 2 || (event.pointerType === 'mouse' && !canPan.value)) return
  stage.value?.setPointerCapture(event.pointerId)
  pointers.set(event.pointerId, { x: event.clientX, y: event.clientY })
  dragging.value = true
}

/** 根据指针位移和双指距离变化实时更新平移与缩放状态 */
function pointerMove(event: PointerEvent) {
  if (!pointers.has(event.pointerId)) return
  const before = gesture()!
  pointers.set(event.pointerId, { x: event.clientX, y: event.clientY })
  const after = gesture()!
  moveTo(pan.value.x + after.x - before.x, pan.value.y + after.y - before.y)
  if (before.distance && after.distance) scaleTo(zoom.value * after.distance / before.distance, after)
}

/** 释放结束或被取消的指针状态 */
function pointerEnd(event: PointerEvent) {
  pointers.delete(event.pointerId)
  dragging.value = pointers.size > 0
}
</script>

<template>
  <section class="reference-preview-viewer" :class="{ 'plain-image-viewer': plain, 'fill-image-viewer': fill }" aria-label="图片预览">
    <div ref="stage" class="reference-preview-stage" :data-pannable="canPan" :data-dragging="dragging"
         @wheel.prevent="wheel" @pointerdown="pointerDown" @pointermove="pointerMove"
         @pointerup="pointerEnd" @pointercancel="pointerEnd" @lostpointercapture="pointerEnd">
      <img v-if="source" :key="source" ref="imageEl" :src="source" :alt="alt" draggable="false" referrerpolicy="no-referrer"
           :style="{ width: `${fittedSize.width}px`, height: `${fittedSize.height}px`, transform: `translate(${pan.x}px, ${pan.y}px) scale(${zoom})` }"
           @load="readSize" @error="loadFallback($event.currentTarget as HTMLImageElement)">
      <div v-else class="grid justify-items-center gap-3 text-sm text-muted-foreground" role="status" @pointerdown.stop>
        图片加载失败
        <UiButton type="button" size="sm" variant="outline" @click="source = src">重新加载图片</UiButton>
      </div>
    </div>
    <UiButton v-if="!plain && (canPrevious || canNext)" type="button" variant="outline" size="icon"
              class="absolute left-2 top-1/2 size-8 -translate-y-1/2 rounded-full bg-card shadow-sm"
              :disabled="!canPrevious" aria-label="上一张图片" @click="emit('step', -1)"><ChevronLeft aria-hidden="true" /></UiButton>
    <UiButton v-if="!plain && (canPrevious || canNext)" type="button" variant="outline" size="icon"
              class="absolute right-2 top-1/2 size-8 -translate-y-1/2 rounded-full bg-card shadow-sm"
              :disabled="!canNext" aria-label="下一张图片" @click="emit('step', 1)"><ChevronRight aria-hidden="true" /></UiButton>

    <div v-if="!plain && !failed" class="reference-preview-toolbar">
      <p class="text-xs text-muted-foreground">
        <span class="reference-preview-hint-wide">滚轮或双指缩放，拖动查看</span>
        <span class="reference-preview-hint-short">缩放 · 拖动</span>
      </p>
      <div class="flex shrink-0 items-center gap-1 border-s border-border ps-2" role="group" aria-label="缩放图片">
        <UiButton type="button" variant="ghost" size="icon" class="size-7"
                  :disabled="zoom === 1" aria-label="缩小图片" @click="scaleTo(zoom / 1.25)"><Minus aria-hidden="true" /></UiButton>
        <output class="w-9 text-center text-xs tabular-nums" aria-label="缩放比例">{{ Math.round(zoom * 100) }}%</output>
        <UiButton type="button" variant="ghost" size="icon" class="size-7"
                  :disabled="zoom >= maxZoom" aria-label="放大图片" @click="scaleTo(zoom * 1.25)"><Plus aria-hidden="true" /></UiButton>
        <UiButton type="button" variant="ghost" size="sm" class="reference-preview-fit h-7 gap-1 px-2"
                  aria-label="适应窗口" @click="resetView">
          <RotateCcw aria-hidden="true" /><span class="reference-preview-hint-wide">适应窗口</span>
        </UiButton>
      </div>
    </div>
  </section>
</template>

<style scoped>
.reference-preview-viewer {
  position: relative;
  min-width: 0;
  min-height: 0;
  container-type: inline-size;
  background: color-mix(in srgb, var(--muted) 45%, var(--card));
}
.reference-preview-stage {
  position: absolute;
  inset: 10px;
  display: grid;
  place-items: center;
  overflow: hidden;
  border-radius: 6px;
  touch-action: none;
  user-select: none;
}
.reference-preview-stage[data-pannable='true'] { cursor: grab; }
.reference-preview-stage[data-pannable='true'][data-dragging='true'] { cursor: grabbing; }
.reference-preview-stage img {
  position: absolute;
  top: 50%;
  left: 50%;
  max-width: none;
  translate: -50% -50%;
  pointer-events: none;
}
.plain-image-viewer {
  width: 100%;
  aspect-ratio: var(--detail-image-ratio);
  border-radius: 10px;
  background: transparent;
}
.plain-image-viewer .reference-preview-stage,
.fill-image-viewer .reference-preview-stage { inset: 0; border-radius: inherit; }
.reference-preview-toolbar {
  position: absolute;
  inset: auto 0 12px;
  display: flex;
  align-items: center;
  gap: 9px;
  width: max-content;
  max-width: calc(100% - 16px);
  margin-inline: auto;
  border-radius: 8px;
  background: color-mix(in srgb, var(--card) 82%, transparent);
  padding: 3px 5px 3px 10px;
  box-shadow: 0 2px 10px rgb(20 20 40 / .12);
  backdrop-filter: blur(10px);
  white-space: nowrap;
}
.reference-preview-hint-short { display: none; }
@container (max-width: 405px) {
  .reference-preview-hint-wide { display: none; }
  .reference-preview-hint-short { display: inline; }
  .reference-preview-fit { width: 28px; padding-inline: 0; }
}
</style>

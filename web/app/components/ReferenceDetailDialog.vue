<script setup lang="ts">
import { Bookmark, Check, Copy, Download, ExternalLink, Link2, Plus } from '@lucide/vue'
import { useEventListener } from '@vueuse/core'
import { useToastManager } from 'reka-ui'
import type { ReferenceImage, ReferenceItem } from '~/types/reference'

/**
 * 参考素材灯箱详情弹窗组件。
 * 支持多视角/白模线稿切换、键盘左右翻页、收藏、一键加入角色合成台、复制链接与本地下载。
 */
const props = defineProps<{ item: ReferenceItem; start: number; canPrevious: boolean; canNext: boolean }>()
const emit = defineEmits<{ close: []; step: [direction: -1 | 1] }>()
const content = useTemplateRef<HTMLElement>('content')
const imageIndex = ref(props.start)
const current = computed(() => props.item.images[imageIndex.value] ?? props.item.images[0]!)
const isPose = computed(() => props.item.library === 'pose')
const isCostume = computed(() => props.item.library === 'costume')
const { add, slots } = useReferenceRecipe()
const { isFavorited, ready: favReady, busy: favBusy, problem: favProblem, toggleReference } = useReferenceFavorites()
const { add: notify } = useToastManager()
const pixelSize = ref({ width: 0, height: 0 })
const openingImage = ref(current.value)
const openingRatio = ref(openingImage.value.width && openingImage.value.height ? openingImage.value.width / openingImage.value.height : undefined)
const downloading = ref(false)
let downloadRequest: AbortController | undefined

watch(() => [props.item.id, props.start], () => {
  imageIndex.value = props.start
  const next = props.item.images[props.start] ?? props.item.images[0]!
  openingImage.value = next
  pixelSize.value = { width: 0, height: 0 }
  openingRatio.value = next.width && next.height ? next.width / next.height : undefined
})
onBeforeUnmount(() => downloadRequest?.abort())

const facet = (group: string) => props.item.facets.find(value => value.group === group)?.label
const code = computed(() => isPose.value && props.item.source.key === 'ai-pose-gallery'
  ? props.item.externalId.match(/(?:^|_)(P\d+)$/)?.[1] ?? props.item.externalId : props.item.externalId)
const fileName = computed(() => /\/([^/?#]+)(?:[?#]|$)/.exec(current.value.url)?.[1] ?? props.item.externalId)
const format = computed(() => fileName.value.match(/\.([a-z\d]{2,5})$/i)?.[1]?.toUpperCase())
const angle = computed(() => current.value.view ? referenceViewNames[current.value.view] : '')
const variantOptions = computed(() => [...new Set(props.item.images.map(image => image.variant))]
  .map(value => ({ value, label: value === 'mannequin' ? '白模' : referenceVariantNames[value] })))
const views = computed(() => isPose.value ? props.item.images.filter(image => image.variant === current.value.variant) : props.item.images)
const viewIndex = computed(() => views.value.indexOf(current.value))
const canPrevious = computed(() => isPose.value ? viewIndex.value > 0 : props.canPrevious)
const canNext = computed(() => isPose.value ? viewIndex.value < views.value.length - 1 : props.canNext)
const size = computed(() => {
  const width = pixelSize.value.width || current.value.width
  const height = pixelSize.value.height || current.value.height
  return width && height ? `${width} × ${height}${format.value ? ' ' + format.value : ''}` : format.value
})
const facts = computed(() => [
  ...(isPose.value ? [
    { label: '所属体系', value: facet('body') },
    { label: '动作分类', value: facet('action') },
    { label: '当前模式', value: referenceVariantNames[current.value.variant] },
  ] : isCostume.value ? [] : [{ label: '发型款式', value: facet('hairstyle') }]),
  { label: '原图尺寸', value: size.value },
  { label: '授权协议', value: props.item.license },
  { label: '作者', value: props.item.author },
].filter(fact => fact.value))
const garmentTags = computed(() => props.item.facets.filter(facet => facet.group === 'garment' || facet.group === 'color'))
const picked = computed(() => slots.value[props.item.library]?.id === props.item.id
  && slots.value[props.item.library]?.imageUrl === current.value.url)
const favorited = computed(() => isFavorited(props.item.id))

/** 切换当前参考素材（附带当前视角图 URL）的收藏状态 */
async function toggleFavorite() {
  const result = await toggleReference(props.item, current.value.url)
  if (result === 'added') notify({ status: 'success', title: '已加入收藏' })
  else if (result === 'removed') notify({ status: 'default', title: '已取消收藏' })
  else notify({ status: 'error', title: favProblem.value || '收藏操作失败，请重试' })
}

/** 切换到指定视角参考图 */
function selectImage(image: ReferenceImage) {
  imageIndex.value = props.item.images.indexOf(image)
}

/** 接收预览器回传的自然像素尺寸，并初始化首图宽高比 */
function setImageSize(width: number, height: number) {
  pixelSize.value = { width, height }
  if (!openingRatio.value && current.value === openingImage.value && width && height) openingRatio.value = width / height
}

/** 切换动作库的图像模式（如白模 / 骨架 / 线稿），优先保留当前视角角度 */
function setVariant(variant: string) {
  const options = props.item.images.filter(image => image.variant === variant)
  const next = options.find(image => image.view === current.value.view) ?? options[0]
  if (next) selectImage(next)
}

/** 翻到上一张或下一张（动作库切同模式多视角，其余图库通知父列表切卡片） */
function step(direction: -1 | 1) {
  if (direction < 0 ? !canPrevious.value : !canNext.value) return
  if (isPose.value) {
    const next = views.value[viewIndex.value + direction]
    if (next) selectImage(next)
  } else emit('step', direction)
}

useEventListener('keydown', (event) => {
  if (event.defaultPrevented || event.altKey || event.ctrlKey || event.metaKey || event.shiftKey) return
  const target = event.target
  if (!(target instanceof Element) || !content.value?.closest('[role="dialog"]')?.contains(target)
    || target.closest('[role="group"], input, textarea, select, [contenteditable]')) return
  if (event.key !== 'ArrowLeft' && event.key !== 'ArrowRight') return
  event.preventDefault()
  step(event.key === 'ArrowLeft' ? -1 : 1)
})

/** 复制指定文本（如提示词或图片直链）到剪贴板 */
async function copy(value: string) {
  try {
    await navigator.clipboard.writeText(value)
    notify({ status: 'success', title: '已复制' })
  } catch {
    notify({ status: 'error', title: '复制失败，请手动选择文字' })
  }
}

/** 将当前参考素材及选中视角图填入角色合成台对应槽位 */
function pick() {
  if (picked.value) return
  add(props.item, current.value.url)
  notify({ status: 'success', title: '已加入合成台' })
}

/** 经同源代理拉取当前参考图 Blob 并触发浏览器下载（超时 20 秒） */
async function download() {
  if (downloading.value) return
  const src = current.value.url
  const name = fileName.value
  const controller = new AbortController()
  downloadRequest = controller
  downloading.value = true
  try {
    const blob = await referenceImageBlob(src, AbortSignal.any([controller.signal, AbortSignal.timeout(20_000)]))
    const url = URL.createObjectURL(blob)
    const link = document.createElement('a')
    link.href = url
    link.download = name
    link.click()
    setTimeout(() => URL.revokeObjectURL(url), 1000)
  } catch {
    if (!controller.signal.aborted) notify({ status: 'error', title: '下载失败，可尝试在新窗口打开原图' })
  } finally {
    downloading.value = false
    downloadRequest = undefined
  }
}
</script>

<template>
  <UiDialog :open="true" :title="item.title" wide panel-class="reference-preview-dialog"
            :panel-style="{ '--reference-preview-ratio': openingRatio }"
            overlay-class="bg-foreground/20 dark:bg-black/55" @update:open="value => { if (!value) emit('close') }">
    <div ref="content" class="reference-preview-layout">
      <ReferenceImageViewer :src="current.url" :alt="current.alt || item.title"
                            :can-previous="canPrevious" :can-next="canNext"
                            @step="step" @size="setImageSize" />
      <div class="reference-preview-info">
        <div class="reference-preview-content">
          <div class="reference-preview-badges">
            <UiBadge v-if="isPose" class="rounded-full bg-zinc-900 text-white dark:bg-zinc-700">{{ code }}</UiBadge>
            <UiBadge v-if="angle" variant="outline" class="rounded-full">{{ angle }}</UiBadge>
            <UiBadge v-if="isCostume && facet('category')" class="rounded-full">{{ facet('category') }}</UiBadge>
            <template v-if="item.library === 'portrait'">
              <UiBadge v-if="facet('type')" class="rounded-full">{{ facet('type') }}</UiBadge>
              <UiBadge v-if="facet('hair-length')" class="rounded-full">{{ facet('hair-length') }}</UiBadge>
              <UiBadge v-if="item.popularityRank" variant="outline" class="rounded-full">热门 #{{ item.popularityRank }}</UiBadge>
            </template>
            <UiSegmentedControl v-if="isPose && variantOptions.length > 1" :model-value="current.variant"
                                :options="variantOptions" label="预览图像类型" class="reference-preview-mode" @update:model-value="setVariant" />
          </div>

          <h3 class="reference-preview-title">{{ item.title }}</h3>
          <div class="flex min-w-0 items-center gap-1 rounded-md bg-muted pl-2.5">
            <code class="flex-1 truncate text-xs" :title="isPose ? fileName : code">{{ isPose ? fileName.replace(/\.[^.]+$/, '') : code }}</code>
            <UiButton type="button" variant="ghost" size="icon" class="size-8" aria-label="复制图片编号"
                      @click="copy(isPose ? fileName.replace(/\.[^.]+$/, '') : code)"><Copy aria-hidden="true" /></UiButton>
          </div>

          <div v-if="views.length > 1" class="grid gap-2">
            <p class="text-xs text-muted-foreground">{{ isPose ? '切换视角（← / →）' : '其他参考图' }}</p>
            <div class="reference-preview-angles" role="group" :aria-label="isPose ? '切换视角' : '选择参考图'">
              <UiButton v-for="(image, index) in views" :key="image.url + '-' + index" type="button" variant="ghost"
                        class="aria-pressed:bg-accent aria-pressed:text-primary"
                        :aria-pressed="image === current" :aria-label="referenceImageLabel(image)"
                        @click="selectImage(image)">
                <img :src="image.thumbnailUrl || image.url" alt="" loading="lazy" referrerpolicy="no-referrer">
                <span>{{ image.view ? referenceViewNames[image.view] : index + 1 }}</span>
              </UiButton>
            </div>
          </div>

          <div v-if="isCostume && garmentTags.length" class="grid gap-2">
            <h4 class="text-xs font-semibold">单品与颜色</h4>
            <div class="flex flex-wrap gap-1.5">
              <UiBadge v-for="tag in garmentTags" :key="tag.group + ':' + tag.key" variant="outline" class="rounded-full">{{ tag.label }}</UiBadge>
            </div>
          </div>

          <dl class="reference-preview-facts">
            <template v-for="fact in facts" :key="fact.label"><dt>{{ fact.label }}</dt><dd>{{ fact.value }}</dd></template>
            <dt>来源</dt>
            <dd class="flex items-center gap-1">
              <a :href="item.source.url" target="_blank" rel="noopener noreferrer">{{ item.source.name }} ↗</a>
              <UiButton type="button" variant="ghost" size="icon" class="size-6" aria-label="复制原图链接" @click="copy(current.url)">
                <Link2 aria-hidden="true" />
              </UiButton>
            </dd>
          </dl>
          <p v-if="item.description && item.description !== item.title && item.description !== item.prompt"
             class="text-sm leading-relaxed text-muted-foreground">{{ item.description }}</p>
          <div v-if="item.prompt" class="reference-preview-prompt">
            <div class="flex items-center justify-between gap-2">
              <h4 class="text-xs font-semibold">提示词</h4>
              <UiButton type="button" variant="ghost" size="sm" @click="copy(item.prompt)"><Copy aria-hidden="true" /> 复制</UiButton>
            </div>
            <p>{{ item.prompt }}</p>
          </div>
        </div>

        <div class="reference-preview-actions">
          <UiButton type="button" :variant="picked ? 'secondary' : 'default'" :aria-pressed="picked" @click="pick">
            <Check v-if="picked" aria-hidden="true" /><Plus v-else aria-hidden="true" />
            {{ picked ? '已加入配方' : '加入配方' }}
          </UiButton>
          <UiButton type="button" :variant="favorited ? 'secondary' : 'outline'" :disabled="!favReady || favBusy"
                    :aria-pressed="favorited" @click="toggleFavorite">
            <Bookmark :fill="favorited ? 'currentColor' : 'none'" aria-hidden="true" />
            {{ favorited ? '已收藏' : '收藏素材' }}
          </UiButton>
          <UiButton type="button" variant="outline" size="sm" :disabled="downloading" @click="download">
            <Download aria-hidden="true" /> {{ downloading ? '下载中…' : '下载原图' }}
          </UiButton>
          <UiButton :to="current.url" external variant="outline" size="sm" target="_blank" rel="noopener noreferrer">
            <ExternalLink aria-hidden="true" /> 新窗口原图
          </UiButton>
        </div>
      </div>
    </div>
  </UiDialog>
</template>

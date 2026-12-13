<script setup lang="ts">
/** 按原图与缩略图的优先级回退，换图时可保留上一张直至解码完成。 */
import { Image as ImageIcon } from '@lucide/vue'
import type { ReferenceImage } from '~/types/reference'

defineOptions({ inheritAttrs: false })
const props = defineProps<{
  image?: Pick<ReferenceImage, 'url' | 'thumbnailUrl'>
  thumbnail?: boolean
  buffered?: boolean
  local?: boolean
  alt: string
}>()
const emit = defineEmits<{ size: [width: number, height: number] }>()
const sources = computed(() => {
  const url = props.image?.url
  if (props.local) return url && /^(?:data:image\/(png|jpeg|webp);base64,|blob:)/i.test(url) ? [url] : []
  return referenceImageSources(props.image, props.thumbnail)
})
const attempt = ref(0)
const picture = useTemplateRef<HTMLImageElement>('picture')
const target = computed(() => sources.value[attempt.value])
const visible = ref<string>()
const pending = computed(() => props.buffered && visible.value && target.value && visible.value !== target.value)
const displayed = computed(() => pending.value ? visible.value : target.value)
watch([() => props.image?.url, () => props.image?.thumbnailUrl, () => props.thumbnail, () => props.local], () => {
  attempt.value = 0
})
watch(target, src => { if (!src) visible.value = undefined })

function checkPicture() {
  const image = picture.value
  if (!image?.complete || image.getAttribute('src') !== displayed.value) return
  if (!image.naturalWidth || !image.naturalHeight) {
    if (!pending.value) attempt.value++
    visible.value = undefined
    return
  }
  if (props.buffered) visible.value = displayed.value
  emit('size', image.naturalWidth, image.naturalHeight)
}

// 合成台换图时继续显示已解码的上一张，只有当前请求能接替它。
async function prepare(event: Event) {
  const image = event.currentTarget as HTMLImageElement
  const src = image.getAttribute('src')
  if (!src || src !== target.value || !image.isConnected) return
  if (event.type === 'error') {
    attempt.value++
    return
  }
  try { await image.decode() } catch { /* 浏览器可能不支持显式解码，使用已加载的图片 */ }
  if (image.isConnected && target.value === src) visible.value = src
}

// 服务端输出的图片可能在水合前就已加载完成或失败。
onMounted(checkPicture)
</script>

<template>
  <img v-if="displayed" ref="picture" :key="displayed" v-bind="$attrs" :src="displayed" :alt="pending ? '' : alt"
       :class="{ 'pointer-events-none': pending }"
       referrerpolicy="no-referrer" @load="checkPicture" @error="checkPicture">
  <span v-else :class="$attrs.class" class="picture-unavailable grid place-content-center justify-items-center gap-2 text-muted-foreground" title="图片暂不可用">
    <ImageIcon class="size-5" aria-hidden="true" />
    <slot />
  </span>
  <img v-if="pending" :key="target" :src="target" alt="" aria-hidden="true" referrerpolicy="no-referrer"
       class="pointer-events-none absolute inset-0 opacity-0" @load="prepare" @error="prepare">
</template>

<script setup lang="ts">
/** 为合成结果提供图片下载操作。 */
import { Download, ExternalLink, LoaderCircle } from '@lucide/vue'
import { useToastManager } from 'reka-ui'
import type { GeneratedRoleImage } from '~/utils/imageApi'

const props = defineProps<{ image: GeneratedRoleImage }>()
const { add: notify } = useToastManager()
const busy = ref(false)

async function download() {
  if (busy.value) return
  const image = props.image
  try {
    const link = document.createElement('a')
    if (image.download) {
      link.href = image.src
      link.download = image.download
    } else {
      // 跨域原图不能直接用 download 属性，先读取原文件，保留格式和分辨率。
      busy.value = true
      const response = await fetch(image.src, {
        credentials: 'omit', referrerPolicy: 'no-referrer', signal: AbortSignal.timeout(30_000),
      })
      if (!response.ok) throw new Error()
      const blob = await response.blob()
      if (!blob.size || !/^image\/(png|jpeg|webp|avif|gif)$/.test(blob.type)) throw new Error()
      const temporaryUrl = URL.createObjectURL(blob)
      window.setTimeout(() => URL.revokeObjectURL(temporaryUrl), 30_000)
      link.href = temporaryUrl
      link.download = '帧集-角色图.' + (blob.type === 'image/jpeg' ? 'jpg' : blob.type.slice(6))
    }
    link.click()
  } catch {
    notify({ status: 'error', title: '无法直接下载', description: '请点击下载旁的「打开原图」，在新页面右键或长按图片保存。' })
  } finally {
    busy.value = false
  }
}
</script>

<template>
  <div class="flex min-w-max items-center gap-1">
    <UiButton type="button" size="sm" class="h-8 min-w-max flex-1 gap-1 px-2" :disabled="busy" :aria-busy="busy" @click="download">
      <LoaderCircle v-if="busy" class="size-3.5 animate-spin" aria-hidden="true" />
      <Download v-else class="size-3.5" aria-hidden="true" />
      下载
    </UiButton>
    <UiButton v-if="!image.download" :to="image.src" external target="_blank" rel="noopener noreferrer"
              variant="outline" size="icon" class="size-8" aria-label="打开原图" title="打开原图">
      <ExternalLink class="size-3.5" aria-hidden="true" />
    </UiButton>
  </div>
</template>

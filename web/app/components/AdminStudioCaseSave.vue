<script setup lang="ts">
import { Save } from '@lucide/vue'
import { useObjectUrl } from '@vueuse/core'
import { useToastManager } from 'reka-ui'
import type { AdminOption } from '~/types/admin'
import type { StudioGeneratedImage } from '~/types/studio'

/**
 * 后台 AI 角色合成台成图「保存到案例库」弹窗。
 * 默认勾选保存后立即发布，并自动携带优化后的提示词、同步触发 Google 云盘上传队列。
 */
const props = defineProps<{ entry: StudioGeneratedImage; optimizingPrompt: boolean }>()
const { mutate } = useAdminAuth()
const { add: notify } = useToastManager()
const { data: categories, refresh: refreshCategories, error: categoryError } = useAdminRead<AdminOption[]>('/api/admin/categories')
const categoryOptions = computed(() => (categories.value ?? []).map(({ key, name }) => ({ value: key, label: name })))
const saved = useState<Record<string, number>>('admin-studio-saved-cases', () => ({}))
const caseId = computed(() => saved.value[props.entry.requestId])
const open = ref(false)
const busy = ref(false)
const publish = ref(true)
const target = shallowRef<StudioGeneratedImage>()
const title = ref('')
const category = ref('')
const casePrompt = ref('')
const imageFile = shallowRef<File>()
const fileUrl = useObjectUrl(computed(() => imageFile.value ?? target.value?.file))
const previewSrc = computed(() => fileUrl.value || target.value?.src)
const preview = useImagePreviewSize(() => ({ src: previewSrc.value, ...target.value?.size }))
const needsFile = ref(false)
const errorMessage = ref('')
const formId = useId()
const maxGeneratedImageBytes = 48 * 1024 * 1024
let request: AbortController | undefined

function setDefaultCategory() {
  const options = categoryOptions.value
  if (options.some(option => option.value === category.value)) return
  category.value = options.find(option => option.value === 'portrait')?.value ?? options[0]?.value ?? ''
}

watch(categoryOptions, () => { if (open.value) setDefaultCategory() })
onBeforeUnmount(() => request?.abort())

function start() {
  publish.value = true
  target.value = props.entry
  casePrompt.value = props.entry.optimizedPrompt ?? props.entry.prompt
  title.value = `AI 角色合成 · ${props.entry.createdAt}`
  setDefaultCategory()
  errorMessage.value = ''
  needsFile.value = false
  imageFile.value = undefined
  open.value = true
}

function close(value: boolean) {
  if (!busy.value) open.value = value
}

function chooseFile(event: Event) {
  imageFile.value = (event.target as HTMLInputElement).files?.[0]
  errorMessage.value = ''
}

async function readResult(entry: StudioGeneratedImage, signal: AbortSignal) {
  if (imageFile.value) return imageFile.value
  if (entry.file) return entry.file
  try {
    if (isLocalImageDataUrl(entry.src)) return await referenceImageBlob(entry.src, signal, maxGeneratedImageBytes)
    const response = await fetch(entry.src, { signal, credentials: 'omit' })
    if (!response.ok) throw new Error()
    return await response.blob()
  } catch {
    signal.throwIfAborted()
    needsFile.value = true
    throw new Error('无法读取服务商的原图。可下载原图后在这里选择本地文件。')
  }
}

function encodeImage(canvas: HTMLCanvasElement, mime: string, quality?: number): Promise<Blob> {
  return new Promise((resolve, reject) => {
    canvas.toBlob(blob => blob ? resolve(blob) : reject(new Error('无法转换图片格式。')), mime, quality)
  })
}

async function prepareImage(blob: Blob) {
  if (!['image/png', 'image/jpeg', 'image/webp'].includes(blob.type)) throw new Error('请选择 PNG、JPG 或 WebP 图片。')
  const bitmap = await createImageBitmap(blob, { imageOrientation: 'none' })
    .catch(() => { throw new Error('无法读取图片尺寸。') })
  try {
    const limit = 6 * 1024 * 1024
    const { width, height } = bitmap
    const scale = Math.min(1, 8192 / Math.max(width, height), Math.sqrt(24_000_000 / (width * height)))
    if (scale === 1 && blob.type !== 'image/webp' && blob.size <= limit) return { blob, width, height }

    const canvas = document.createElement('canvas')
    const context = canvas.getContext('2d')
    if (!context) throw new Error('浏览器无法转换这张图片。')
    for (const factor of [scale, scale * .75, scale * .5]) {
      canvas.width = Math.max(1, Math.floor(width * factor))
      canvas.height = Math.max(1, Math.floor(height * factor))
      context.drawImage(bitmap, 0, 0, canvas.width, canvas.height)
      if (factor === scale && blob.type !== 'image/jpeg') {
        const png = await encodeImage(canvas, 'image/png')
        if (png.size <= limit) return { blob: png, width: canvas.width, height: canvas.height }
      }
      context.globalCompositeOperation = 'destination-over'
      context.fillStyle = '#fff'
      context.fillRect(0, 0, canvas.width, canvas.height)
      for (const quality of [.9, .82, .72]) {
        const jpeg = await encodeImage(canvas, 'image/jpeg', quality)
        if (jpeg.size <= limit) return { blob: jpeg, width: canvas.width, height: canvas.height }
      }
    }
    throw new Error('图片转换后仍超过 6 MiB，请压缩后重试。')
  } finally {
    bitmap.close()
  }
}

async function save() {
  const entry = target.value
  const name = title.value.trim()
  const chosenCategory = category.value
  const prompt = casePrompt.value.trim()
  if (busy.value || !entry || !name || !chosenCategory || !prompt) return
  busy.value = true
  errorMessage.value = ''
  const controller = new AbortController()
  request = controller
  try {
    if (new TextEncoder().encode(prompt).length > 65_535) throw new Error('提示词超过案例库的存储上限。')
    const signal = AbortSignal.any([controller.signal, AbortSignal.timeout(30_000)])
    const image = await prepareImage(await readResult(entry, signal))
    signal.throwIfAborted()
    const modelName = (entry.model || entry.providerLabel).slice(0, 100)
    const modelKey = modelName.toLowerCase().replace(/[^a-z0-9]+/g, '-').slice(0, 80).replace(/^-|-$/g, '') || 'ai-studio'
    const extension = image.blob.type === 'image/png' ? 'png' : 'jpg'
    const file = `role-image.${extension}`
    const language = /\p{Script=Han}/u.test(prompt) ? 'zh-CN' : /[a-z]/i.test(prompt) ? 'en' : 'und'
    const manifest = {
      version: 1,
      source: { key: 'ai-studio', name: referenceStudioLink.label },
      cases: [{
        externalId: entry.requestId,
        title: name,
        sourceUrl: new URL(referenceStudioLink.to, window.location.origin).href,
        category: chosenCategory,
        model: { key: modelKey, name: modelName },
        rights: {}, tags: [],
        prompt: { original: prompt, language },
        images: [{ file, alt: name, width: image.width, height: image.height }],
      }],
    }
    const form = new FormData()
    form.append('manifest', new Blob([JSON.stringify(manifest)], { type: 'application/json' }), 'manifest.json')
    form.append('images', image.blob, file)
    const created = await mutate<{ id: number; status: string; driveSync?: string }>(
      `/api/admin/cases?syncWallpaper=true&publish=${publish.value}`, 'POST', form)
    saved.value = { ...saved.value, [entry.requestId]: created.id }
    open.value = false
    const driveNotice = created.driveSync === 'pending' ? '壁纸正在后台同步到 Google 云盘。'
      : created.driveSync === 'synced' ? '壁纸已同步到 Google 云盘。'
        : created.driveSync === 'failed' ? '云盘同步失败，可在全局配置重试。'
          : created.driveSync === 'not_connected' ? '可在全局配置连接 Google 云盘。' : undefined
    const notice = created.status === 'PUBLISHED' ? '案例已发布'
      : created.status === 'DRAFT' ? '已保存到案例草稿' : '案例已保存，请在案例库查看状态'
    notify({ status: 'success', title: notice, description: driveNotice })
    void refreshNuxtData('admin-shell-counts')
  } catch (error) {
    if (!controller.signal.aborted) {
      const message = adminRequestStatus(error) === undefined && error instanceof Error ? error.message : '案例保存失败，请重试。'
      errorMessage.value = adminErrorMessage(error, message)
    }
  } finally {
    request = undefined
    busy.value = false
  }
}
</script>

<template>
  <UiButton v-if="caseId" :to="`/admin/cases/${caseId}`" size="sm" variant="outline">查看案例</UiButton>
  <UiButton v-else type="button" size="sm" class="order-last bg-foreground text-background hover:bg-foreground/90" :disabled="optimizingPrompt || !entry.prompt" aria-haspopup="dialog" @click="start">
    <Save aria-hidden="true" /> 保存到案例库
  </UiButton>

  <UiDialog :open="open" wide title="保存到案例库" description="将成图和提示词保存到案例库，发布后前台可见。"
            panel-class="admin-studio-save-dialog admin-media-dialog" :panel-style="preview.style.value"
            :show-close="!busy" :close-on-outside="false" :close-on-esc="!busy" @update:open="close">
    <div v-if="target" class="admin-media-split">
      <div class="admin-media-art">
        <ReferenceImageViewer v-if="previewSrc" :src="previewSrc" alt="本次生成的角色图" plain @size="preview.measure" />
      </div>
      <form :id="formId" class="admin-media-fields flex flex-col gap-4" @submit.prevent="save">
        <div class="flex flex-wrap items-center gap-2 text-sm text-muted-foreground">
          <strong class="mr-auto text-foreground">{{ target.model || target.providerLabel }}</strong>
          <span v-if="preview.size.value">{{ preview.size.value.width }} × {{ preview.size.value.height }}</span>
          <span>{{ target.createdAt }}</span>
        </div>
        <ShadcnLabel class="grid gap-1.5">案例标题
          <UiInput v-model="title" maxlength="180" required :disabled="busy" />
        </ShadcnLabel>
        <div class="grid gap-1.5 text-sm">分类
          <UiSelect v-model="category" label="分类" :options="categoryOptions" placeholder="选择分类"
                    portal-to=".admin-studio-save-dialog" class="w-full" :disabled="busy" />
          <UiButton v-if="categoryError" type="button" size="sm" variant="outline" @click="refreshCategories()">重新加载分类</UiButton>
        </div>
        <ShadcnLabel class="flex min-h-40 flex-1 flex-col items-stretch gap-1.5">案例提示词
          <UiTextarea v-model="casePrompt" class="flex-1 leading-relaxed" rows="5" required :disabled="busy" />
        </ShadcnLabel>
        <ShadcnLabel v-if="needsFile" class="grid gap-1.5">选择下载的原图
          <UiInput type="file" accept="image/png,image/jpeg,image/webp" :disabled="busy" required @change="chooseFile" />
        </ShadcnLabel>
        <div class="admin-check">
          <ShadcnCheckbox :id="formId + '-publish'" :model-value="publish" :disabled="busy" @update:model-value="publish = $event === true" />
          <ShadcnLabel :for="formId + '-publish'">保存后立即发布</ShadcnLabel>
        </div>
        <p class="text-sm text-muted-foreground">如已连接 Google 云盘，保存后会同步壁纸。</p>
        <p v-if="errorMessage" role="alert" class="text-sm text-destructive">{{ errorMessage }}</p>
      </form>
    </div>
    <template #footer>
      <UiButton type="button" variant="outline" :disabled="busy" @click="close(false)">取消</UiButton>
      <UiButton type="submit" :form="formId" :disabled="busy || !title.trim() || !category || !casePrompt.trim() || (needsFile && !imageFile)">
        {{ busy ? '正在保存…' : publish ? '保存并发布' : '保存草稿' }}
      </UiButton>
    </template>
  </UiDialog>
</template>

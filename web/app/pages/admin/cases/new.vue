<script setup lang="ts">
import { Link2, Plus, Upload } from '@lucide/vue'
import { TabsContent, TabsRoot, useToastManager } from 'reka-ui'
import type { AdminCaseImageSource } from '~/composables/useAdminCaseImageSize'
import type { AdminCaseFields, AdminOption, AdminPrompt } from '~/types/admin'

/**
 * 后台手动新增案例与纯提示词弹窗页（/admin/cases/new 与 /admin/prompts/new 共用）。
 * 支持 X/Twitter 帖子链接一键解析预填、本地图片或远程 HTTPS 直链校验及逐图独立提示词录入。
 */
definePageMeta({
  layout: 'admin',
  middleware: ['admin-auth', (route) => {
    if (route.path === '/admin/cases/new' && route.query.kind === 'prompt') {
      return navigateTo({ path: '/admin/prompts/new', query: { ...route.query, kind: undefined } }, { replace: true })
    }
  }],
  key: route => route.path,
})
const emit = defineEmits<{ caseUpdated: [] }>()

/** 新增案例时的单张图片输入项状态 */
interface ImageInput extends AdminCaseImageSource {
  /** 前端临时序号（用于标签页 key） */
  id: number
  /** 选择的本地图片文件（与远程 URL 二选一） */
  file: File | null
  /** 本地图片的 Blob 预览地址 */
  thumbnail: string | null
  /** 图片替代文本 */
  alt: string
  /** 图片独立提示词（为空时继承主提示词） */
  prompt: AdminPrompt | null
}

/** 后端解析 X/Twitter 帖子链接返回的预填数据结构 */
interface XPostPreview {
  /** 建议标题 */
  title: string
  /** 作者名称或句柄 */
  author: string
  /** 规范化后的原始帖子链接 */
  sourceUrl: string
  /** 提取出的提示词正文 */
  prompt: string
  /** 识别出的正文语言代码 */
  language: string
  /** 是否命中了显式提示词标记 */
  promptMarked: boolean
  /** 帖子附带的远程图片直链列表 */
  images: string[]
}

const xDefaultTagKeys = ['gpt-image2-5', 'gpt-image']
const route = useRoute()
const promptModule = computed(() => route.path.startsWith('/admin/prompts/'))
const listQuery = computed(() => ({ ...route.query, kind: undefined }))
const { mutate } = useAdminAuth()
const request = useRequestFetch()
const { add: notify } = useToastManager()
const { read: readImageLink, reset: resetImageLink } = useAdminCaseImageSize()
const editor = useTemplateRef('editor')
const formId = useId()
const open = ref(true)
const dialogReady = ref(false)
onMounted(() => { dialogReady.value = true })
const busy = ref(false)
const postLink = ref('')
const readingPost = ref(false)
const promptOnly = ref(promptModule.value)
const editorTitle = computed(() => promptOnly.value ? '新增纯提示词' : '新增案例')
useSeoMeta({ title: () => editorTitle.value, robots: 'noindex' })
const sourceKey = ref('manual')
const manualSource = { key: 'manual', name: '手动录入' }
const { data: categories, error: categoryError, refresh: retryCategories } = useAdminRead<AdminOption[]>('/api/admin/categories')
const { data: sources, refresh: refreshSources } = useAdminRead<AdminOption[]>('/api/admin/case-sources')
const categoryOptions = computed(() => (categories.value ?? []).map(item => ({ value: item.key, label: item.name })))
const sourceOptions = computed(() => {
  const items = sources.value ?? []
  return (items.some(item => item.key === manualSource.key) ? items : [manualSource, ...items])
    .map(item => ({ value: item.key, label: item.name }))
})
const xSource = computed(() => sourceOptions.value.find(option => option.value === 'x' || option.value === 'twitter'))
const values = reactive<AdminCaseFields>({
  title: '', author: '', sourceUrl: '', category: '', model: { key: '', name: '' },
  rights: { license: '', evidenceUrl: '' }, prompt: { original: '', language: 'zh-CN', chinese: null }, tags: [],
})
let nextImageId = 1
let requestId: string | undefined
let suggestedTitle: string | undefined
/** 创建一条空白图片表单项 */
function blankImage(): ImageInput {
  return { id: nextImageId++, file: null, thumbnail: null, url: '', width: '', height: '', alt: '', prompt: null, reading: false, error: '' }
}
const images = reactive([blankImage()])
const activeImageTab = ref('1')
const imageTabs = computed(() => images.map(image => ({ key: String(image.id), src: previewUrl(image) })))
const readingImage = computed(() => !promptOnly.value && images.some(image => image.reading))

/** 调用后端解析 X/Twitter 帖子链接，并将标题、作者、提示词、默认标签与图片预填到当前表单 */
async function prefillFromPost() {
  const link = postLink.value.trim()
  if (!link || readingPost.value || busy.value) return
  readingPost.value = true
  try {
    const [post, tags] = await Promise.all([
      request<XPostPreview>('/api/admin/cases/x-post-preview', { query: { url: link }, retry: 0 }),
      request<AdminOption[]>('/api/admin/case-tags', { query: { q: 'GPT Image' }, retry: 0 }).catch(() => []),
    ])
    if (!open.value) return
    await Promise.allSettled([
      !xSource.value ? refreshSources() : undefined,
      !values.category && !categoryOptions.value.length ? retryCategories() : undefined,
    ])
    if (!open.value) return
    // Keep a draft's text and images together with its original attribution.
    const existingLink = values.sourceUrl.trim()
    if (existingLink && existingLink !== post.sourceUrl && existingLink !== link) {
      notify({
        status: 'error',
        title: '无法覆盖现有来源',
        description: '这份表单已有其他来源链接。请清空该链接，或在新的表单中抓取此帖子。',
        duration: 5000,
      })
      return
    }
    const source = xSource.value
    if (source) sourceKey.value = source.value
    values.sourceUrl = post.sourceUrl
    if (!values.title.trim() || values.title === suggestedTitle) {
      values.title = post.title
      suggestedTitle = post.title
    }
    if (!values.author.trim()) values.author = post.author
    if (!values.prompt.original.trim() && post.prompt) {
      values.prompt.original = post.prompt
      values.prompt.language = post.language
    }
    if (!values.category) {
      values.category = suggestXPostCategory(categoryOptions.value, post.title, post.prompt)
    }
    for (const key of xDefaultTagKeys) {
      const tag = tags.find(option => option.key === key)
      if (tag && values.tags.length < 16 && !values.tags.some(option => option.key === key)) values.tags.push(tag)
    }

    if (post.prompt && !post.images.length && !images.some(image => image.file || image.url.trim())) {
      promptOnly.value = true
    }
    const added = promptOnly.value ? 0 : fillPostImages(post.images)
    const summary: string[] = []
    if (added) summary.push(`已添加 ${added} 张图片。`)
    else if (promptOnly.value) summary.push('已按纯提示词录入。')
    else if (!post.images.length) summary.push('帖子没有可导入的照片，可在「图片」中手动添加。')
    if (!post.prompt) summary.push('帖子没有正文，请补充提示词。')
    else if (!post.promptMarked) summary.push('请确认帖子正文是否适合作为提示词。')
    if (!source) summary.push('字典中没有启用的 X 来源，请核对来源。')
    if (!values.category && !categoryOptions.value.length) summary.push('分类暂时无法加载，请重试。')
    notify({
      status: 'success',
      title: '已填充帖子资料',
      description: summary.join('') || undefined,
      duration: 5000,
    })
  } catch (error) {
    const status = adminRequestStatus(error)
    const message = status === 404 ? '这条帖子暂时无法公开读取，请检查链接。'
      : status === 429 ? '抓取请求过多，请稍后再试。'
      : adminErrorMessage(error, '暂时无法读取 X 帖子，请稍后重试。')
    notify({ status: 'error', title: '抓取失败', description: message, duration: 5500 })
  } finally {
    readingPost.value = false
  }
}

/** 将抓取到的帖子图片直链填充到空闲图片槽位（最多 8 张）并异步探测宽高 */
function fillPostImages(urls: string[]) {
  let added = 0
  for (const url of urls) {
    if (images.some(image => image.url.trim() === url)) continue
    let image = images.find(item => !item.file && !item.url.trim() && !item.alt.trim() && !item.prompt && !item.reading)
    if (!image) {
      if (images.length >= 8) break
      images.push(blankImage())
      image = images.at(-1)!
    }
    image.url = url
    void readImageLink(image)
    added++
  }
  return added
}

/** 计算图片标签缩略图预览地址（优先本地 Blob，其次已验宽高的远程直链） */
function previewUrl(image: ImageInput) {
  return image.thumbnail ?? (image.width && image.height ? image.url.trim() : null)
}

/** 修改远程图片链接时重置已解析尺寸，避免沿用旧图宽高 */
function updateImageLink(image: ImageInput, value: string) {
  if (value.trim() !== image.url.trim()) resetImageLink(image)
  image.url = value
}

/** 追加一张空白图片项并切换焦点至新标签 */
function addImage() {
  const image = blankImage()
  images.push(image)
  activeImageTab.value = String(image.id)
}

/** 移除指定位置的图片项，同时释放其本地 Blob 预览地址 */
function removeImage(index: number) {
  const [removed] = images.splice(index, 1)
  if (removed) releaseThumbnail(removed)
  activeImageTab.value = String(images[Math.min(index, images.length - 1)]?.id ?? 1)
}

/** 释放单张图片持有的 Blob Object URL */
function releaseThumbnail(image: ImageInput) {
  if (image.thumbnail) URL.revokeObjectURL(image.thumbnail)
  image.thumbnail = null
}

onBeforeUnmount(() => images.forEach(releaseThumbnail))

/** 触发对应隐藏文件选择框以选取本地图片 */
function chooseLocalImage(id: number) {
  const input = document.getElementById(`${formId}-image-${id}`)
  if (input instanceof HTMLInputElement) input.click()
}

/** 读取并校验本地选择的 JPG/PNG 图片（限 6 MiB、单边 <= 8192px、总像素 <= 2400 万） */
async function selectFile(image: ImageInput, event: Event) {
  const input = event.target as HTMLInputElement
  const file = input.files?.[0]
  input.value = ''
  if (!file || image.reading || busy.value) return
  image.error = ''
  if (!['image/jpeg', 'image/png'].includes(file.type) || file.size > 6 * 1024 * 1024) {
    image.error = '请选择不超过 6 MiB 的 JPG 或 PNG。'
    return
  }
  image.reading = true
  try {
    const bitmap = await createImageBitmap(file, { imageOrientation: 'none' })
    const { width, height } = bitmap
    bitmap.close()
    if (width > 8192 || height > 8192 || width * height > 24_000_000) {
      image.error = '图片长边最多 8192 像素，总像素最多 2400 万。'
      return
    }
    releaseThumbnail(image)
    image.file = file
    image.thumbnail = URL.createObjectURL(file)
    image.width = String(width)
    image.height = String(height)
  } catch {
    image.error = '无法读取图片，请重新选择。'
  } finally {
    image.reading = false
  }
}

/** 清除已选本地文件，如仍填有远程链接则回退探测远程图片尺寸 */
function clearFile(image: ImageInput) {
  releaseThumbnail(image)
  image.file = null
  resetImageLink(image)
  if (image.url.trim()) void readImageLink(image)
}

/** 关闭新增弹窗并返回对应列表页 */
function close(value: boolean) {
  if (value || busy.value) return
  open.value = false
  return navigateTo({ path: promptModule.value ? '/admin/prompts' : '/admin/cases', query: listQuery.value }, { replace: true })
}

/** 校验必填项与图片尺寸，打包 manifest.json 与本地文件并提交新建草稿 */
async function save() {
  if (busy.value || readingPost.value || readingImage.value) return
  if (!values.category) {
    notify({ status: 'error', title: '请完善必填项', description: '请选择分类。', duration: 4500 })
    return
  }
  const source = sourceOptions.value.find(option => option.value === sourceKey.value)
  if (!source) {
    notify({ status: 'error', title: '请完善必填项', description: '请选择来源。', duration: 4500 })
    return
  }

  busy.value = true
  try {
    const selectedImages = promptOnly.value ? [] : images
    const checked = await Promise.all(selectedImages.map(image => image.file !== null || readImageLink(image)))
    const failed = checked.findIndex(result => !result)
    if (failed >= 0) {
      activeImageTab.value = String(images[failed]!.id)
      editor.value?.showImages()
      notify({ status: 'error', title: '图片校验未通过', description: `请检查第 ${failed + 1} 张图片的链接或尺寸。`, duration: 5000 })
      return
    }
    requestId ??= crypto.randomUUID()
    const form = new FormData()
    const pictures = selectedImages.map((image, index) => {
      const { file } = image
      const location = file
        ? { file: `image-${index + 1}.${file.type === 'image/png' ? 'png' : 'jpg'}` }
        : { url: image.url.trim() }
      if (file && 'file' in location) form.append('images', file, location.file)
      return {
        ...location,
        width: Number(image.width), height: Number(image.height),
        alt: image.alt.trim() || values.title.trim(),
        prompt: image.prompt ? { ...image.prompt, chinese: image.prompt.chinese || null } : null,
      }
    })
    const manifest = {
      version: 1,
      source: { key: source.value, name: source.label },
      cases: [{
        ...values,
        externalId: requestId,
        title: values.title.trim(), sourceUrl: values.sourceUrl.trim(), author: values.author.trim() || null,
        model: values.model.key ? values.model : null,
        rights: { license: values.rights.license.trim() || null, evidenceUrl: values.rights.evidenceUrl.trim() || null },
        prompt: { ...values.prompt, chinese: values.prompt.chinese || null },
        images: pictures,
        promptOnly: promptOnly.value,
      }],
    }
    form.append('manifest', new Blob([JSON.stringify(manifest)], { type: 'application/json' }), 'manifest.json')
    const created = await mutate<{ id: number }>('/api/admin/cases', 'POST', form)
    emit('caseUpdated')
    notify({ status: 'success', title: promptOnly.value ? '纯提示词已保存为草稿' : '案例已保存为草稿' })
    await Promise.all([
      navigateTo({ path: `${promptOnly.value ? '/admin/prompts' : '/admin/cases'}/${created.id}`, query: listQuery.value }, { replace: true }),
      refreshNuxtData('admin-shell-counts'),
    ])
  } catch (error) {
    notify({
      status: 'error',
      title: '保存失败',
      description: adminErrorMessage(error, '未能保存案例，请检查填写的内容后重试。'),
      duration: 6000,
    })
  } finally {
    busy.value = false
  }
}
</script>

<template>
  <UiDialog v-if="dialogReady" :open="open" :title="editorTitle" panel-class="admin-case-dialog admin-case-dialog-editor"
            :close-on-outside="false" :close-on-esc="!busy" wide @update:open="close">
    <UiCard as="form" class="mb-3 space-y-2 p-3 sm:px-5" @submit.prevent="prefillFromPost">
      <ShadcnLabel :for="`${formId}-x-post`" class="text-sm font-medium">从 X 帖子填充</ShadcnLabel>
      <div class="flex flex-wrap items-center gap-2">
        <div class="min-w-48 flex-1">
          <UiInput :id="`${formId}-x-post`" v-model="postLink" type="url" class="h-8" placeholder="https://x.com/…/status/…"
                   maxlength="2048" :disabled="readingPost || busy" />
        </div>
        <UiButton type="submit" variant="outline" size="sm" :disabled="!postLink.trim() || readingPost || busy">
          <Link2 aria-hidden="true" /> {{ readingPost ? '正在抓取…' : '抓取并填充' }}
        </UiButton>
      </div>
    </UiCard>
    <AdminCaseEditorForm ref="editor" :form-id="formId" v-model:image="activeImageTab" :title="editorTitle" :prompt-only="promptOnly"
                         :values="values" :categories="categoryOptions" @save="save">
      <template #source>
        <div class="admin-field">来源
          <UiSelect v-model="sourceKey" :options="sourceOptions" label="来源" portal-to=".admin-case-dialog-editor" class="w-full" />
          <UiButton v-if="categoryError" type="button" variant="outline" size="sm" @click="retryCategories()">重新加载分类</UiButton>
        </div>
      </template>
      <template #images>
        <TabsRoot :model-value="activeImageTab" @update:model-value="activeImageTab = String($event)">
          <AdminCaseImageTabList :items="imageTabs">
            <UiButton type="button" variant="outline" size="sm" :disabled="images.length >= 8 || busy" @click="addImage">
              <Plus aria-hidden="true" /> 添加图片
            </UiButton>
          </AdminCaseImageTabList>
          <TabsContent v-for="(image, index) in images" v-show="activeImageTab === String(image.id)"
                       :key="image.id" :value="String(image.id)" :data-case-image="String(image.id)"
                       force-mount class="admin-case-image-panel admin-case-image-panel-create">
            <div class="admin-stack">
              <figure v-if="previewUrl(image)" class="admin-case-image-preview">
                <img :src="previewUrl(image) ?? undefined" :alt="image.alt" referrerpolicy="no-referrer">
              </figure>
              <input :id="formId + '-image-' + image.id" type="file" accept="image/jpeg,image/png" hidden
                     @change="selectFile(image, $event)">
              <div class="admin-actions">
                <UiButton type="button" size="sm" variant="outline" :disabled="image.reading || busy" @click="chooseLocalImage(image.id)">
                  <Upload aria-hidden="true" /> {{ image.file ? '更换本地图片' : '选择本地图片' }}
                </UiButton>
                <UiButton v-if="image.file" type="button" size="sm" variant="ghost" :disabled="image.reading || busy"
                          @click="clearFile(image)">改用链接</UiButton>
                <UiButton v-if="images.length > 1" type="button" variant="destructive-outline" size="sm"
                          :disabled="image.reading || busy" @click="removeImage(index)">移除图片</UiButton>
              </div>
              <p v-if="image.file" class="break-words text-sm text-muted-foreground">{{ image.file.name }}</p>
            </div>
            <div class="admin-stack">
              <template v-if="!image.file">
                <ShadcnLabel class="admin-field grid">图片链接
                  <UiInput :model-value="image.url" type="url" placeholder="https://" maxlength="2048" :disabled="busy" required
                           @update:model-value="updateImageLink(image, $event)" @blur="readImageLink(image)" />
                </ShadcnLabel>
              </template>
              <p v-if="image.error" class="admin-error" role="alert">{{ image.error }}</p>
              <p v-else-if="image.reading" class="text-xs text-muted-foreground" role="status">正在读取图片尺寸…</p>
              <p v-else-if="image.width && image.height" class="text-xs text-muted-foreground">图片尺寸 {{ image.width }} × {{ image.height }} 像素</p>
              <ShadcnLabel class="admin-field grid">图片说明 <UiInput v-model="image.alt" maxlength="180" placeholder="留空时使用作品标题" /></ShadcnLabel>
              <div class="admin-check">
                <ShadcnCheckbox :id="formId + '-prompt-' + image.id" :model-value="Boolean(image.prompt)"
                                @update:model-value="image.prompt = $event === true ? { ...values.prompt } : null" />
                <ShadcnLabel :for="formId + '-prompt-' + image.id">独立提示词</ShadcnLabel>
              </div>
              <AdminPromptFields v-if="image.prompt" v-model="image.prompt" compact />
              <p v-else class="text-xs text-muted-foreground">使用作品提示词</p>
            </div>
          </TabsContent>
        </TabsRoot>
      </template>
    </AdminCaseEditorForm>
    <template #footer>
      <UiButton type="button" variant="outline" :disabled="busy" @click="close(false)">取消</UiButton>
      <UiButton type="submit" :form="formId" :disabled="busy || readingPost || readingImage || !categoryOptions.length">
        {{ busy ? '正在保存…' : '保存草稿' }}
      </UiButton>
    </template>
  </UiDialog>
</template>

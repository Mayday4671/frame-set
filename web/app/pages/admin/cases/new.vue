<script setup lang="ts">
import { Plus, Upload } from '@lucide/vue'
import { TabsContent, TabsRoot, useToastManager } from 'reka-ui'
import type { AdminCaseImageSource } from '~/composables/useAdminCaseImageSize'
import type { AdminCaseFields, AdminOption, AdminPrompt } from '~/types/admin'

definePageMeta({ layout: 'admin', middleware: 'admin-auth' })
useSeoMeta({ title: '新增案例', robots: 'noindex' })
const emit = defineEmits<{ caseUpdated: [] }>()

interface ImageInput extends AdminCaseImageSource {
  id: number
  file: File | null
  thumbnail: string | null
  alt: string
  prompt: AdminPrompt | null
}

const route = useRoute()
const { mutate } = useAdminAuth()
const { add: notify } = useToastManager()
const { read: readImageLink, reset: resetImageLink } = useAdminCaseImageSize()
const editor = useTemplateRef('editor')
const formId = useId()
const open = ref(true)
const dialogReady = ref(false)
onMounted(() => { dialogReady.value = true })
const busy = ref(false)
const problem = ref('')
const sourceKey = ref('manual')
const manualSource = { key: 'manual', name: '手动录入' }
const { data: categories, error: categoryError, refresh: retryCategories } = useAdminRead<AdminOption[]>('/api/admin/categories')
const { data: sources } = useAdminRead<AdminOption[]>('/api/admin/case-sources')
const categoryOptions = computed(() => (categories.value ?? []).map(item => ({ value: item.key, label: item.name })))
const sourceOptions = computed(() => {
  const items = sources.value ?? []
  return (items.some(item => item.key === manualSource.key) ? items : [manualSource, ...items])
    .map(item => ({ value: item.key, label: item.name }))
})
const values = reactive<AdminCaseFields>({
  title: '', author: '', sourceUrl: '', category: '', model: { key: '', name: '' },
  rights: { license: '', evidenceUrl: '' }, prompt: { original: '', language: 'zh-CN', chinese: null }, tags: [],
})
let nextImageId = 1
let requestId: string | undefined
function blankImage(): ImageInput {
  return { id: nextImageId++, file: null, thumbnail: null, url: '', width: '', height: '', alt: '', prompt: null, reading: false, error: '' }
}
const images = reactive([blankImage()])
const activeImageTab = ref('1')
const imageTabs = computed(() => images.map(image => ({ key: String(image.id), src: previewUrl(image) })))
const readingImage = computed(() => images.some(image => image.reading))

function previewUrl(image: ImageInput) {
  return image.thumbnail ?? (image.width && image.height ? image.url.trim() : null)
}

function updateImageLink(image: ImageInput, value: string) {
  if (value.trim() !== image.url.trim()) resetImageLink(image)
  image.url = value
}

function addImage() {
  const image = blankImage()
  images.push(image)
  activeImageTab.value = String(image.id)
}

function removeImage(index: number) {
  const [removed] = images.splice(index, 1)
  if (removed) releaseThumbnail(removed)
  activeImageTab.value = String(images[Math.min(index, images.length - 1)]?.id ?? 1)
}

function releaseThumbnail(image: ImageInput) {
  if (image.thumbnail) URL.revokeObjectURL(image.thumbnail)
  image.thumbnail = null
}

onBeforeUnmount(() => images.forEach(releaseThumbnail))

function chooseLocalImage(id: number) {
  const input = document.getElementById(`${formId}-image-${id}`)
  if (input instanceof HTMLInputElement) input.click()
}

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

function clearFile(image: ImageInput) {
  releaseThumbnail(image)
  image.file = null
  resetImageLink(image)
  if (image.url.trim()) void readImageLink(image)
}

function close(value: boolean) {
  if (value || busy.value) return
  open.value = false
  return navigateTo({ path: '/admin/cases', query: route.query }, { replace: true })
}

async function save() {
  if (busy.value || readingImage.value) return
  problem.value = ''
  if (!values.category) {
    problem.value = '请选择分类。'
    return
  }
  const source = sourceOptions.value.find(option => option.value === sourceKey.value)
  if (!source) {
    problem.value = '请选择来源。'
    return
  }

  busy.value = true
  try {
    const checked = await Promise.all(images.map(image => image.file !== null || readImageLink(image)))
    const failed = checked.findIndex(result => !result)
    if (failed >= 0) {
      activeImageTab.value = String(images[failed]!.id)
      editor.value?.showImages()
      return
    }
    requestId ??= crypto.randomUUID()
    const form = new FormData()
    const pictures = images.map((image, index) => {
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
      }],
    }
    form.append('manifest', new Blob([JSON.stringify(manifest)], { type: 'application/json' }), 'manifest.json')
    const created = await mutate<{ id: number }>('/api/admin/cases', 'POST', form)
    emit('caseUpdated')
    notify({ status: 'success', title: '案例已保存为草稿' })
    await Promise.all([
      navigateTo({ path: `/admin/cases/${created.id}`, query: route.query }, { replace: true }),
      refreshNuxtData('admin-shell-counts'),
    ])
  } catch (error) {
    problem.value = adminErrorMessage(error, '未能保存案例，请检查填写的内容后重试。')
  } finally {
    busy.value = false
  }
}
</script>

<template>
  <UiDialog v-if="dialogReady" :open="open" title="新增案例" panel-class="admin-case-dialog admin-case-dialog-editor"
            :close-on-outside="false" :close-on-esc="!busy" wide @update:open="close">
    <AdminCaseEditorForm ref="editor" :form-id="formId" v-model:image="activeImageTab" title="新增案例"
                         :values="values" :categories="categoryOptions" :problem="problem" @save="save">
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
      <UiButton type="submit" :form="formId" :disabled="busy || readingImage || !categoryOptions.length">
        {{ busy ? '正在保存…' : '保存草稿' }}
      </UiButton>
    </template>
  </UiDialog>
</template>

<script setup lang="ts">
import { ArrowLeft, ArrowRight, ClipboardCheck, Eye, Pencil, Trash2 } from '@lucide/vue'
import { TabsContent, TabsRoot, useToastManager } from 'reka-ui'
import type { AdminCaseImageSource } from '~/composables/useAdminCaseImageSize'
import type { AdminCaseDeletion, AdminCaseDetail, AdminCaseFields, AdminOption, AdminPrompt, CaseReviewAction } from '~/types/admin'

/**
 * 后台案例/纯提示词详情、编辑与审核流转弹窗页（/admin/cases/:id 与 /admin/prompts/:id 共用）。
 * 支持查看/编辑双模式切换、图片顺序调整与替换、审核记录追踪及状态流转。
 */
interface ImageEdit extends AdminCaseImageSource {
  position: number
  alt: string
  prompt: AdminPrompt | null
}

interface Editor extends AdminCaseFields {
  sourceKey: string
  images: ImageEdit[]
}

definePageMeta({ layout: 'admin', middleware: 'admin-auth', key: route => route.path })
useSeoMeta({ title: '案例资料', robots: 'noindex' })
const emit = defineEmits<{ caseUpdated: [] }>()

const route = useRoute()
const id = Number(route.params.id)
if (!Number.isSafeInteger(id) || id < 1) throw createError({ statusCode: 404, statusMessage: 'Case not found' })
const endpoint = `/api/admin/cases/${id}`
const openEditorOnLoad = ref(route.query.edit === '1')
const { mutate } = useAdminAuth()
const { add: notify } = useToastManager()
const { read: readImageLink, reset: resetImageLink } = useAdminCaseImageSize()
const editor = useTemplateRef('editor')
const dialogOpen = ref(true)
const dialogReady = ref(false)
onMounted(() => { dialogReady.value = true })
const editorId = useId()
const { data, error, refresh } = useAdminRead<AdminCaseDetail>(endpoint)
const section = computed(() => (data.value?.entry.promptOnly ?? route.path.startsWith('/admin/prompts/')) ? '/admin/prompts' : '/admin/cases')
const listRoute = computed(() => ({ path: section.value, query: { ...route.query, edit: undefined } }))
const { data: categories } = useAdminRead<AdminOption[]>('/api/admin/categories', {
  current: () => data.value?.entry.category,
})
const categoryOptions = computed(() => (categories.value ?? []).map(item => ({ value: item.key, label: item.name })))
const { data: sources, error: sourceError, refresh: retrySources } = useAdminRead<AdminOption[]>('/api/admin/case-sources')
const sourceOptions = computed(() => {
  const items = sources.value ?? []
  const entry = data.value?.entry
  const options = items.map(item => ({ value: item.key, label: item.name }))
  if (entry?.sourceDictKey && !items.some(item => item.key === entry.sourceDictKey)) {
    options.unshift({ value: entry.sourceDictKey, label: entry.sourceName })
  }
  return options
})
const draft = ref<Editor>()
const activeImageTab = ref('1')
const busy = ref(false)
const confirmingDelete = ref(false)
const problem = ref('')
const notice = ref('')
const note = ref('')
const imagePosition = ref(1)
const savedImages = computed(() => new Map(data.value?.images.map(image => [image.position, image]) ?? []))
const imageTabs = computed(() => draft.value?.images.map(image => ({
  key: String(image.position), src: previewUrl(image),
})) ?? [])
const requiresRights = computed(() => {
  const entry = data.value?.entry
  return entry?.status === 'PENDING_REVIEW'
    || (entry?.status === 'PUBLISHED' && Boolean(entry.rightsLicense && entry.rightsEvidenceUrl))
})
const currentImage = computed(() => data.value?.images.find(image => image.position === imagePosition.value)
  ?? data.value?.images[0])
const prompt = computed<AdminPrompt | undefined>(() => {
  const entry = data.value?.entry
  if (!entry) return
  const image = currentImage.value
  return {
    original: image?.originalPrompt ?? entry.originalPrompt,
    language: image?.originalLanguage ?? entry.originalLanguage,
    chinese: image?.originalPrompt ? image.chinesePrompt : entry.chinesePrompt,
  }
})

function edit() {
  if (!data.value) return
  const { entry, tags, images } = data.value
  draft.value = {
    title: entry.title,
    author: entry.authorName ?? '',
    sourceKey: entry.sourceDictKey,
    sourceUrl: entry.sourceUrl ?? '',
    category: entry.category,
    model: { key: entry.modelKey ?? '', name: entry.modelName ?? '' },
    rights: { license: entry.rightsLicense ?? '', evidenceUrl: entry.rightsEvidenceUrl ?? '' },
    prompt: { original: entry.originalPrompt, language: entry.originalLanguage, chinese: entry.chinesePrompt },
    tags: tags.map(tag => ({ ...tag })),
    images: images.map(image => ({
      position: image.position, alt: image.alt,
      url: image.remoteUrl ?? '', width: String(image.width), height: String(image.height), reading: false, error: '',
      prompt: image.originalPrompt || image.originalLanguage
        ? { original: image.originalPrompt ?? '', language: image.originalLanguage ?? '', chinese: image.chinesePrompt }
        : null,
    })),
  }
  activeImageTab.value = String(images[0]?.position ?? 1)
  problem.value = ''
  notice.value = ''
}

function previewUrl(image: ImageEdit) {
  const saved = savedImages.value.get(image.position)
  const url = image.url.trim()
  if (url === (saved?.remoteUrl ?? '')) return saved?.url
  return image.width && image.height ? url : undefined
}

function updateImageLink(image: ImageEdit, value: string) {
  if (value.trim() !== image.url.trim()) {
    resetImageLink(image)
    const original = savedImages.value.get(image.position)
    if (original && value.trim() === (original.remoteUrl ?? '')) {
      image.width = String(original.width)
      image.height = String(original.height)
    }
  }
  image.url = value
}

watch(data, (loaded) => {
  if (import.meta.client && loaded && !route.path.startsWith(`${section.value}/`)) {
    void navigateTo({ path: `${section.value}/${id}`, query: route.query }, { replace: true })
    return
  }
  if (loaded && openEditorOnLoad.value) {
    openEditorOnLoad.value = false
    edit()
  }
}, { immediate: true })

function moveImage(index: number, offset: number) {
  const images = draft.value?.images
  const image = images?.[index]
  if (!image || !images || index + offset < 0 || index + offset >= images.length) return
  images.splice(index, 1)
  images.splice(index + offset, 0, image)
}

async function updateCase(save: () => Promise<unknown>, message: string) {
  if (busy.value) return
  busy.value = true
  problem.value = ''
  notice.value = ''
  try {
    await save()
    emit('caseUpdated')
    draft.value = undefined
    note.value = ''
    imagePosition.value = 1
    notice.value = message
    await Promise.all([refresh(), refreshNuxtData('admin-shell-counts')])
  } catch (error) {
    problem.value = adminErrorMessage(error)
  } finally {
    busy.value = false
  }
}

function save() {
  const values = draft.value
  if (!values) return
  return updateCase(async () => {
    const checked = await Promise.all(values.images.map(readImageLink))
    const failed = checked.findIndex(result => !result)
    if (failed >= 0) {
      activeImageTab.value = String(values.images[failed]!.position)
      editor.value?.showImages()
      throw createError({ statusCode: 400, data: { detail: `请检查第 ${failed + 1} 张图片的链接或宽高。` } })
    }
    return mutate(endpoint, 'PUT', {
      ...values,
      author: values.author || null,
      model: values.model.key || values.model.name ? values.model : null,
      prompt: { ...values.prompt, chinese: values.prompt.chinese || null },
      images: values.images.map((image) => {
        const saved = savedImages.value.get(image.position)
        const url = image.url.trim()
        const width = Number(image.width)
        const height = Number(image.height)
        const resized = width !== saved?.width || height !== saved?.height || url !== (saved?.remoteUrl ?? '')
        return {
          position: image.position, alt: image.alt, remoteUrl: url || undefined,
          width: resized ? width : undefined, height: resized ? height : undefined,
          prompt: image.prompt ? { ...image.prompt, chinese: image.prompt.chinese || null } : null,
        }
      }),
    })
  }, '已保存案例。')
}

function decide(action: CaseReviewAction) {
  return updateCase(() => mutate(`${endpoint}/review`, 'POST', {
    action, note: note.value.trim() || null,
  }), `已${caseActionLabel(action, data.value?.localTestMode === true)}。`)
}

function askDelete(open: boolean) {
  if (busy.value) return
  problem.value = ''
  confirmingDelete.value = open
}

async function deleteCase() {
  if (busy.value) return
  busy.value = true
  problem.value = ''
  try {
    const result = await mutate<AdminCaseDeletion>(endpoint, 'DELETE')
    notify({ status: 'success', title: result.deleted ? '案例已删除' : '案例已移除' })
    emit('caseUpdated')
    dialogOpen.value = false
    await Promise.all([navigateTo(listRoute.value, { replace: true }), refreshNuxtData('admin-shell-counts')])
  } catch (error) {
    problem.value = adminErrorMessage(error, '删除未完成，请重试。')
  } finally {
    busy.value = false
  }
}

function closeDialog(open: boolean) {
  if (open || busy.value) return
  if (confirmingDelete.value) return askDelete(false)
  dialogOpen.value = false
  void navigateTo(listRoute.value, { replace: true })
}
</script>

<template>
  <UiDialog v-if="dialogReady" :open="dialogOpen" :title="confirmingDelete ? '删除案例' : draft ? '编辑案例' : data?.entry.title ?? '案例资料'"
            :description="confirmingDelete ? '删除后，关联的收藏、反馈和审核记录会一并移除。' : undefined"
            :panel-class="draft ? 'admin-case-dialog admin-case-dialog-editor' : 'admin-case-dialog'"
            :close-on-outside="!draft && !busy" :close-on-esc="!draft && !busy" :wide="!confirmingDelete" @update:open="closeDialog">
    <div v-if="confirmingDelete" class="mt-4 text-sm">
      <p class="break-words">{{ data?.entry.title }}</p>
      <p v-if="problem" class="mt-3 text-destructive" role="alert">{{ problem }}</p>
    </div>
    <AdminCaseEditorForm v-else-if="draft && data" ref="editor" :form-id="editorId" v-model:image="activeImageTab" title="编辑案例"
                         :values="draft" :categories="categoryOptions" :problem="problem" :require-rights="requiresRights" :prompt-only="data.entry.promptOnly"
                         :allow-blank-original="!data.entry.originalPrompt.trim()" @save="save">
      <template #source>
        <div class="admin-field">来源
          <UiSelect v-model="draft.sourceKey" :options="sourceOptions" label="来源"
                    portal-to=".admin-case-dialog-editor" class="w-full" />
          <UiButton v-if="sourceError" type="button" size="sm" variant="outline" @click="retrySources()">重新加载来源</UiButton>
        </div>
      </template>
      <template #images>
        <TabsRoot :model-value="activeImageTab" @update:model-value="activeImageTab = String($event)">
          <AdminCaseImageTabList :items="imageTabs" />
          <TabsContent v-for="(image, index) in draft.images" v-show="activeImageTab === String(image.position)"
                       :key="image.position" :value="String(image.position)" :data-case-image="String(image.position)"
                       force-mount class="admin-case-image-panel">
            <div class="admin-stack">
              <figure v-if="previewUrl(image)" class="admin-case-image-preview">
                <img :src="previewUrl(image)" :alt="image.alt" loading="lazy" referrerpolicy="no-referrer">
              </figure>
              <div class="admin-actions">
                <UiButton type="button" variant="outline" size="sm" :disabled="index === 0" @click="moveImage(index, -1)">
                  <ArrowLeft aria-hidden="true" /> 前移
                </UiButton>
                <UiButton type="button" variant="outline" size="sm" :disabled="index + 1 === draft.images.length" @click="moveImage(index, 1)">
                  <ArrowRight aria-hidden="true" /> 后移
                </UiButton>
              </div>
            </div>
            <div class="admin-stack">
              <ShadcnLabel class="admin-field grid">图片链接
                <UiInput :model-value="image.url" type="url" maxlength="2048" placeholder="粘贴 HTTPS 链接可替换当前图片"
                         :required="Boolean(savedImages.get(image.position)?.remoteUrl)" :disabled="busy"
                         @update:model-value="updateImageLink(image, $event)" @blur="readImageLink(image)" />
              </ShadcnLabel>
              <div class="admin-form-grid">
                <ShadcnLabel class="admin-field grid">宽度（像素）
                  <UiInput :model-value="image.width" type="number" min="1" max="8192" :disabled="image.reading || busy"
                           :required="Boolean(image.height || !image.url)" @update:model-value="image.width = String($event)" />
                </ShadcnLabel>
                <ShadcnLabel class="admin-field grid">高度（像素）
                  <UiInput :model-value="image.height" type="number" min="1" max="8192" :disabled="image.reading || busy"
                           :required="Boolean(image.width || !image.url)" @update:model-value="image.height = String($event)" />
                </ShadcnLabel>
              </div>
              <p v-if="image.reading" class="text-xs text-muted-foreground" role="status">正在读取图片尺寸…</p>
              <p v-else-if="image.error" class="admin-error" role="alert">{{ image.error }}</p>
              <ShadcnLabel class="admin-field grid">图片说明 <UiInput v-model="image.alt" maxlength="180" required /></ShadcnLabel>
              <div class="admin-check">
                <ShadcnCheckbox :id="editorId + '-prompt-' + image.position" :model-value="Boolean(image.prompt)"
                                @update:model-value="image.prompt = $event === true ? { ...draft.prompt } : null" />
                <ShadcnLabel :for="editorId + '-prompt-' + image.position">独立提示词</ShadcnLabel>
              </div>
              <AdminPromptFields v-if="image.prompt" v-model="image.prompt" compact />
              <p v-else class="text-xs text-muted-foreground">使用作品提示词</p>
            </div>
          </TabsContent>
        </TabsRoot>
      </template>
    </AdminCaseEditorForm>

    <CaseDetailLayout v-else-if="data" v-model:position="imagePosition" :image="currentImage" :images="data.images"
                      :class="{ 'admin-prompt-detail': data.entry.promptOnly }" in-dialog>
      <div class="detail-heading flex-wrap">
        <h2 class="detail-title min-w-0 flex-1">{{ data.entry.title }}</h2>
        <div class="admin-actions">
          <AdminCaseStatus :status="data.entry.status" />
          <UiButton type="button" variant="outline" size="sm" :disabled="busy" @click="edit">
            <Pencil aria-hidden="true" /> 编辑
          </UiButton>
          <UiButton type="button" variant="destructive-outline" size="sm" :disabled="busy" @click="askDelete(true)">
            <Trash2 aria-hidden="true" /> 删除
          </UiButton>
        </div>
      </div>
      <p v-if="problem" class="admin-error" role="alert">{{ problem }}</p>
      <p v-if="notice" role="status">{{ notice }}</p>
      <CasePrompt v-if="prompt" :key="currentImage?.position" :prompt="prompt" heading="h3" in-dialog :scrollable="data.entry.promptOnly" />
      <dl class="detail-facts">
        <div><dt>创作模型</dt><dd>{{ data.entry.modelName ?? '未标注' }}</dd></div>
        <div v-if="currentImage"><dt>图片尺寸</dt><dd>{{ currentImage.width }} × {{ currentImage.height }}</dd></div>
        <div>
          <dt>来源</dt>
          <dd>
            <a v-if="data.entry.sourceUrl" :href="data.entry.sourceUrl" target="_blank" rel="noopener noreferrer">{{ data.entry.sourceName }}</a>
            <template v-else>{{ data.entry.sourceName }}</template>
          </dd>
        </div>
        <div v-if="data.entry.authorName"><dt>作者</dt><dd>{{ data.entry.authorName }}</dd></div>
      </dl>
      <div v-if="data.tags.length" class="tag-row"><UiBadge v-for="tag in data.tags" :key="tag.key">{{ tag.name }}</UiBadge></div>
      <UiCard class="admin-case-review mt-4">
        <header class="admin-card-header">
          <h3><ClipboardCheck :size="17" aria-hidden="true" /> 审核与发布</h3>
          <div class="admin-actions">
            <UiButton v-if="data.entry.status === 'PUBLISHED'" :to="`${data.entry.promptOnly ? '/prompts' : '/p'}/${data.entry.slug}`" target="_blank"
                      rel="noopener noreferrer" variant="outline" size="sm">
              <Eye aria-hidden="true" /> {{ data.entry.promptOnly ? '查看公开提示词' : '查看公开作品' }}
            </UiButton>
            <UiButton v-for="(action, index) in caseReviewActions(data.entry.status, data.localTestMode)" :key="action"
                      type="button" size="sm" :variant="action === 'withdraw' || index > 0 ? 'outline' : 'default'"
                      :disabled="busy || (action === 'reject' && !note.trim())" @click="decide(action)">
              {{ caseActionLabel(action, data.localTestMode) }}
            </UiButton>
          </div>
        </header>
        <div class="admin-case-review-body">
          <dl class="admin-case-facts">
            <div>
              <dt>展示授权</dt>
              <dd>
                <a v-if="data.entry.rightsEvidenceUrl && data.entry.rightsLicense" :href="data.entry.rightsEvidenceUrl"
                   target="_blank" rel="noopener noreferrer">{{ data.entry.rightsLicense }}</a>
                <UiBadge v-else variant="warning">待补授权</UiBadge>
              </dd>
            </div>
          </dl>
          <ShadcnLabel v-if="data.entry.status === 'PENDING_REVIEW'" class="admin-field grid">审核备注
            <UiTextarea :model-value="note" maxlength="1000" rows="2" @update:model-value="note = $event ?? ''" />
          </ShadcnLabel>
          <ol v-if="data.history.length" class="admin-history" :tabindex="data.entry.promptOnly && data.history.length > 1 ? 0 : undefined"
              aria-label="审核记录">
            <li v-for="(record, index) in data.history" :key="index">
              {{ caseActionLabel(record.action, data.localTestMode) }} · {{ record.reviewedBy }} · {{ formatAdminTime(record.createdAt) }}
              <p v-if="record.note">{{ record.note }}</p>
            </li>
          </ol>
        </div>
      </UiCard>
    </CaseDetailLayout>
    <UiCard v-else-if="error" class="w-full">
      <AdminEmptyState :title="error?.statusCode === 404 ? '案例不存在' : '案例加载失败'" role="alert">
        <UiButton v-if="error?.statusCode !== 404" type="button" @click="refresh()">重试</UiButton>
      </AdminEmptyState>
    </UiCard>
    <AdminLoading v-else label="正在加载案例详情" variant="detail" class="w-full" />
    <template v-if="draft || confirmingDelete" #footer>
      <template v-if="confirmingDelete">
        <UiButton type="button" variant="outline" :disabled="busy" @click="askDelete(false)">取消</UiButton>
        <UiButton type="button" variant="destructive" :disabled="busy" @click="deleteCase">
          {{ busy ? '正在删除…' : '确认删除' }}
        </UiButton>
      </template>
      <template v-else>
        <UiButton type="button" variant="outline" :disabled="busy" @click="draft = undefined">取消</UiButton>
        <UiButton type="submit" :form="editorId" :disabled="busy">{{ busy ? '正在保存…' : '保存案例' }}</UiButton>
      </template>
    </template>
  </UiDialog>
</template>

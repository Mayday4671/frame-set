<script setup lang="ts">
/**
 * 后台案例/纯提示词详情、编辑与审核流转弹窗页（/admin/cases/:id 与 /admin/prompts/:id 共用）。
 * 支持查看/编辑双模式切换、图片顺序调整与替换、审核记录追踪及状态流转。
 */
import { ArrowDownFromLine, ArrowUpFromLine, Eye, History, Pencil, Trash2 } from '@lucide/vue'
import { useToastManager } from 'reka-ui'
import type { AdminCaseImageSource } from '~/composables/useAdminCaseImageSize'
import type { AdminCaseDeletion, AdminCaseDetail, AdminCaseFields, AdminOption, AdminPrompt, CaseReviewAction } from '~/types/admin'

interface ImageEdit extends AdminCaseImageSource {
  /** 图片在案例中的原始序号（从 1 开始） */
  position: number
  /** 图片替代文本 */
  alt: string
  /** 图片独立提示词（为空时继承案例主提示词） */
  prompt: AdminPrompt | null
}

interface Editor extends AdminCaseFields {
  /** 来源渠道字典编码 */
  sourceKey: string
  /** 可拖拽排序与修改链接的图片草稿列表 */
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
const info = useTemplateRef('info')
const dialogOpen = ref(true)
const dialogReady = ref(false)
onMounted(() => { dialogReady.value = true })
const editorId = useId()
const { data, error, refresh } = useAdminRead<AdminCaseDetail>(endpoint)
const section = computed(() => (data.value?.entry.promptOnly ?? route.path.startsWith('/admin/prompts/')) ? '/admin/prompts' : '/admin/cases')
const listRoute = computed(() => route.query.from === 'workbench'
  ? { path: '/admin' }
  : { path: section.value, query: { ...route.query, edit: undefined } })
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
const detailAction = ref<'delete' | 'history'>()
const promptOnly = computed(() => section.value === '/admin/prompts')
const entryName = computed(() => promptOnly.value ? '纯提示词' : '案例')
const publicLabel = computed(() => promptOnly.value ? '查看公开提示词' : '查看公开作品')
const dialogTitle = computed(() => draft.value ? '编辑' + entryName.value : entryName.value + '详情')
const panelClass = computed(() => {
  return ['admin-case-dialog', draft.value && 'admin-case-dialog-editor', promptOnly.value && 'admin-prompt-dialog',
    !promptOnly.value && (draft.value || currentImage.value) && 'admin-media-dialog']
    .filter(Boolean).join(' ')
})
const imagePosition = ref(1)
const savedImages = computed(() => new Map(data.value?.images.map(image => [image.position, image]) ?? []))
const imageTabs = computed(() => draft.value?.images.map(image => ({
  key: String(image.position), src: previewUrl(image), width: image.width, height: image.height,
})) ?? [])
const currentImage = computed(() => data.value?.images.find(image => image.position === imagePosition.value)
  ?? data.value?.images[0])
const displayedImage = computed(() => {
  if (draft.value) return imageTabs.value.find(tab => tab.key === activeImageTab.value)
  const image = currentImage.value
  if (image) return { src: image.url, width: image.width, height: image.height }
})
const preview = useImagePreviewSize(() => displayedImage.value)
const displayedIndex = computed(() => draft.value
  ? imageTabs.value.findIndex(image => image.key === activeImageTab.value)
  : data.value?.images.findIndex(image => image.position === currentImage.value?.position) ?? -1)

watch(() => !!draft.value, async (editing) => {
  await nextTick()
  const target = editing ? '.admin-case-editor-tab[data-state="active"]' : '.admin-case-edit'
  info.value?.querySelector<HTMLElement>(target)?.focus({ preventScroll: true })
})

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

/** 将当前查看的案例数据深拷贝为编辑草稿并进入编辑模式 */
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
  activeImageTab.value = String(currentImage.value?.position ?? 1)
}

/** 计算编辑中图片的预览地址（未改动远程链接时直接复用后端代理地址） */
function previewUrl(image: ImageEdit) {
  const saved = savedImages.value.get(image.position)
  const url = image.url.trim()
  if (url === (saved?.remoteUrl ?? '')) return saved?.url
  return image.width && image.height ? url : undefined
}

/** 修改图片外链时重置已读取的宽高缓存，若改回原链接则恢复既有尺寸 */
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

/** 按偏移量（-1 / +1）前后移动案例图片顺序 */
function moveImage(index: number, offset: number) {
  const images = draft.value?.images
  const image = images?.[index]
  if (!image || !images || index + offset < 0 || index + offset >= images.length) return
  images.splice(index, 1)
  images.splice(index + offset, 0, image)
}

/** 统一包装保存/审核请求，成功后刷新案例详情、通知列表页并更新侧栏计数 */
async function updateCase(save: () => Promise<unknown>, message: string, failTitle = '操作失败') {
  if (busy.value) return
  busy.value = true
  try {
    await save()
    emit('caseUpdated')
    if (draft.value && displayedIndex.value >= 0) imagePosition.value = displayedIndex.value + 1
    draft.value = undefined
    notify({ status: 'success', title: message })
    await Promise.all([refresh(), refreshNuxtData('admin-shell-counts')])
  } catch (error) {
    notify({
      status: 'error',
      title: failTitle,
      description: adminErrorMessage(error),
      duration: 6000,
    })
  } finally {
    busy.value = false
  }
}

/** 校验全部图片链接与尺寸后提交案例修改 */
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
  }, '已保存案例', '保存失败')
}

/** 执行案例发布/下架/重新发布等审核流转动作 */
function decide(action: CaseReviewAction) {
  const label = caseActionLabel(action)
  return updateCase(() => mutate(`${endpoint}/review`, 'POST', {
    action, note: null,
  }), `已${label}`, `${label}失败`)
}

/** 二级弹窗只关闭自己，保留当前图片、提示词语言和滚动位置。 */
function closeAction() {
  if (!busy.value) detailAction.value = undefined
}

/** 永久删除当前案例并跳转回列表页 */
async function deleteCase() {
  if (busy.value || detailAction.value !== 'delete') return
  busy.value = true
  try {
    const result = await mutate<AdminCaseDeletion>(endpoint, 'DELETE')
    detailAction.value = undefined
    notify({ status: 'success', title: result.deleted ? '案例已删除' : '案例已移除' })
    emit('caseUpdated')
    dialogOpen.value = false
    await Promise.all([navigateTo(listRoute.value, { replace: true }), refreshNuxtData('admin-shell-counts')])
  } catch (error) {
    notify({
      status: 'error',
      title: '删除失败',
      description: adminErrorMessage(error, '删除未完成，请重试。'),
      duration: 6000,
    })
  } finally {
    busy.value = false
  }
}

/** 关闭案例详情弹窗并返回原筛选条件的列表路由 */
function closeDialog(open: boolean) {
  if (open || busy.value || detailAction.value) return
  if (draft.value && route.query.edit !== '1') {
    draft.value = undefined
    return
  }
  dialogOpen.value = false
  void navigateTo(listRoute.value, { replace: true })
}
</script>

<template>
  <UiDialog v-if="dialogReady" :open="dialogOpen" wide :title="dialogTitle"
            :panel-class="panelClass" :panel-style="preview.style.value" :close-on-outside="!draft && !busy && !detailAction"
            :close-on-esc="!busy && !detailAction" @update:open="closeDialog">
    <div v-if="data" class="admin-case-detail admin-media-split">
      <div v-if="currentImage || (draft && !promptOnly)" class="admin-case-visual admin-media-art">
        <ReferenceImageViewer v-if="displayedImage?.src" :src="displayedImage.src" :alt="draft?.title || currentImage?.alt || '图片预览'"
                              plain @size="preview.measure" />
        <UiButton v-else type="button" variant="outline" @click="editor?.showImages()">检查图片链接</UiButton>
      </div>
      <section ref="info" class="admin-case-info admin-media-fields" :aria-label="entryName + '资料'">
        <div class="admin-case-summary">
          <AdminCaseStatus :status="data.entry.status" />
          <div v-if="currentImage" class="admin-editor-preview-caption">
            <span v-if="data.images.length > 1">图片 {{ displayedIndex + 1 }} / {{ data.images.length }}</span>
            <span v-if="preview.size.value">{{ preview.size.value.width }} × {{ preview.size.value.height }}</span>
          </div>
          <span class="text-muted-foreground">FS-{{ id }}</span>
        </div>
        <h3>{{ data.entry.title }}</h3>
        <AdminCaseEditorForm v-if="draft" inline ref="editor" :form-id="editorId" v-model:image="activeImageTab"
                             :title="dialogTitle" :image-tabs="imageTabs"
                             :values="draft" :categories="categoryOptions" :prompt-only="data.entry.promptOnly"
                             :allow-blank-original="!data.entry.originalPrompt.trim()" @save="save">
          <template #source>
            <div class="admin-field">来源
              <UiSelect v-model="draft.sourceKey" :options="sourceOptions" label="来源"
                        portal-to=".admin-case-dialog-editor" class="w-full" />
              <UiButton v-if="sourceError" type="button" size="sm" variant="outline" @click="retrySources()">重新加载来源</UiButton>
            </div>
          </template>
          <template #images>
            <div v-for="(image, index) in draft.images" v-show="activeImageTab === String(image.position)"
                 :key="image.position" :data-case-image="String(image.position)" class="admin-case-image-panel">
              <div class="admin-stack">
                <div class="admin-actions">
                  <UiButton type="button" variant="outline" size="sm" :disabled="index === 0" @click="moveImage(index, -1)">
                    前移
                  </UiButton>
                  <UiButton type="button" variant="outline" size="sm" :disabled="index + 1 === draft.images.length" @click="moveImage(index, 1)">
                    后移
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
            </div>
          </template>
        </AdminCaseEditorForm>
        <div v-show="!draft" class="admin-case-read">
          <div class="admin-case-actions" role="group" :aria-label="entryName + '操作'">
            <UiButton type="button" variant="destructive-outline" class="admin-case-tool" title="删除" aria-label="删除"
                      aria-haspopup="dialog" :disabled="busy" @click="detailAction = 'delete'">
              <Trash2 aria-hidden="true" /><span class="action-label">删除</span>
            </UiButton>
            <UiButton type="button" variant="secondary" class="admin-case-tool" title="操作记录" aria-label="操作记录"
                      aria-haspopup="dialog" :disabled="busy" @click="detailAction = 'history'">
              <History aria-hidden="true" /><span class="action-label">操作记录</span>
            </UiButton>
            <UiButton v-if="data.entry.status === 'PUBLISHED'" :to="(promptOnly ? '/prompts/' : '/p/') + data.entry.slug"
                      target="_blank" rel="noopener noreferrer" variant="ghost" class="admin-case-tool admin-case-public"
                      :title="publicLabel" :aria-label="publicLabel">
              <Eye aria-hidden="true" /><span class="action-label">{{ publicLabel }}</span>
            </UiButton>
            <UiButton type="button" class="admin-case-edit" :title="'编辑' + entryName" :aria-label="'编辑' + entryName"
                      :disabled="busy" @click="edit">
              <Pencil aria-hidden="true" /><span class="action-label">编辑{{ entryName }}</span>
            </UiButton>
            <UiButton v-for="action in caseReviewActions(data.entry.status)" :key="action" type="button"
                      variant="outline" :class="action === 'withdraw' ? 'admin-case-withdraw' : 'admin-case-publish'" :disabled="busy" @click="decide(action)">
              <ArrowDownFromLine v-if="action === 'withdraw'" aria-hidden="true" /><ArrowUpFromLine v-else aria-hidden="true" />
              {{ caseActionLabel(action) }}
            </UiButton>
          </div>
          <dl class="admin-case-meta">
            <div><dt>分类</dt><dd>{{ categoryOptions.find(option => option.value === data?.entry.category)?.label ?? data.entry.category }}</dd></div>
            <div class="admin-case-model"><dt>模型</dt><dd>{{ data.entry.modelName || '未标注' }}</dd></div>
            <div>
              <dt>来源</dt>
              <dd>
                <a v-if="data.entry.sourceUrl" :href="data.entry.sourceUrl" target="_blank" rel="noopener noreferrer">{{ data.entry.sourceName }}</a>
                <template v-else>{{ data.entry.sourceName }}</template>
              </dd>
            </div>
            <div><dt>作者</dt><dd>{{ data.entry.authorName || '未填写' }}</dd></div>
            <div>
              <dt>授权</dt>
              <dd>
                <a v-if="data.entry.rightsEvidenceUrl" :href="data.entry.rightsEvidenceUrl" target="_blank" rel="noopener noreferrer">
                  {{ data.entry.rightsLicense || '查看授权依据' }}
                </a>
                <template v-else>{{ data.entry.rightsLicense || '待补授权' }}</template>
              </dd>
            </div>
          </dl>
          <UiImagePicker v-model="imagePosition" :images="data.images" admin />
          <CasePrompt v-if="prompt" :key="currentImage?.position" :prompt="prompt" heading="h3" in-dialog scrollable>
            <template #heading><h4>{{ currentImage?.originalPrompt ? '图片提示词' : '作品提示词' }}</h4></template>
          </CasePrompt>
          <div v-if="data.tags.length" class="admin-actions"><UiBadge v-for="tag in data.tags" :key="tag.key">{{ tag.name }}</UiBadge></div>
        </div>
      </section>
    </div>
    <UiCard v-else-if="error" class="w-full">
      <AdminEmptyState :title="error?.statusCode === 404 ? '案例不存在' : '案例加载失败'" role="alert">
        <UiButton v-if="error?.statusCode !== 404" type="button" @click="refresh()">重试</UiButton>
      </AdminEmptyState>
    </UiCard>
    <AdminLoading v-else label="正在加载案例详情" variant="detail" class="w-full" />
    <template v-if="draft" #footer>
      <UiButton type="button" variant="outline" :disabled="busy" @click="closeDialog(false)">取消</UiButton>
      <UiButton type="submit" :form="editorId" :disabled="busy">{{ busy ? '正在保存…' : '保存修改' }}</UiButton>
    </template>

    <AdminDrawer v-if="data" nested :open="!!detailAction" :title="detailAction === 'delete' ? '删除' + entryName : '操作记录'"
                 :description="detailAction === 'delete' ? '删除后，关联的收藏、反馈和操作记录会一并移除。' : undefined"
                 @update:open="closeAction">
      <p v-if="detailAction === 'delete'" class="break-words font-medium">{{ data.entry.title }}</p>
      <div v-else class="admin-case-log">
        <strong>{{ data.entry.title }}</strong>
        <ol v-if="data.history.length" aria-label="操作记录">
          <li v-for="(record, index) in data.history" :key="index">
            <div>
              <strong>{{ caseActionLabel(record.action) }}</strong>
              <span>{{ record.reviewedBy }} · <time :datetime="record.createdAt">{{ formatAdminTime(record.createdAt) }}</time></span>
            </div>
            <p v-if="record.note">{{ record.note }}</p>
          </li>
        </ol>
        <p v-else class="text-center text-muted-foreground">暂无操作记录</p>
      </div>
      <template #footer>
        <UiButton type="button" variant="outline" :disabled="busy" @click="closeAction">
          {{ detailAction === 'delete' ? '取消' : '关闭' }}
        </UiButton>
        <UiButton v-if="detailAction === 'delete'" type="button" variant="destructive" :disabled="busy" @click="deleteCase">
          {{ busy ? '正在删除…' : '确认删除' }}
        </UiButton>
      </template>
    </AdminDrawer>
  </UiDialog>
</template>

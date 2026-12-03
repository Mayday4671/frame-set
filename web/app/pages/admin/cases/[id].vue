<script setup lang="ts">
import { ChevronLeft, ClipboardCheck, Eye, Pencil } from '@lucide/vue'
import type { AdminCaseDetail, AdminOption, AdminPrompt } from '~/types/admin'

type Decision = 'submit' | 'publish' | 'reject' | 'withdraw'
interface Editor {
  title: string
  author: string
  sourceUrl: string
  category: string
  model: AdminOption
  rights: { license: string; evidenceUrl: string }
  prompt: AdminPrompt
  tags: AdminOption[]
  images: { position: number; alt: string; prompt: AdminPrompt | null }[]
}

definePageMeta({ layout: 'admin', middleware: 'admin-auth', key: route => String(route.params.id) })
useSeoMeta({ title: '案例资料', robots: 'noindex' })

const id = Number(useRoute().params.id)
if (!Number.isSafeInteger(id) || id < 1) throw createError({ statusCode: 404, statusMessage: 'Case not found' })
const endpoint = `/api/admin/cases/${id}`
const { mutate } = useAdminAuth()
const previewSlug = useGalleryPreview()
const [{ data, error, refresh }, { data: categories }] = await Promise.all([
  useFetch<AdminCaseDetail>(endpoint),
  useFetch<AdminOption[]>('/api/admin/categories'),
])
const categoryOptions = computed(() => (categories.value ?? []).map(item => ({ value: item.key, label: item.name })))
const draft = ref<Editor>()
const busy = ref(false)
const problem = ref('')
const notice = ref('')
const note = ref('')
const imagePosition = ref(1)
const currentImage = computed(() => data.value?.images.find(image => image.position === imagePosition.value)
  ?? data.value?.images[0])
const sourcePrompt = computed(() => currentImage.value?.originalPrompt ?? data.value?.entry.originalPrompt)
const sourceLanguage = computed(() => currentImage.value?.originalLanguage ?? data.value?.entry.originalLanguage)
const translatedPrompt = computed(() => currentImage.value?.originalPrompt
  ? currentImage.value.chinesePrompt : data.value?.entry.chinesePrompt)

function edit() {
  if (!data.value) return
  const { entry, tags, images } = data.value
  draft.value = {
    title: entry.title,
    author: entry.authorName ?? '',
    sourceUrl: entry.sourceUrl ?? '',
    category: entry.category,
    model: { key: entry.modelKey ?? '', name: entry.modelName ?? '' },
    rights: { license: entry.rightsLicense ?? '', evidenceUrl: entry.rightsEvidenceUrl ?? '' },
    prompt: { original: entry.originalPrompt, language: entry.originalLanguage, chinese: entry.chinesePrompt },
    tags: tags.map(tag => ({ ...tag })),
    images: images.map(image => ({
      position: image.position, alt: image.alt,
      prompt: image.originalPrompt || image.originalLanguage
        ? { original: image.originalPrompt ?? '', language: image.originalLanguage ?? '', chinese: image.chinesePrompt }
        : null,
    })),
  }
  problem.value = ''
  notice.value = ''
}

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
    draft.value = undefined
    note.value = ''
    imagePosition.value = 1
    notice.value = message
    await refresh()
  } catch (error) {
    problem.value = adminErrorMessage(error)
  } finally {
    busy.value = false
  }
}

function save() {
  const values = draft.value
  if (!values) return
  return updateCase(() => mutate(endpoint, 'PUT', {
    ...values,
    author: values.author || null,
    model: values.model.key || values.model.name ? values.model : null,
    prompt: { ...values.prompt, chinese: values.prompt.chinese || null },
    images: values.images.map(image => ({
      ...image, prompt: image.prompt ? { ...image.prompt, chinese: image.prompt.chinese || null } : null,
    })),
  }), '已保存案例。')
}

function decide(action: Decision) {
  return updateCase(() => mutate(`${endpoint}/review`, 'POST', {
    action, note: note.value.trim() || null,
  }), `已${caseActionLabels[action]}。`)
}
</script>

<template>
  <div class="admin-stack">
    <UiCard as="header" class="admin-card-header">
      <div class="flex min-w-0 items-center gap-3">
        <UiButton to="/admin/cases" variant="outline" size="icon" class="size-8 rounded-lg"
                  aria-label="返回案例列表" title="返回案例列表">
          <ChevronLeft aria-hidden="true" />
        </UiButton>
        <h1 v-if="data" class="min-w-0">{{ data.entry.title }}</h1>
      </div>
      <div v-if="data" class="admin-actions flex shrink-0">
        <AdminCaseStatus :status="data.entry.status" />
        <UiButton v-if="!draft && data.entry.status !== 'PUBLISHED'" type="button" variant="outline" size="sm" @click="edit">
          <Pencil aria-hidden="true" /> 编辑
        </UiButton>
      </div>
    </UiCard>
    <p v-if="problem" class="admin-error" role="alert">{{ problem }}</p>
    <p v-if="notice" role="status">{{ notice }}</p>

    <UiCard v-if="draft && data" as="form" class="admin-stack p-4 sm:p-5" @submit.prevent="save">
      <div class="admin-form-grid">
        <ShadcnLabel class="admin-field grid">标题 <UiInput v-model="draft.title" maxlength="180" required /></ShadcnLabel>
        <ShadcnLabel class="admin-field grid">作者署名 <UiInput v-model="draft.author" maxlength="180" /></ShadcnLabel>
        <ShadcnLabel class="admin-field grid">来源链接 <UiInput v-model="draft.sourceUrl" type="url" required /></ShadcnLabel>
        <div class="admin-field">分类 <UiSelect v-model="draft.category" :options="categoryOptions" label="分类" /></div>
        <ShadcnLabel class="admin-field grid">授权类型 <UiInput v-model="draft.rights.license" maxlength="150" :required="data.entry.status === 'PENDING_REVIEW'" /></ShadcnLabel>
        <ShadcnLabel class="admin-field grid">授权依据链接 <UiInput v-model="draft.rights.evidenceUrl" type="url" :required="data.entry.status === 'PENDING_REVIEW'" /></ShadcnLabel>
        <ShadcnLabel class="admin-field grid">模型键名 <UiInput v-model="draft.model.key" pattern="[a-z0-9]+(-[a-z0-9]+)*" /></ShadcnLabel>
        <ShadcnLabel class="admin-field grid">模型名称 <UiInput v-model="draft.model.name" maxlength="100" /></ShadcnLabel>
      </div>
      <AdminPromptFields v-model="draft.prompt" />

      <fieldset class="admin-fieldset">
        <legend>标签</legend>
        <div v-for="(tag, index) in draft.tags" :key="index" class="admin-inline-fields">
          <UiInput v-model="tag.key" aria-label="标签键名" pattern="[a-z0-9]+(-[a-z0-9]+)*" required />
          <UiInput v-model="tag.name" aria-label="标签名称" maxlength="100" required />
          <UiButton type="button" variant="outline" @click="draft.tags.splice(index, 1)">移除</UiButton>
        </div>
        <UiButton type="button" variant="outline" :disabled="draft.tags.length >= 16"
                  @click="draft.tags.push({ key: '', name: '' })">添加标签</UiButton>
      </fieldset>

      <fieldset class="admin-fieldset">
        <legend>图片和提示词关联</legend>
        <UiCard v-for="(image, index) in draft.images" :key="image.position" class="admin-stack p-4">
          <div class="admin-actions">
            <img class="admin-image-thumb" :src="data.images.find(item => item.position === image.position)?.url"
                 :alt="image.alt">
            <UiButton type="button" variant="outline" :disabled="index === 0" @click="moveImage(index, -1)">上移</UiButton>
            <UiButton type="button" variant="outline" :disabled="index + 1 === draft.images.length"
                      @click="moveImage(index, 1)">下移</UiButton>
          </div>
          <ShadcnLabel class="admin-field grid">图片说明 <UiInput v-model="image.alt" maxlength="180" required /></ShadcnLabel>
          <div class="admin-check">
            <ShadcnCheckbox :id="`case-image-prompt-${image.position}`" :model-value="Boolean(image.prompt)"
                            @update:model-value="image.prompt = $event === true ? image.prompt ?? { ...draft.prompt } : null" />
            <ShadcnLabel :for="`case-image-prompt-${image.position}`">这张图有独立的提示词</ShadcnLabel>
          </div>
          <AdminPromptFields v-if="image.prompt" v-model="image.prompt" />
        </UiCard>
      </fieldset>
      <div class="admin-actions">
        <UiButton type="submit" :disabled="busy">保存</UiButton>
        <UiButton type="button" variant="outline" :disabled="busy" @click="draft = undefined">取消</UiButton>
      </div>
    </UiCard>

    <div v-else-if="data" class="admin-case-view"
         :style="{
           '--case-image-ratio': currentImage ? currentImage.width / currentImage.height : 1,
           '--case-thumb-space': data.images.length > 4 ? '102px' : data.images.length > 1 ? '52px' : '0px',
         }">
      <UiCard v-if="currentImage" as="figure" class="admin-case-preview">
        <img class="admin-case-image" :src="currentImage.url" :alt="currentImage.alt"
             :width="currentImage.width" :height="currentImage.height">
        <UiImagePicker v-model="imagePosition" :images="data.images" class="admin-case-thumbnails" />
      </UiCard>
      <div class="admin-case-info">
        <UiCard class="admin-case-review">
          <header class="admin-card-header">
            <h2><ClipboardCheck :size="17" aria-hidden="true" /> 审核与发布</h2>
            <div class="admin-actions">
              <template v-if="data.entry.status === 'PENDING_REVIEW'">
                <UiButton type="button" size="sm" :disabled="busy" @click="decide('publish')">通过并发布</UiButton>
                <UiButton type="button" size="sm" variant="outline" :disabled="busy || !note.trim()" @click="decide('reject')">驳回</UiButton>
              </template>
              <template v-else-if="data.entry.status === 'PUBLISHED'">
                <UiButton type="button" variant="outline" size="sm" aria-haspopup="dialog"
                          @click="previewSlug = data.entry.slug">
                  <Eye aria-hidden="true" /> 查看公开作品
                </UiButton>
                <UiButton type="button" size="sm" variant="outline" :disabled="busy" @click="decide('withdraw')">下架</UiButton>
              </template>
              <UiButton v-else type="button" size="sm" :disabled="busy" @click="decide('submit')">提交审核</UiButton>
            </div>
          </header>
          <div class="admin-case-review-body">
            <dl class="admin-case-facts">
              <div>
                <dt>来源</dt>
                <dd>
                  <a v-if="data.entry.sourceUrl" :href="data.entry.sourceUrl" target="_blank" rel="noopener noreferrer">{{ data.entry.sourceName }}</a>
                  <template v-else>{{ data.entry.sourceName }}</template>
                </dd>
              </div>
              <div v-if="data.entry.authorName"><dt>作者</dt><dd>{{ data.entry.authorName }}</dd></div>
              <div><dt>模型</dt><dd>{{ data.entry.modelName ?? '未标注' }}</dd></div>
              <div>
                <dt>展示授权</dt>
                <dd>
                  <a v-if="data.entry.rightsEvidenceUrl && data.entry.rightsLicense" :href="data.entry.rightsEvidenceUrl"
                     target="_blank" rel="noopener noreferrer">{{ data.entry.rightsLicense }}</a>
                  <UiBadge v-else variant="warning">待补授权</UiBadge>
                </dd>
              </div>
            </dl>
            <div v-if="data.tags.length" class="tag-row"><UiBadge v-for="tag in data.tags" :key="tag.key">{{ tag.name }}</UiBadge></div>
            <ShadcnLabel v-if="data.entry.status === 'PENDING_REVIEW'" class="admin-field grid">审核备注
              <UiTextarea :model-value="note" maxlength="1000" rows="2" @update:model-value="note = $event ?? ''" />
            </ShadcnLabel>
            <ol v-if="data.history.length" class="admin-history">
              <li v-for="(record, index) in data.history" :key="index">
                {{ caseActionLabels[record.action] ?? record.action }} · {{ record.reviewedBy }} · {{ formatAdminTime(record.createdAt) }}
                <p v-if="record.note">{{ record.note }}</p>
              </li>
            </ol>
          </div>
        </UiCard>
        <UiCard v-if="sourceLanguage" class="admin-case-prompts">
          <h2>提示词</h2>
          <AdminPromptPreview v-if="sourcePrompt?.trim() || translatedPrompt?.trim()" :key="currentImage?.position"
                              :original="sourcePrompt ?? ''" :language="sourceLanguage" :chinese="translatedPrompt" />
          <AdminEmptyState v-else title="来源未提供提示词" />
        </UiCard>
      </div>
    </div>
    <UiCard v-else>
      <AdminEmptyState :title="error?.statusCode === 404 ? '案例不存在' : '案例加载失败'" role="alert">
        <UiButton v-if="error?.statusCode !== 404" type="button" @click="refresh()">重试</UiButton>
      </AdminEmptyState>
    </UiCard>
  </div>
</template>

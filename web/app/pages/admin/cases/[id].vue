<script setup lang="ts">
import { ClipboardCheck, Eye, Pencil } from '@lucide/vue'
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
const emit = defineEmits<{ caseUpdated: [] }>()

const route = useRoute()
const id = Number(route.params.id)
if (!Number.isSafeInteger(id) || id < 1) throw createError({ statusCode: 404, statusMessage: 'Case not found' })
const endpoint = `/api/admin/cases/${id}`
const { mutate } = useAdminAuth()
const dialogOpen = ref(true)
const editorId = useId()
const { data, error, refresh } = useAdminRead<AdminCaseDetail>(endpoint)
const { data: categories } = useAdminRead<AdminOption[]>('/api/admin/categories', {
  current: () => data.value?.entry.category,
})
const categoryOptions = computed(() => (categories.value ?? []).map(item => ({ value: item.key, label: item.name })))
const draft = ref<Editor>()
const busy = ref(false)
const problem = ref('')
const notice = ref('')
const note = ref('')
const imagePosition = ref(1)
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

function closeDialog(open: boolean) {
  if (open || busy.value) return
  dialogOpen.value = false
  void navigateTo({ path: '/admin/cases', query: route.query }, { replace: true })
}
</script>

<template>
  <UiDialog :open="dialogOpen" :title="draft ? '编辑案例' : data?.entry.title ?? '案例资料'"
            :panel-class="draft ? 'admin-case-dialog admin-case-dialog-editor' : 'admin-case-dialog'"
            :close-on-outside="!draft && !busy" :close-on-esc="!draft && !busy" wide @update:open="closeDialog">
    <UiCard v-if="draft && data" :id="editorId" as="form" class="admin-stack p-4 sm:p-5" @submit.prevent="save">
      <h2 class="text-lg font-semibold">编辑案例</h2>
      <p v-if="problem" class="admin-error" role="alert">{{ problem }}</p>
      <div class="admin-form-grid">
        <ShadcnLabel class="admin-field grid">标题 <UiInput v-model="draft.title" maxlength="180" required /></ShadcnLabel>
        <ShadcnLabel class="admin-field grid">作者署名 <UiInput v-model="draft.author" maxlength="180" /></ShadcnLabel>
        <ShadcnLabel class="admin-field grid">来源链接 <UiInput v-model="draft.sourceUrl" type="url" required /></ShadcnLabel>
        <div class="admin-field">分类
          <UiSelect v-model="draft.category" :options="categoryOptions" label="分类" portal-to=".admin-case-dialog" />
        </div>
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
    </UiCard>

    <CaseDetailLayout v-else-if="data" v-model:position="imagePosition" :image="currentImage" :images="data.images" in-dialog>
      <div class="detail-heading flex-wrap">
        <h2 class="detail-title min-w-0 flex-1">{{ data.entry.title }}</h2>
        <div class="admin-actions">
          <AdminCaseStatus :status="data.entry.status" />
          <UiButton v-if="data.entry.status !== 'PUBLISHED'" type="button" variant="outline" size="sm" :disabled="busy" @click="edit">
            <Pencil aria-hidden="true" /> 编辑
          </UiButton>
        </div>
      </div>
      <p v-if="problem" class="admin-error" role="alert">{{ problem }}</p>
      <p v-if="notice" role="status">{{ notice }}</p>
      <CasePrompt v-if="prompt" :key="currentImage?.position" :prompt="prompt" heading="h3" in-dialog />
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
            <template v-if="data.entry.status === 'PENDING_REVIEW'">
              <UiButton type="button" size="sm" :disabled="busy" @click="decide('publish')">通过并发布</UiButton>
              <UiButton type="button" size="sm" variant="outline" :disabled="busy || !note.trim()" @click="decide('reject')">驳回</UiButton>
            </template>
            <template v-else-if="data.entry.status === 'PUBLISHED'">
              <UiButton :to="`/p/${data.entry.slug}`" target="_blank" rel="noopener noreferrer" variant="outline" size="sm">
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
          <ol v-if="data.history.length" class="admin-history">
            <li v-for="(record, index) in data.history" :key="index">
              {{ caseActionLabels[record.action] ?? record.action }} · {{ record.reviewedBy }} · {{ formatAdminTime(record.createdAt) }}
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
    <template v-if="draft" #footer>
      <UiButton type="button" variant="outline" :disabled="busy" @click="draft = undefined">取消</UiButton>
      <UiButton type="submit" :form="editorId" :disabled="busy">{{ busy ? '正在保存…' : '保存案例' }}</UiButton>
    </template>
  </UiDialog>
</template>

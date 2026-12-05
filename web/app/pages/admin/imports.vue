<script setup lang="ts">
import { Check, FileCheck2, FileJson, History, ImagePlus } from '@lucide/vue'
import type { AdminImportBatch, AdminPage, CaseStatus } from '~/types/admin'

type Batch = AdminImportBatch & { complete: boolean }

interface Preview {
  sourceName: string
  cases: {
    externalId: string
    title: string
    sourceUrl: string
    license: string | null
    evidenceUrl: string | null
    prompt: string
    cover: string | null
    coverUrl: string | null
    imageCount: number
    status: CaseStatus
    duplicate: boolean
  }[]
}

definePageMeta({ layout: 'admin', middleware: 'admin-auth' })
useSeoMeta({ title: '素材导入', robots: 'noindex' })

const steps = ['上传文件', '校验预览', '确认入库']
const sampleFilename = 'manifest-sample.json'
const sampleSource = 'https://commons.wikimedia.org/wiki/File:Example.jpg'
const sampleManifest = JSON.stringify({
  version: 1,
  source: { key: 'frameset-sample', name: '帧集导入示例' },
  cases: [{
    externalId: 'example-jpg',
    title: '图片清单示例',
    sourceUrl: sampleSource,
    author: 'Bdk',
    rights: { license: 'Public domain', evidenceUrl: sampleSource },
    category: 'illustration',
    categoryName: '动漫插画',
    model: null,
    tags: [],
    prompt: { original: 'Sample prompt: Red lettering on a pale background.', language: 'en', chinese: '示例提示词：浅色背景上的红色文字。' },
    images: [{
      url: 'https://upload.wikimedia.org/wikipedia/commons/a/a9/Example.jpg',
      width: 172,
      height: 178,
      alt: '维基共享资源的示例图片',
      prompt: null,
    }],
  }],
}, null, 2)
const sampleDownload = `data:application/json;charset=utf-8,${encodeURIComponent(sampleManifest)}`

const { mutate } = useAdminAuth()
const options = ref({ page: 1, pageSize: 6 })
const { data: batches, error: listError, status: listStatus, refresh } = useAdminRead<AdminPage<Batch>>('/api/admin/imports', options)
const manifests = shallowRef<File[]>([])
const manifest = computed(() => manifests.value[0])
const images = shallowRef<File[]>([])
const previews = shallowRef<Record<string, string>>({})
const result = shallowRef<Preview>()
const completed = shallowRef<Batch>()
const busy = ref(false)
const isSample = ref(false)
const problem = ref('')
const step = computed(() => completed.value ? 3 : result.value ? 2 : 1)
const stepHeading = ref<HTMLElement>()
const duplicateCount = computed(() => result.value?.cases.filter(item => item.duplicate).length ?? 0)

function discardThumbnails() {
  for (const url of Object.values(previews.value)) URL.revokeObjectURL(url)
  previews.value = {}
}

function editFiles() {
  discardThumbnails()
  result.value = undefined
  completed.value = undefined
  problem.value = ''
}

function setManifest(files: File[]) {
  manifests.value = files
  isSample.value = false
  editFiles()
}

function setImages(files: File[]) {
  images.value = files
  editFiles()
}

function reset() {
  setManifest([])
  setImages([])
}

function loadSample() {
  reset()
  isSample.value = true
  manifests.value = [new File([sampleManifest], sampleFilename, { type: 'application/json' })]
  return upload(false)
}

watch(step, () => stepHeading.value?.focus(), { flush: 'post' })

onBeforeUnmount(discardThumbnails)

async function upload(commit: boolean) {
  if (!manifest.value || busy.value || (commit && (!result.value || isSample.value))) return
  busy.value = true
  problem.value = ''
  const form = new FormData()
  form.append('manifest', manifest.value)
  for (const image of images.value) form.append('images', image)
  try {
    if (commit) {
      completed.value = await mutate<Batch>('/api/admin/imports', 'POST', form)
      result.value = undefined
      discardThumbnails()
      const refreshTasks = [refreshNuxtData('admin-shell-counts')]
      if (options.value.page === 1) refreshTasks.push(refresh())
      else options.value.page = 1
      await Promise.allSettled(refreshTasks)
    } else {
      result.value = await mutate<Preview>('/api/admin/imports/preview', 'POST', form)
      discardThumbnails()
      const covers = new Set(result.value.cases.map(item => item.cover))
      previews.value = Object.fromEntries(images.value.filter(file => covers.has(file.name))
        .map(file => [file.name, URL.createObjectURL(file)]))
    }
  } catch (error) {
    problem.value = adminErrorMessage(error, '无法处理本批素材，请检查文件后重试。')
  } finally {
    busy.value = false
  }
}
</script>

<template>
  <div class="admin-page-stack import-page">
    <h1 class="sr-only">素材导入</h1>
    <UiCard class="import-stepbar">
      <ol class="import-steps" aria-label="导入步骤">
        <li v-for="(label, index) in steps" :key="label" :aria-current="step === index + 1 ? 'step' : undefined">
          <span class="import-step-number" aria-hidden="true">
            <Check v-if="step > index + 1" :size="12" />
            <template v-else>0{{ index + 1 }}</template>
          </span>
          {{ label }}
        </li>
      </ol>
      <UiButton type="button" variant="outline" size="sm" :disabled="busy" @click="loadSample">
        加载示例清单
      </UiButton>
    </UiCard>

    <UiCard class="import-flow">
      <template v-if="completed">
        <div class="import-completion">
          <span class="import-result-icon"><Check :size="18" aria-hidden="true" /></span>
          <h2 ref="stepHeading" tabindex="-1">批次入库完成</h2>
          <p role="status">已导入 {{ completed.importedCases }} 条案例，跳过 {{ completed.totalCases - completed.importedCases }} 条重复记录。</p>
          <div class="admin-actions">
            <UiButton type="button" variant="outline" size="sm" :disabled="busy" @click="reset">继续导入</UiButton>
            <UiButton size="sm" to="/admin/cases">前往案例管理</UiButton>
          </div>
        </div>
      </template>

      <template v-else-if="result">
        <header class="import-preview-header">
          <span class="import-result-icon"><FileCheck2 :size="17" aria-hidden="true" /></span>
          <div class="import-preview-summary">
            <h2 ref="stepHeading" tabindex="-1">{{ manifest?.name }} 校验通过</h2>
            <p>
              {{ result.sourceName }} · 新增有效 {{ result.cases.length - duplicateCount }} 条 · 重复跳过 {{ duplicateCount }} 条
            </p>
          </div>
          <div class="admin-actions">
            <UiButton type="button" variant="outline" size="sm" :disabled="busy" @click="editFiles">调整文件</UiButton>
            <a v-if="isSample" :href="sampleDownload" :download="sampleFilename" class="import-download">下载示例清单</a>
            <UiButton v-else type="button" size="sm" :disabled="busy" @click="upload(true)">
              {{ busy ? '正在入库…' : '确认入库' }}
            </UiButton>
          </div>
        </header>
        <ul class="import-preview-grid" tabindex="0" aria-label="预检案例">
          <li v-for="item in result.cases" :key="item.externalId" class="import-preview-tile">
            <img v-if="item.coverUrl || (item.cover && previews[item.cover])"
                 :src="item.coverUrl ?? (item.cover ? previews[item.cover] : undefined)"
                 :alt="item.title" width="240" height="150" loading="lazy" referrerpolicy="no-referrer">
            <div class="import-preview-copy">
              <h3>
                <span>{{ item.title }}</span>
                <UiBadge v-if="item.duplicate" variant="warning">重复</UiBadge>
                <AdminCaseStatus v-else :status="item.status" />
              </h3>
              <p class="import-help">{{ item.imageCount }} 张图 · {{ item.license ?? '待补授权' }}</p>
              <p class="import-prompt">{{ item.prompt }}</p>
              <div class="admin-actions">
                <a :href="item.sourceUrl" target="_blank" rel="noopener noreferrer">原始来源</a>
                <a v-if="item.evidenceUrl" :href="item.evidenceUrl" target="_blank" rel="noopener noreferrer">授权依据</a>
              </div>
            </div>
          </li>
        </ul>
      </template>

      <template v-else>
        <header class="import-upload-header">
          <h2 ref="stepHeading" tabindex="-1">上传新批次</h2>
          <p class="import-help">支持版本 1 清单</p>
        </header>
        <div class="import-upload-grid">
          <InspiraFileUpload id="import-manifest" :model-value="manifests" :icon="FileJson" required
                             title="选择或拖入 manifest.json 清单" description="UTF-8 JSON，最大 3 MiB"
                             accept=".json" :disabled="busy" @update:model-value="setManifest" @invalid="problem = $event" />
          <InspiraFileUpload id="import-images" :model-value="images" :icon="ImagePlus" multiple
                             title="选择或拖入本地图片" description="JPG / PNG，远程图片可跳过"
                             accept=".jpg,.jpeg,.png" :disabled="busy" @update:model-value="setImages" @invalid="problem = $event" />
        </div>
        <div v-if="manifest || images.length" class="import-upload-actions admin-actions">
          <UiButton v-if="images.length" type="button" variant="ghost" size="sm" :disabled="busy" @click="setImages([])">
            清除本地图片
          </UiButton>
          <UiButton v-if="manifest" type="button" size="sm" :disabled="busy" @click="upload(false)">
            <FileCheck2 aria-hidden="true" />
            {{ busy ? '正在校验…' : '校验并预览' }}
          </UiButton>
        </div>
      </template>

      <p v-if="problem" class="admin-error import-problem" role="alert">{{ problem }}</p>
    </UiCard>

    <UiCard class="admin-list-panel import-history" :aria-busy="listStatus === 'pending'">
      <header class="import-history-header">
        <h2>导入历史记录</h2>
        <p class="import-help">支持按批次追溯来源与去重统计</p>
      </header>
      <UiTable v-if="batches?.items.length && !listError" label="导入历史记录" class="import-history-table">
        <template #header>
          <ShadcnTableRow>
            <ShadcnTableHead scope="col">批次编号</ShadcnTableHead>
            <ShadcnTableHead scope="col">批次来源</ShadcnTableHead>
            <ShadcnTableHead scope="col">新增导入</ShadcnTableHead>
            <ShadcnTableHead scope="col">重复跳过</ShadcnTableHead>
            <ShadcnTableHead scope="col">操作人</ShadcnTableHead>
            <ShadcnTableHead scope="col">导入时间</ShadcnTableHead>
            <ShadcnTableHead scope="col">状态</ShadcnTableHead>
          </ShadcnTableRow>
        </template>
        <ShadcnTableRow v-for="batch in batches.items" :key="batch.id">
          <th scope="row" class="import-batch-id">#{{ batch.id }}</th>
          <ShadcnTableCell class="font-medium">{{ batch.sourceName }}</ShadcnTableCell>
          <ShadcnTableCell>+{{ batch.importedCases }} 条</ShadcnTableCell>
          <ShadcnTableCell class="import-record-detail">{{ batch.totalCases - batch.importedCases }}</ShadcnTableCell>
          <ShadcnTableCell class="import-record-detail">{{ batch.createdBy }}</ShadcnTableCell>
          <ShadcnTableCell class="import-record-detail">
            <time :datetime="batch.createdAt">{{ formatAdminTime(batch.createdAt) }}</time>
          </ShadcnTableCell>
          <ShadcnTableCell>
            <UiBadge :variant="batch.complete ? 'success' : 'warning'" class="import-history-status">
              <span class="import-status-dot" aria-hidden="true" />
              {{ batch.complete ? '已完成' : '处理中' }}
            </UiBadge>
          </ShadcnTableCell>
        </ShadcnTableRow>
      </UiTable>
      <AdminEmptyState v-else-if="listError" title="导入记录加载失败" role="alert">
        <UiButton type="button" variant="outline" size="sm" @click="refresh()">重试</UiButton>
      </AdminEmptyState>
      <AdminLoading v-else-if="!batches" label="正在加载导入记录" :columns="7" />
      <AdminEmptyState v-else :icon="History" title="暂无导入记录" />
      <UiPagination v-if="batches?.total && !listError" :page="batches.page" :page-size="batches.pageSize" :total="batches.total"
                    :busy="listStatus === 'pending'" :page-sizes="[6, 12]" @page="options.page = $event"
                    @page-size="options = { page: 1, pageSize: $event }" />
    </UiCard>
  </div>
</template>

<style scoped>
.import-page { height: 100%; }

.import-stepbar,
.import-flow {
  flex: none;
}

.import-stepbar {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  min-height: 54px;
  gap: 10px 14px;
  padding: 10px 16px;
}

.import-steps,
.import-steps li {
  display: flex;
  align-items: center;
}

.import-steps {
  flex-wrap: wrap;
  gap: 8px clamp(10px, 1.4vw, 20px);
  color: var(--muted-foreground);
  font-size: 12px;
}

.import-steps li {
  gap: 8px;
  white-space: nowrap;
}

.import-steps li + li::before {
  inline-size: clamp(12px, 4vw, 56px);
  block-size: 1px;
  margin-inline-end: clamp(2px, 0.8vw, 12px);
  background: var(--border);
  content: "";
}

.import-steps [aria-current='step'] {
  color: var(--foreground);
  font-weight: 650;
}

.import-step-number {
  display: grid;
  place-items: center;
  inline-size: 20px;
  block-size: 20px;
  border: 1px solid var(--border);
  border-radius: 50%;
  font-size: 11px;
  font-variant-numeric: tabular-nums;
}

[aria-current='step'] .import-step-number {
  border-color: var(--primary);
  color: var(--primary-foreground);
  background: var(--primary);
}

.import-flow { padding: 16px; }

.import-upload-header,
.import-preview-header,
.import-history-header {
  display: flex;
  flex-wrap: wrap;
  align-items: baseline;
  justify-content: space-between;
  gap: 4px 12px;
}

.import-help,
.import-preview-summary p,
.import-completion p {
  color: var(--muted-foreground);
  font-size: 12px;
}

.import-upload-header > .import-help,
.import-history-header > .import-help { font-size: 11px; }

.import-upload-grid {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(min(100%, 280px), 1fr));
  gap: 14px;
  margin-block-start: 13px;
}

.import-upload-actions {
  justify-content: flex-end;
  margin-block-start: 12px;
}

.import-problem {
  margin-block-start: 12px;
  font-size: 13px;
}

.import-preview-header {
  align-items: center;
  padding-block-end: 12px;
  border-block-end: 1px solid var(--border);
}

.import-preview-summary {
  flex: 1 1 190px;
  min-width: 0;
  overflow-wrap: anywhere;
}

.import-result-icon {
  display: grid;
  flex: none;
  place-items: center;
  inline-size: 36px;
  block-size: 36px;
  border-radius: 9px;
  color: var(--admin-green-fg);
  background: var(--admin-green-bg);
}

.import-preview-grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 12px;
  max-block-size: min(38vh, 26rem);
  overflow: auto;
  margin-block-start: 12px;
}

.import-preview-tile {
  overflow: hidden;
  border: 1px solid var(--border);
  border-radius: 10px;
  background: var(--background);
}

.import-preview-tile img {
  display: block;
  inline-size: 100%;
  block-size: 110px;
  background: var(--muted);
  object-fit: cover;
}

.import-preview-copy { padding: 10px; font-size: 12px; }

.import-preview-copy h3 {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 4px 8px;
  font-size: 13px;
  font-weight: 650;
  overflow-wrap: anywhere;
}

.import-preview-copy a,
.import-download {
  color: var(--muted-foreground);
  font-size: 12px;
  text-decoration: underline;
  text-underline-offset: 3px;
}

.import-preview-copy a:hover,
.import-download:hover { color: var(--foreground); }

.import-completion {
  display: grid;
  justify-items: center;
  gap: 6px;
  padding: 12px;
  text-align: center;
}

.import-completion .import-result-icon { border-radius: 50%; }
.import-completion .admin-actions { margin-block-start: 6px; }

.import-history { flex: 1 1 0; }

.import-history-header {
  flex: none;
  align-items: center;
  min-height: 39px;
  padding: 8px 16px;
  border-block-end: 1px solid var(--border);
}

.import-history :deep(.ui-table-scroll) {
  flex: 1;
  min-block-size: 0;
  overflow: auto;
}

.import-history :deep(.ui-pagination) { flex: none; }
.import-history :deep(.admin-empty) { flex: 1; align-content: center; }

.import-history :deep(.import-history-table) {
  min-width: 640px;
  border-collapse: separate;
  border-spacing: 0;
  font-size: 13px;
  font-variant-numeric: tabular-nums;
}

.import-history :deep(thead) {
  position: sticky;
  inset-block-start: 0;
  z-index: 2;
}

.import-history :deep(.import-history-table :is(th, td)) {
  min-width: 0;
  padding: 9px 12px;
  border-block-end: 1px solid color-mix(in srgb, var(--border) 58%, transparent);
  white-space: nowrap;
}

.import-history :deep(.import-history-table thead th) {
  block-size: 38px;
  background: var(--background);
  font-size: 11px;
}

.import-history :deep(thead th:nth-child(1)) { width: 18.7%; }
.import-history :deep(thead th:nth-child(2)) { width: 17%; }
.import-history :deep(thead th:nth-child(3)) { width: 10.2%; }
.import-history :deep(thead th:nth-child(4)) { width: 9.3%; }
.import-history :deep(thead th:nth-child(5)) { width: 12.3%; }
.import-history :deep(thead th:nth-child(7)) { width: 9%; }

.import-history :deep(.import-history-table tbody tr:last-child > *) { border-block-end: 0; }

.import-history :deep(.import-history-table tr > :first-child) {
  position: sticky;
  inset-inline-start: 0;
  padding-inline-start: 16px;
}

.import-history :deep(.import-batch-id) {
  inset-block-start: auto;
  z-index: 1;
  color: var(--muted-foreground);
  background: var(--card);
  font-family: ui-monospace, monospace;
  font-size: 12px;
  font-weight: 400;
}

.import-history :deep(tr:hover .import-batch-id) { background: var(--admin-row-hover); }

.import-history :deep(.import-history-table tr > :last-child) {
  padding-inline-end: 16px;
  text-align: end;
}

.import-record-detail { color: var(--muted-foreground); }

.import-history-status { border-radius: 999px; }

.import-status-dot {
  inline-size: 6px;
  block-size: 6px;
  border-radius: 50%;
  background: currentColor;
}

@media (max-width: 900px) {
  .import-preview-grid { grid-template-columns: repeat(2, minmax(0, 1fr)); }
}

@media (max-width: 520px) {
  .import-steps li + li::before { display: none; }
  .import-preview-grid { grid-template-columns: minmax(0, 1fr); }
}
</style>

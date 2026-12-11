<script setup lang="ts">
import { Check, FileCheck2, FileJson, ImagePlus, Link2 } from '@lucide/vue'
import type { AdminImportBatch, CaseStatus } from '~/types/admin'

type Batch = AdminImportBatch & { complete: boolean }

/**
 * 后台素材批量导入页面。
 * 实现“上传清单与图片 → 服务端校验与重复预检 → 确认幂等入库”三步向导，并联动下方导入历史列表。
 */
interface Preview {
  /** 本批导入清单声明的来源名称 */
  sourceName: string
  /** 服务端校验通过并解析出的待入库案例预览列表 */
  cases: {
    /** 来源平台内的外部唯一标识 */
    externalId: string
    /** 案例标题 */
    title: string
    /** 来源页面链接 */
    sourceUrl: string
    /** 版权许可声明 */
    license: string | null
    /** 授权证明链接 */
    evidenceUrl: string | null
    /** 提示词预览文本 */
    prompt: string
    /** 本地上传图片中的封面文件名 */
    cover: string | null
    /** 远程封面图 URL */
    coverUrl: string | null
    /** 案例包含的图片数量 */
    imageCount: number
    /** 预计入库后的初始审核状态 */
    status: CaseStatus
    /** 是否与库中既有记录重复（重复项将在入库时跳过） */
    duplicate: boolean
  }[]
}

definePageMeta({ layout: 'admin', middleware: 'admin-auth' })
useSeoMeta({ title: '素材导入', robots: 'noindex' })

const steps = ['上传文件', '校验预览', '确认入库']
const { mutate } = useAdminAuth()
const historyRef = ref<{ refreshFirstPage: () => Promise<void> }>()
const manifests = shallowRef<File[]>([])
const manifest = computed(() => manifests.value[0])
const images = shallowRef<File[]>([])
const previews = shallowRef<Record<string, string>>({})
const result = shallowRef<Preview>()
const completed = shallowRef<Batch>()
const busy = ref(false)
const xBatchOpen = ref(false)
const problem = ref('')
const step = computed(() => completed.value ? 3 : result.value ? 2 : 1)
const stepHeading = ref<HTMLElement>()
const duplicateCount = computed(() => result.value?.cases.filter(item => item.duplicate).length ?? 0)

/** 释放本地图片预览产生的 Blob Object URL，避免内存泄漏 */
function discardThumbnails() {
  for (const url of Object.values(previews.value)) URL.revokeObjectURL(url)
  previews.value = {}
}

/** 返回第一步重新调整上传文件并清除上次预检/完成态 */
function editFiles() {
  discardThumbnails()
  result.value = undefined
  completed.value = undefined
  problem.value = ''
}

/** 更新待上传的 manifest.json 清单文件列表 */
function setManifest(files: File[]) {
  manifests.value = files
  editFiles()
}

/** 更新待上传的本地配套图片文件列表 */
function setImages(files: File[]) {
  images.value = files
  editFiles()
}

/** 清空所有已选文件与导入状态以开启新批次 */
function reset() {
  setManifest([])
  setImages([])
}

watch(step, () => stepHeading.value?.focus(), { flush: 'post' })

onBeforeUnmount(discardThumbnails)

/** 提交 manifest 与本地图片到后端执行预检（commit=false）或正式入库（commit=true） */
async function upload(commit: boolean) {
  if (!manifest.value || busy.value || (commit && !result.value)) return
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
      await Promise.allSettled([refreshNuxtData('admin-shell-counts'), historyRef.value?.refreshFirstPage()])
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
  <div class="admin-page-stack admin-table-page import-page">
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
      <UiButton type="button" variant="outline" size="sm" :disabled="busy" aria-haspopup="dialog" @click="xBatchOpen = true">
        <Link2 aria-hidden="true" /> 批量导入 X 帖子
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
            <UiButton type="button" size="sm" :disabled="busy" @click="upload(true)">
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

    <AdminImportHistory ref="historyRef" />
    <AdminXPostBatchImport v-if="xBatchOpen" v-model:open="xBatchOpen" @published="refreshNuxtData('admin-shell-counts')" />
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
.import-preview-header {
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

.import-upload-header > .import-help { font-size: 11px; }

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

.import-preview-copy a {
  color: var(--muted-foreground);
  font-size: 12px;
  text-decoration: underline;
  text-underline-offset: 3px;
}

.import-preview-copy a:hover { color: var(--foreground); }

.import-completion {
  display: grid;
  justify-items: center;
  gap: 6px;
  padding: 12px;
  text-align: center;
}

.import-completion .import-result-icon { border-radius: 50%; }
.import-completion .admin-actions { margin-block-start: 6px; }

@media (max-width: 900px) {
  .import-preview-grid { grid-template-columns: repeat(2, minmax(0, 1fr)); }
}

@media (max-width: 520px) {
  .import-steps li + li::before { display: none; }
  .import-preview-grid { grid-template-columns: minmax(0, 1fr); }
}
</style>

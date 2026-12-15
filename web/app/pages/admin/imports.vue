<script setup lang="ts">
/**
 * 后台素材批量导入页面。
 * 实现“上传清单与图片 → 服务端校验与重复预检 → 确认幂等入库”三步向导，并联动下方导入历史列表。
 */
import { Check, FileCheck2, FileJson, ImagePlus, Link2, Undo2 } from '@lucide/vue'
import { StepperIndicator, StepperItem, StepperRoot, StepperTitle, useToastManager } from 'reka-ui'
import type { AdminImportBatch } from '~/types/admin'

type Batch = AdminImportBatch & { complete: boolean; previousImportedCases?: number }
type ManifestImage = { file?: string; url?: string }
type Manifest = { cases: { images: ManifestImage[] }[] }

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
    /** 是否与库中既有记录重复（重复项将在入库时跳过） */
    duplicate: boolean
  }[]
}

definePageMeta({ layout: 'admin', middleware: 'admin-auth' })
useSeoMeta({ title: '素材导入', robots: 'noindex' })

const steps = ['上传文件', '校验预览', '确认入库']
const maxImportCases = 1000
const maxManifestMiB = 3
const { mutate } = useAdminAuth()
const historyRef = ref<{ refreshFirstPage: () => Promise<void> }>()
const manifests = shallowRef<File[]>([])
const manifest = computed(() => manifests.value[0])
const images = shallowRef<File[]>([])
const previews = shallowRef<Record<string, string>>({})
const result = shallowRef<Preview & { original: Manifest }>()
const publish = ref(true)
const removed = shallowRef<string[]>([])
const completed = shallowRef<Batch>()
const busy = ref(false)
const xBatchOpen = ref(false)
const { add: notify } = useToastManager()
const step = computed(() => completed.value ? 3 : result.value ? 2 : 1)
const stepHeading = ref<HTMLElement>()
const previewPage = ref(1)
const previewGrid = useTemplateRef<HTMLElement>('previewGrid')
const fittedSize = ref(16)
const manualSize = ref<number>()
const previewSize = computed(() => manualSize.value ?? fittedSize.value)
// 按网格实际宽高排整行，选择更多条目时保持卡片尺寸，仅在网格内滚动。
const rowHeight = useAdminGalleryFit(previewGrid, {
  paused: () => false,
  minHeight: () => 236,
  maxRows: 6,
  onFit(size) {
    fittedSize.value = size
    if (manualSize.value && manualSize.value <= size) manualSize.value = undefined
  },
})
const previewSizes = computed(() => [fittedSize.value, ...[24, 48, 96].filter(size => size > fittedSize.value)])
// 预检按清单顺序返回，来源编号在批次内唯一。整组过滤，撤销后恢复原始位置和全部配图。
const pending = computed(() => {
  const batch = result.value
  if (!batch) return []
  const excluded = new Set(removed.value)
  return batch.cases.map((item, index) => ({
    ...item,
    entry: batch.original.cases[index]!,
  })).filter(item => !excluded.has(item.externalId))
})
const duplicateCount = computed(() => pending.value.filter(item => item.duplicate).length)
const newCount = computed(() => pending.value.length - duplicateCount.value)
const previewCases = computed(() => {
  const start = (previewPage.value - 1) * previewSize.value
  return pending.value.slice(start, start + previewSize.value).map(item => ({
    ...item,
    sources: item.entry.images.map(image => image.url || previews.value[image.file!] || ''),
  }))
})
watch(() => pending.value.length, count => {
  previewPage.value = Math.min(previewPage.value, Math.max(1, Math.ceil(count / previewSize.value)))
})
watch(previewSize, (size, previous) => {
  previewPage.value = Math.floor((previewPage.value - 1) * previous / size) + 1
})
watch([previewPage, previewSize], () => previewGrid.value?.scrollTo(0, 0), { flush: 'post' })

/** 释放本地图片预览产生的 Blob Object URL，避免内存泄漏 */
function discardThumbnails() {
  for (const url of Object.values(previews.value)) URL.revokeObjectURL(url)
  previews.value = {}
}

/** 返回第一步重新调整上传文件并清除上次预检/完成态 */
function editFiles() {
  previewPage.value = 1
  removed.value = []
  publish.value = true
  discardThumbnails()
  result.value = undefined
  completed.value = undefined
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

/** 上传附件前先按案例数检查清单，组图只计一条，完整字段校验交给后端。 */
async function readManifest(file: File): Promise<Manifest | string> {
  if (file.size > maxManifestMiB * 1024 * 1024) return `清单超过 ${maxManifestMiB} MiB，请拆分后重试。`
  try {
    const data = JSON.parse(await file.text()) as Manifest
    if (!Array.isArray(data?.cases)) return '请选择案例库清单，根节点需包含 cases 数组。'
    if (!data.cases.length || data.cases.length > maxImportCases) {
      return `当前清单有 ${data.cases.length} 条案例，每批应包含 1–${maxImportCases} 条。`
    }
    return data
  } catch {
    return '无法读取清单，请检查文件是否为有效的 UTF-8 JSON。'
  }
}

/** 未编辑时保留原文件指纹。移除整组后只提交剩余案例及其引用的附件，共用文件仍需保留。 */
function importForm(file: File, commit: boolean) {
  const form = new FormData()
  let attachments = images.value
  if (commit && result.value && removed.value.length) {
    const cases = pending.value.map(item => item.entry)
    const used = new Set(cases.flatMap(entry => entry.images.map(image => image.file)))
    attachments = attachments.filter(image => used.has(image.name))
    const json = JSON.stringify({ ...result.value.original, cases })
    file = new File([json], file.name, { type: 'application/json' })
  }
  form.append('manifest', file)
  for (const image of attachments) form.append('images', image)
  if (commit) form.append('publish', String(publish.value))
  return form
}

/** 提交清单与本地图片到后端执行预检或正式入库。 */
async function upload(commit: boolean) {
  if (!manifest.value || busy.value || (commit && !newCount.value)) return
  busy.value = true
  try {
    const form = importForm(manifest.value, commit)
    if (commit) {
      completed.value = await mutate<Batch>('/api/admin/imports', 'POST', form)
      result.value = undefined
      removed.value = []
      notify({ status: 'success', title: '素材已入库' })
      discardThumbnails()
      await Promise.allSettled([refreshNuxtData('admin-shell-counts'), historyRef.value?.refreshFirstPage()])
    } else {
      const original = await readManifest(manifest.value)
      if (typeof original === 'string') {
        notify({ status: 'error', title: '素材校验失败', description: original })
        return
      }
      const preview = await mutate<Preview>('/api/admin/imports/preview', 'POST', form)
      result.value = { ...preview, original }
      discardThumbnails()
      previews.value = Object.fromEntries(images.value.map(file => [file.name, URL.createObjectURL(file)]))
    }
  } catch (error) {
    notify({ status: 'error', title: commit ? '入库失败' : '素材校验失败', description: adminErrorMessage(error, '请检查文件后重试。') })
  } finally {
    busy.value = false
  }
}
</script>

<template>
  <div class="admin-page-stack admin-table-page import-page">
    <div class="import-stepbar">
      <StepperRoot :model-value="step" class="import-steps" aria-label="导入步骤">
        <StepperItem v-for="(label, index) in steps" :key="label" v-slot="{ state }" :step="index + 1"
                     class="import-step" :completed="!!completed" :aria-current="step === index + 1 ? 'step' : undefined">
          <StepperIndicator as="span" class="import-step-number" aria-hidden="true">
            <Check v-if="state === 'completed'" :size="15" />
            <template v-else>{{ index + 1 }}</template>
          </StepperIndicator>
          <StepperTitle as="span">{{ label }}</StepperTitle>
        </StepperItem>
      </StepperRoot>
      <div class="import-actions">
        <UiButton type="button" variant="outline" size="sm" :disabled="busy" aria-haspopup="dialog" @click="xBatchOpen = true">
          <Link2 aria-hidden="true" /> 批量导入 X 帖子
        </UiButton>
        <template v-if="!result && !completed">
          <UiButton type="button" size="sm" :disabled="busy || !manifest" @click="upload(false)">
            <FileCheck2 aria-hidden="true" />
            {{ busy ? '正在校验…' : '校验并预览' }}
          </UiButton>
          <UiButton v-if="images.length" type="button" variant="outline" size="sm" :disabled="busy" @click="setImages([])">
            清除本地图片
          </UiButton>
        </template>
      </div>
    </div>

    <section class="import-flow" :class="{ previewing: result }">
      <template v-if="completed">
        <div class="import-completion">
          <span class="import-result-icon"><Check :size="18" aria-hidden="true" /></span>
          <h2 ref="stepHeading" tabindex="-1">{{ completed.previousImportedCases != null ? '该批次已处理' : '批次入库完成' }}</h2>
          <p v-if="completed.previousImportedCases != null" role="status">
            本次未重复导入。原批次 #{{ completed.id }} 新增 {{ completed.previousImportedCases }} 条案例，跳过 {{ completed.totalCases - completed.previousImportedCases }} 条重复记录。
          </p>
          <p v-else role="status">已{{ publish ? '发布' : '存为草稿' }} {{ completed.importedCases }} 条案例，跳过 {{ completed.totalCases - completed.importedCases }} 条重复记录。</p>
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
              {{ result.sourceName }} · 待导入 {{ newCount }} 条 · 重复跳过 {{ duplicateCount }} 条
              <span v-if="removed.length"> · 已移除 {{ removed.length }} 组</span>
            </p>
          </div>
          <div class="admin-actions">
            <UiButton v-if="removed.length" type="button" variant="outline" size="sm" :disabled="busy"
                      @click="removed = removed.slice(0, -1)">
              <Undo2 aria-hidden="true" /> 撤销移除
            </UiButton>
            <UiButton type="button" variant="outline" size="sm" :disabled="busy" @click="editFiles">调整文件</UiButton>
            <label class="flex items-center gap-2 text-sm">
              <ShadcnCheckbox v-model="publish" :disabled="busy || !newCount" />导入后立即发布
            </label>
            <UiButton type="button" size="sm" :disabled="busy || !newCount" @click="upload(true)">
              {{ busy ? '正在入库…' : publish ? '确认入库并发布' : '确认存为草稿' }}
            </UiButton>
          </div>
        </header>
        <div v-if="!pending.length" class="grid place-items-center text-muted-foreground" role="status">
          已移除全部案例，可撤销移除或调整文件。
        </div>
        <ul v-else ref="previewGrid" class="import-preview-grid" tabindex="0" aria-label="预检案例"
            :style="{ '--preview-row': rowHeight ? rowHeight + 'px' : undefined }">
          <li v-for="item in previewCases" :key="item.externalId" class="import-preview-tile">
            <AdminImportImages :sources="item.sources" :title="item.title" :busy="busy" :duplicate="item.duplicate"
                               @remove="removed = [...removed, item.externalId]">
              <dl class="reference-preview-facts">
                <dt>来源</dt>
                <dd><a :href="item.sourceUrl" target="_blank" rel="noopener noreferrer">查看原文 ↗</a></dd>
                <dt>授权</dt>
                <dd>
                  <a v-if="item.evidenceUrl" :href="item.evidenceUrl" target="_blank" rel="noopener noreferrer">{{ item.license || '授权依据' }} ↗</a>
                  <template v-else>{{ item.license || '待补授权' }}</template>
                </dd>
              </dl>
              <div class="reference-preview-prompt">
                <h4 class="mb-2 text-sm font-medium">提示词</h4>
                <p>{{ item.prompt }}</p>
              </div>
            </AdminImportImages>
          </li>
        </ul>
        <UiPagination v-if="pending.length" :page="previewPage" :page-size="previewSize" :total="pending.length"
                      :page-sizes="previewSizes" label="预检案例分页" :busy="busy" @page="previewPage = $event"
                      @page-size="manualSize = $event === fittedSize ? undefined : $event" />
      </template>

      <template v-else>
        <h2 ref="stepHeading" class="sr-only" tabindex="-1">上传新批次</h2>
        <div class="import-upload-grid">
          <InspiraFileUpload id="import-manifest" :model-value="manifests" :icon="FileJson" required
                             title="选择或拖入 manifest.json 清单"
                             :description="`UTF-8 JSON，最大 ${maxManifestMiB} MiB，每批最多 ${maxImportCases} 条案例`"
                             accept=".json" :disabled="busy" @update:model-value="setManifest" @invalid="notify({ status: 'error', title: $event })" />
          <InspiraFileUpload id="import-images" :model-value="images" :icon="ImagePlus" multiple
                             title="选择或拖入本地图片" description="JPG / PNG，远程图片可跳过"
                             accept=".jpg,.jpeg,.png" :disabled="busy" @update:model-value="setImages" @invalid="notify({ status: 'error', title: $event })" />
        </div>
      </template>

    </section>

    <AdminImportHistory v-show="!result" ref="historyRef" />
    <AdminXPostBatchImport v-if="xBatchOpen" v-model:open="xBatchOpen" @published="refreshNuxtData('admin-shell-counts'); historyRef?.refreshFirstPage()" />
  </div>
</template>

<style scoped>
.import-page { container-type: inline-size; }
.import-preview-header, .import-steps, .import-step {
  display: flex;
  align-items: center;
}
.import-preview-header {
  flex-wrap: wrap;
  justify-content: space-between;
  gap: var(--admin-gap);
}
.import-stepbar, .import-actions { display: flex; align-items: center; flex-wrap: wrap; gap: 12px; }
.import-actions { margin-inline-start: auto; }
.import-steps {
  flex: 1 0 min(100%, 360px);
  min-width: 0;
  height: var(--admin-control-height);
  overflow: hidden;
  border: 1px solid var(--border);
  border-radius: 8px;
  background: var(--muted);
  font-size: var(--admin-label);
  color: var(--muted-foreground);
}
.import-step {
  position: relative;
  flex: 1 1 0;
  height: 100%;
  justify-content: center;
  gap: .6em;
  background: var(--muted);
  font-weight: 500;
  white-space: nowrap;
}
/* 分隔箭头继承所在步骤的底色，随工具栏高度缩放。 */
.import-step:has(+ .import-step)::after {
  content: '';
  position: absolute;
  z-index: 1;
  right: 0;
  height: 75%;
  aspect-ratio: 1;
  transform: translateX(28%) rotate(45deg);
  background: inherit;
  border-top: 1px solid var(--border);
  border-right: 1px solid var(--border);
  pointer-events: none;
}
.import-step[data-state="active"] {
  background: var(--admin-blue-bg);
  color: var(--admin-blue-fg);
  font-weight: 650;
}
.import-step[data-state="completed"] {
  color: var(--admin-green-fg);
  background: var(--admin-green-bg);
}
.import-step-number {
  display: grid;
  place-items: center;
  width: 1.65em;
  aspect-ratio: 1;
  border-radius: 50%;
  background: var(--card);
  box-shadow: inset 0 0 0 1px var(--border);
  font-weight: 600;
  font-variant-numeric: tabular-nums;
}
.import-step[data-state="active"] .import-step-number {
  background: var(--primary);
  color: var(--primary-foreground);
  box-shadow: 0 0 0 3px var(--admin-control-glow);
}
.import-step[data-state="completed"] .import-step-number {
  background: var(--admin-green-bg);
  box-shadow: inset 0 0 0 1px color-mix(in srgb, currentColor 25%, transparent);
}
@media (prefers-reduced-motion: no-preference) {
  .import-step-number, .import-step { transition: background-color .2s, box-shadow .2s; }
}
.import-flow { display: grid; gap: var(--admin-gap, 1.25rem); }
.import-page > .import-flow.previewing {
  flex: 1 1 auto;
  min-height: 29rem;
  grid-template-rows: auto minmax(0,1fr) auto;
}
.import-preview-summary { flex: 1 1 20rem; min-width: 0; overflow-wrap: anywhere; }
.import-preview-header h2, .import-completion h2 { font-size: 1.2em; font-weight: 600; }
.import-preview-header p, .import-completion p { color: var(--muted-foreground); font-size: .93em; }
.import-preview-summary p { margin-top: .4em; }
.import-result-icon { color: var(--primary); }
.import-completion {
  display: grid;
  place-items: center;
  padding: clamp(1.5rem, 3dvh, 3rem);
  gap: .75em;
  background: var(--muted);
  border-radius: .85rem;
}
.import-completion .import-result-icon { display: grid; place-items: center; width: 2.5rem; height: 2.5rem; border: 2px solid; border-radius: 50%; }
.import-completion .admin-actions { margin-top: .6rem; }
.import-upload-grid { display: grid; grid-template-columns: repeat(2, minmax(0,1fr)); gap: var(--admin-gap, 1.25rem); }
.import-upload-grid :deep(.inspira-upload) { border-style: dashed; }
.import-upload-grid :deep(.upload-label) {
  position: relative;
  flex-direction: column;
  min-height: clamp(9rem, 18dvh, 17rem);
  height: 100%;
  text-align: center;
  gap: 1em;
}
.import-upload-grid :deep(.inspira-upload-icon) { position: static; color: var(--primary); background: none; box-shadow: none; border: none; }
.import-upload-grid :deep(.inspira-upload-icon svg) { width: 2em; height: 2em; }
.import-upload-grid :deep(.upload-tag) { top: 1rem; right: 1rem; padding: .18em .65em; font-size: .76em; }
.import-upload-grid :deep(.upload-tag-required) { background: color-mix(in srgb, var(--primary) 8%, transparent); color: var(--primary); }
.import-upload-grid :deep(.upload-copy) { width: 100%; gap: .45em; font-size: 1em; }
.import-upload-grid :deep(.upload-hint) { font-size: .92em; }
.import-preview-grid {
  min-height: 0;
  overflow: auto;
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(min(100%, clamp(178px, 9.5vw, 218px)), 1fr));
  grid-auto-rows: clamp(236px, var(--preview-row, 280px), 340px);
  align-content: start;
  gap: 16px;
}
.import-preview-tile { min-width: 0; min-height: 0; overflow: clip; }
@container (width < 680px) {
  .import-upload-grid { grid-template-columns: minmax(0, 1fr); }
  .import-stepbar, .import-actions { gap: .65em; }
  .import-actions { width: 100%; }
  .import-actions > button { flex: 1 0 auto; }
  .import-steps { flex-basis: 100%; }
  .import-steps { font-size: var(--admin-small); }
  .import-step { gap: .4em; }
}
@container (width < 340px) {
  .import-step:has(+ .import-step)::after { display: none; }
  .import-step + .import-step { border-left: 1px solid var(--border); }
}
</style>

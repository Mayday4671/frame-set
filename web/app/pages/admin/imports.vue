<script setup lang="ts">
import { Check, FileCheck2, FileJson, ImagePlus, Link2 } from '@lucide/vue'
import { useMediaQuery } from '@vueuse/core'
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
const previewPage = ref(1)
const twoRows = useMediaQuery('(min-width: 1400px) and (min-height: 1240px)')
const previewSize = computed(() => twoRows.value ? 8 : 4)
const previewCases = computed(() => {
  const start = (previewPage.value - 1) * previewSize.value
  return result.value?.cases.slice(start, start + previewSize.value) ?? []
})
watch(previewSize, (size, previous) => {
  previewPage.value = Math.floor((previewPage.value - 1) * previous / size) + 1
})
const duplicateCount = computed(() => result.value?.cases.filter(item => item.duplicate).length ?? 0)

/** 释放本地图片预览产生的 Blob Object URL，避免内存泄漏 */
function discardThumbnails() {
  for (const url of Object.values(previews.value)) URL.revokeObjectURL(url)
  previews.value = {}
}

/** 返回第一步重新调整上传文件并清除上次预检/完成态 */
function editFiles() {
  previewPage.value = 1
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
    <div class="import-stepbar">
      <ol class="import-steps" aria-label="导入步骤">
        <li v-for="(label, index) in steps" :key="label" :class="{ done: step > index + 1 }" :aria-current="step === index + 1 ? 'step' : undefined">
          <span class="import-step-number" aria-hidden="true">
            <Check v-if="step > index + 1" :size="16" />
            <template v-else>{{ index + 1 }}</template>
          </span>
          {{ label }}
        </li>
      </ol>
      <UiButton type="button" variant="outline" size="sm" :disabled="busy" aria-haspopup="dialog" @click="xBatchOpen = true">
        <Link2 aria-hidden="true" /> 批量导入 X 帖子
      </UiButton>
    </div>

    <section class="import-flow" :class="{ previewing: result }">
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
          <li v-for="item in previewCases" :key="item.externalId" class="import-preview-tile">
            <img v-if="item.coverUrl || (item.cover && previews[item.cover])"
                 :src="item.coverUrl ?? (item.cover ? previews[item.cover] : undefined)"
                 :alt="item.title" width="480" height="320" referrerpolicy="no-referrer">
            <div v-else class="import-placeholder"><FileJson class="size-8" aria-hidden="true" /> 纯提示词</div>
            <div class="import-preview-copy">
              <h3>
                <span class="truncate" :title="item.title">{{ item.title }}</span>
                <UiBadge v-if="item.duplicate" variant="warning">重复</UiBadge>
                <AdminCaseStatus v-else :status="item.status" />
              </h3>
              <p class="import-help">{{ item.imageCount }} 张图 · {{ item.license ?? '待补授权' }}</p>
              <p class="import-prompt" tabindex="0">{{ item.prompt }}</p>
              <div class="admin-actions">
                <a :href="item.sourceUrl" target="_blank" rel="noopener noreferrer">原始来源</a>
                <a v-if="item.evidenceUrl" :href="item.evidenceUrl" target="_blank" rel="noopener noreferrer">授权依据</a>
              </div>
            </div>
          </li>
        </ul>
        <UiPagination :page="previewPage" :page-size="previewSize" :total="result.cases.length" :page-sizes="[]" label="预检案例分页" :busy="busy" @page="previewPage = $event" />
      </template>

      <template v-else>
        <h2 ref="stepHeading" class="sr-only" tabindex="-1">上传新批次</h2>
        <div class="import-upload-grid">
          <InspiraFileUpload id="import-manifest" :model-value="manifests" :icon="FileJson" required
                             title="选择或拖入 manifest.json 清单" description="UTF-8 JSON，最大 3 MiB"
                             accept=".json" :disabled="busy" @update:model-value="setManifest" @invalid="problem = $event" />
          <InspiraFileUpload id="import-images" :model-value="images" :icon="ImagePlus" multiple
                             title="选择或拖入本地图片" description="JPG / PNG，远程图片可跳过"
                             accept=".jpg,.jpeg,.png" :disabled="busy" @update:model-value="setImages" @invalid="problem = $event" />
        </div>
        <div class="import-upload-actions admin-actions">
          <span class="import-help mr-auto">支持版本 1 清单</span>
          <UiButton v-if="images.length" type="button" variant="ghost" size="sm" :disabled="busy" @click="setImages([])">
            清除本地图片
          </UiButton>
          <UiButton type="button" size="sm" :disabled="busy || !manifest" @click="upload(false)">
            <FileCheck2 aria-hidden="true" />
            {{ busy ? '正在校验…' : '校验并预览' }}
          </UiButton>
        </div>
      </template>

      <p v-if="problem" class="admin-error import-problem" role="alert">{{ problem }}</p>
    </section>

    <AdminImportHistory v-show="!result" ref="historyRef" />
    <AdminXPostBatchImport v-if="xBatchOpen" v-model:open="xBatchOpen" @published="refreshNuxtData('admin-shell-counts'); historyRef?.refreshFirstPage()" />
  </div>
</template>

<style scoped>
.import-page { container-type: inline-size; }
.import-stepbar, .import-preview-header, .import-steps, .import-steps li {
  display: flex;
  align-items: center;
  gap: var(--admin-gap, 1.25rem);
}
.import-stepbar, .import-preview-header { flex-wrap: wrap; justify-content: space-between; }
.import-steps {
  justify-content: center;
  flex: 1 1 32rem;
  padding: .85em 1em;
  border-radius: .7rem;
  background: var(--muted);
  color: var(--muted-foreground);
}
.import-steps li { gap: .6em; font-weight: 500; white-space: nowrap; }
.import-steps li + li::before {
  content: '';
  width: clamp(2rem, 6vw, 9rem);
  height: 1px;
  margin-inline-end: calc(var(--admin-gap, 1.25rem) - .6em);
  background: var(--border);
}
.import-steps [aria-current], .import-steps .done { color: var(--primary); }
.import-step-number {
  display: grid;
  place-items: center;
  width: 1.8em;
  height: 1.8em;
  border: 1px solid var(--border);
  border-radius: 50%;
  background: var(--card);
  font-size: .9em;
}
:is([aria-current], .done) > .import-step-number {
  background: var(--primary);
  border-color: var(--primary);
  color: var(--primary-foreground);
}
.import-flow { display: grid; gap: var(--admin-gap, 1.25rem); }
.import-page > .import-flow.previewing {
  flex: 1 1 auto;
  min-height: 29rem;
  grid-template-rows: auto minmax(0,1fr) auto;
}
.import-preview-summary { flex: 1 1 20rem; min-width: 0; overflow-wrap: anywhere; }
.import-preview-header h2, .import-completion h2 { font-size: 1.2em; font-weight: 600; }
.import-preview-header p, .import-completion p, .import-help { color: var(--muted-foreground); font-size: .93em; }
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
  grid-template-columns: repeat(4, minmax(0, 1fr));
  grid-auto-rows: minmax(21rem, 1fr);
  gap: var(--admin-gap, 1.25rem);
}
.import-preview-tile { display: grid; grid-template-rows: minmax(0, 1fr) auto; gap: 1em; }
.import-preview-tile > img, .import-placeholder { width: 100%; height: 100%; border-radius: .85rem; object-fit: contain; background: var(--muted); }
.import-placeholder { display: grid; justify-items: center; align-content: center; gap: .75rem; color: var(--muted-foreground); }
.import-preview-copy { display: grid; gap: .65em; min-width: 0; }
.import-preview-copy h3 { display: flex; align-items: center; justify-content: space-between; gap: .6em; min-width: 0; font-weight: 600; }
.import-preview-copy .admin-actions { justify-content: flex-start; gap: 1.5rem; font-size: .92em; color: var(--primary); }
.import-preview-copy a:hover { text-decoration: underline; }
.import-prompt { margin: 0; height: 3.3em; line-height: 1.65; overflow: auto; white-space: pre-wrap; overflow-wrap: anywhere; font-size: .93em; }
@container (width < 960px) { .import-preview-grid { grid-template-columns: repeat(2, minmax(0, 1fr)); } }
@container (width < 680px) {
  .import-upload-grid, .import-preview-grid { grid-template-columns: minmax(0, 1fr); }
  .import-steps { gap: .75rem; font-size: .85rem; flex-wrap: wrap; }
  .import-steps li + li::before { display: none; }
}
</style>

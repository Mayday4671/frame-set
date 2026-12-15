<script setup lang="ts">
/** 维护参考图库的筛选、分页、素材编辑、导入及批量操作。 */
import { Download, LayoutGrid, Link2, List, Minus, Pencil, Plus, RotateCcw, Trash2, UploadCloud } from '@lucide/vue'
import { useToastManager } from 'reka-ui'
import type { AdminPage } from '~/types/admin'
import type { ReferenceFacets, ReferenceImportResult, ReferenceInput, ReferenceItem, ReferenceLibrary } from '~/types/reference'

definePageMeta({
  layout: 'admin',
  middleware: 'admin-auth',
  key: route => String(route.params.library),
  validate: route => referenceLibraries.some(item => item.key === route.params.library),
})
const library = useRoute().params.library as ReferenceLibrary
const libraryName = getReferenceLibrary(library).navLabel
useSeoMeta({ title: libraryName, robots: 'noindex' })
const endpoint = '/api/admin/references'
const publication = ref('_all')
const { data: facets, error: facetError, refresh: refreshFacets } = useAdminRead<ReferenceFacets>(endpoint + '/facets', { library })
const { selected: filterValues, groups: filterGroups, query: filterQuery, active, matchesImage } = useReferenceFilters(library, facets)
function coverIndex(item: ReferenceItem) {
  return Math.max(0, item.images.findIndex(matchesImage))
}
const search = ref('')
const q = ref('')
const page = ref(1)
const gallery = ref(true)
const fittedGallerySize = ref(16)
const manualGallerySize = ref<number>()
const gallerySizes = computed(() => [...new Set([fittedGallerySize.value, 24, 48])])
const tableSize = ref(15)
const pageSize = computed(() => gallery.value ? manualGallerySize.value ?? fittedGallerySize.value : tableSize.value)
const detail = shallowRef<ReferenceItem>()
const galleryList = useTemplateRef<HTMLElement>('gallery-list')
const autoPageSize = ref(true)
const hasFilters = computed(() => !!(search.value || q.value || publication.value !== '_all' || active.value))
const filters = computed(() => ({
  q: q.value, library, ...filterQuery.value,
  published: publication.value === '_all' ? undefined : publication.value,
}))
const { data, status, error: readError, refresh } = useAdminRead<AdminPage<ReferenceItem>>(endpoint, () => ({ ...filters.value, page, pageSize }))
const checked = reactive(new Set<number>())
const rows = computed(() => data.value?.items ?? [])
const selected = computed(() => rows.value.filter(item => checked.has(item.id)))
const allChecked = computed(() => selected.value.length === 0 ? false : selected.value.length === rows.value.length ? true : 'indeterminate')
const canPublish = computed(() => selected.value.filter(item => !item.published))
const canWithdraw = computed(() => selected.value.filter(item => item.published))
const rowHeight = useAdminGalleryFit(galleryList, {
  paused: () => !!checked.size,
  minHeight: () => 215,
  maxRows: 4,
  onFit(size) {
    if (size === fittedGallerySize.value) return
    if (!manualGallerySize.value) page.value = Math.floor((page.value - 1) * fittedGallerySize.value / size) + 1
    fittedGallerySize.value = size
  },
})
watch([filters, gallery, manualGallerySize, tableSize], () => { page.value = 1 })
watch([filters, page, pageSize], () => checked.clear())
watch([page, pageSize, filters], () => galleryList.value?.scrollTo(0, 0))
const { mutate } = useAdminAuth()
const { add: notify } = useToastManager()
const draft = ref<ReferenceInput>()
const editingId = ref<number>()
const editingImage = ref(0)
const deleteTargets = ref<ReferenceItem[]>([])
const busy = ref(false)
const { download, exporting } = useAdminExport()
const listBusy = computed(() => busy.value || status.value === 'pending')
const maxImportItems = 1000
const maxImportMiB = 24
const importOpen = ref(false)
const xImportOpen = ref(false)
const importFiles = shallowRef<File[]>([])
const manifest = ref<{ version: number; publish?: boolean; items: unknown[] }>()
const publishOnImport = ref(false)

/** 清空筛选条件并重置回第 1 页 */
function clearFilters() {
  search.value = ''
  q.value = ''
  publication.value = '_all'
  filterValues.value = {}
  page.value = 1
}

/** 切换单条参考素材的勾选状态 */
function checkRow(id: number, value: boolean | 'indeterminate') {
  if (value === true) checked.add(id)
  else checked.delete(id)
}

/** 切换当前页全选/取消全选状态 */
function checkPage(value: boolean | 'indeterminate') {
  checked.clear()
  if (value === true) for (const item of rows.value) checked.add(item.id)
}

/** 打开批量或单条删除确认弹窗 */
function confirmDelete(items: ReferenceItem[]) {
  deleteTargets.value = [...items]
}

/** 刷新参考素材列表，并在页码超出范围时对齐服务端返回的页码 */
async function refreshList() {
  await Promise.all([refresh(), refreshFacets()])
  if (data.value && data.value.page !== page.value) page.value = data.value.page
}

/** 导出当前筛选结果或勾选的参考素材 ZIP 包 */
function exportReferences(items?: ReferenceItem[]) {
  return download(endpoint + '/export', `frameset-references-${library}${items ? '-selection' : ''}.zip`,
    { ...filters.value, ids: items?.map(item => item.id).join(',') })
}

/** 初始化新增参考素材草稿并打开编辑弹窗 */
function create() {
  editingId.value = undefined
  editingImage.value = 0
  draft.value = {
    library,
    externalId: '', title: '', source: { key: '', name: '', url: '' }, sensitive: false, facets: [],
    images: [{ url: '', variant: library === 'pose' ? 'mannequin' : 'reference' }],
  }
}

/** 深拷贝待编辑参考素材并打开编辑弹窗 */
function edit(item: ReferenceItem, index = coverIndex(item)) {
  detail.value = undefined
  editingId.value = item.id
  editingImage.value = index
  const { id, published, ...input } = JSON.parse(JSON.stringify(item)) as ReferenceItem
  draft.value = input
}

/** 提交新建或更新参考素材的请求 */
async function save(body: ReferenceInput | FormData) {
  if (!draft.value || busy.value) return
  busy.value = true
  try {
    await mutate(editingId.value ? endpoint + '/' + editingId.value : endpoint, editingId.value ? 'PUT' : 'POST', body)
    draft.value = undefined
    notify({ status: 'success', title: '参考素材已保存' })
    await refreshList()
  } catch (error) {
    notify({ status: 'error', title: '保存素材失败', description: adminErrorMessage(error, '请检查填写内容。') })
  } finally {
    busy.value = false
  }
}

/** 批量发布或下架指定参考素材 */
async function setPublication(items: ReferenceItem[], published: boolean) {
  if (listBusy.value || !items.length) return
  busy.value = true
  const ids = items.map(item => item.id)
  try {
    const { updated } = await mutate<{ updated: number }>(endpoint + '/bulk-publication', 'PATCH', { ids, published })
    for (const id of ids) checked.delete(id)
    notify({ status: 'success', title: updated ? `已${published ? '发布' : '下架'} ${updated} 条素材` : '所选素材的状态已更新' })
    await refreshList()
  } catch (error) {
    notify({ status: 'error', title: '素材操作失败', description: adminErrorMessage(error) })
  } finally {
    busy.value = false
  }
}

/** 执行确认后的批量删除参考素材操作 */
async function remove() {
  if (!deleteTargets.value.length || busy.value) return
  busy.value = true
  const ids = deleteTargets.value.map(item => item.id)
  try {
    const { deleted } = await mutate<{ deleted: number }>(endpoint + '/bulk-delete', 'POST', { ids })
    for (const id of ids) checked.delete(id)
    deleteTargets.value = []
    notify({ status: 'success', title: deleted ? `已删除 ${deleted} 条素材` : '所选素材已删除' })
    await refreshList()
  } catch (error) {
    notify({ status: 'error', title: '素材操作失败', description: adminErrorMessage(error) })
  } finally {
    busy.value = false
  }
}

/** 重置导入表单状态并打开 JSON 导入弹窗 */
function showImport() {
  resetImportSelection()
  importOpen.value = true
}

function resetImportSelection(files: File[] = [], error = '') {
  importFiles.value = files
  manifest.value = undefined
  publishOnImport.value = false
  if (error) notify({ status: 'error', title: error })
}

/** 点击选择和拖入文件共用同一套清单校验 */
async function readImportFile(files: File[]) {
  const [file] = files
  if (!file) return
  resetImportSelection(files)
  try {
    if (file.size > maxImportMiB * 1024 * 1024) throw new Error(`文件超过 ${maxImportMiB} MiB，请拆成多个批次。`)
    const contents = await file.text()
    if (importFiles.value !== files || !importOpen.value) return
    const payload = JSON.parse(contents.replace(/^\uFEFF/, ''))
    if (payload?.version !== 1 || !Array.isArray(payload.items) || payload.items.length < 1 || payload.items.length > maxImportItems) {
      throw new Error(`请选择 v1 格式的 JSON 文件，每批应包含 1–${maxImportItems} 条素材。`)
    }
    manifest.value = payload
    publishOnImport.value = payload.publish === true
  } catch (error) {
    if (importFiles.value === files && importOpen.value) {
      notify({ status: 'error', title: error instanceof SyntaxError ? 'JSON 格式有误。' : (error as Error).message })
    }
  }
}

/** 将校验通过的参考素材 JSON 清单提交至后端入库 */
async function ingest() {
  if (!manifest.value || busy.value) return
  const payload = { ...manifest.value, publish: publishOnImport.value }
  busy.value = true
  try {
    const result = await mutate<ReferenceImportResult>(endpoint + '/import', 'POST', payload)
    importOpen.value = false
    notify({ status: 'success', title: '已导入 ' + result.processed + ' 条参考素材' })
    await refreshList()
  } catch (error) {
    notify({ status: 'error', title: '导入失败', description: adminErrorMessage(error, '请检查文件。') })
  } finally {
    busy.value = false
  }
}
</script>

<template>
  <div class="admin-page-stack admin-table-page">
    <h1 class="sr-only">{{ libraryName }}</h1>
    <div class="admin-filterbar reference-filters">
      <div class="reference-filter-controls">
        <InspiraHaloSearch v-model="search" appearance="toolbar" class="admin-search-field" label="搜索参考素材"
                           :maxlength="120" placeholder="搜索标题、来源或编号" :has-applied-query="!!q"
                           @submit="q = search.trim()" @clear="q = ''" />
        <UiSelect v-model="publication" label="发布状态筛选" size="sm" class="min-w-32"
                  :options="[{ value: '_all', label: '全部发布状态' }, { value: 'true', label: '已发布' }, { value: 'false', label: '未发布' }]" />
        <UiButton v-if="facetError" type="button" size="sm" variant="outline" @click="refreshFacets()">重新加载筛选</UiButton>
        <div v-else-if="filterGroups.length" class="reference-facets" role="group" aria-label="图库筛选">
          <UiSelect v-for="group in filterGroups" :key="group.key" :model-value="filterValues[group.key] ?? '_all'"
                    :label="group.label + '筛选'" :options="group.options" size="sm" class="w-full" lazy-options
                    @update:model-value="filterValues[group.key] = $event" />
        </div>
        <UiButton type="button" variant="outline" size="sm" :disabled="!hasFilters" @click="clearFilters">
          <RotateCcw aria-hidden="true" /> 清空筛选
        </UiButton>
      </div>
      <div class="admin-actions">
        <div class="admin-segments" role="group" aria-label="素材展示方式">
          <UiButton unstyled type="button" :aria-pressed="gallery" aria-label="画廊视图" title="画廊视图" @click="gallery = true">
            <LayoutGrid class="size-4" aria-hidden="true" />
          </UiButton>
          <UiButton unstyled type="button" :aria-pressed="!gallery" aria-label="表格视图" title="表格视图" @click="gallery = false">
            <List class="size-4" aria-hidden="true" />
          </UiButton>
        </div>
        <UiButton type="button" variant="outline" size="sm" :disabled="listBusy || exporting || !data?.total" @click="exportReferences()">
          <Download aria-hidden="true" /> {{ exporting ? '正在导出…' : '导出筛选结果' }}
        </UiButton>
        <UiButton type="button" variant="outline" size="sm" :disabled="busy" @click="showImport"><UploadCloud aria-hidden="true" /> 导入 JSON</UiButton>
        <UiButton v-if="library !== 'portrait'" type="button" variant="outline" size="sm" :disabled="busy" @click="xImportOpen = true">
          <Link2 aria-hidden="true" /> 从 X 导入
        </UiButton>
        <UiButton type="button" size="sm" :disabled="busy" @click="create"><Plus aria-hidden="true" /> 新增素材</UiButton>
      </div>
    </div>
    <UiCard :class="gallery ? 'admin-list-panel reference-gallery-panel' : 'admin-list-panel'" :aria-busy="status === 'pending'">
      <AdminEmptyState v-if="readError" title="参考素材加载失败">
        <UiButton type="button" variant="outline" @click="refresh()">重试</UiButton>
      </AdminEmptyState>
      <AdminLoading v-else-if="!data" label="正在加载参考素材" variant="table" :columns="6" />
      <AdminEmptyState v-else-if="!data.items.length" title="暂无符合条件的参考素材">
        <UiButton v-if="hasFilters" type="button" variant="outline" size="sm" @click="clearFilters">清空筛选</UiButton>
      </AdminEmptyState>
      <template v-else>
        <div v-if="selected.length" class="flex flex-wrap items-center gap-2 border-b border-border py-3" role="group" aria-label="参考素材批量操作">
          <ShadcnCheckbox v-if="gallery" :model-value="allChecked" :disabled="listBusy" aria-label="全选本页" @update:model-value="checkPage">
            <template v-if="allChecked === 'indeterminate'" #default><Minus class="size-3.5" aria-hidden="true" /></template>
          </ShadcnCheckbox>
          <span class="mr-1 min-w-16 text-xs text-muted-foreground tabular-nums" role="status">已选 {{ selected.length }} 条</span>
          <UiButton type="button" variant="outline" size="sm" :disabled="listBusy || !canPublish.length"
                    @click="setPublication(canPublish, true)">批量发布</UiButton>
          <UiButton type="button" variant="destructive-outline" size="sm" :disabled="listBusy || !canWithdraw.length"
                    @click="setPublication(canWithdraw, false)">批量下架</UiButton>
          <UiButton type="button" variant="destructive-outline" size="sm" :disabled="listBusy || !selected.length"
                    @click="confirmDelete(selected)"><Trash2 aria-hidden="true" /> 删除所选</UiButton>
          <UiButton type="button" variant="outline" size="sm" :disabled="listBusy || exporting || !selected.length"
                    @click="exportReferences(selected)"><Download aria-hidden="true" /> 导出所选</UiButton>
          <UiButton type="button" variant="outline" size="sm" :disabled="listBusy || !selected.length" @click="checkPage(false)">取消选择</UiButton>
        </div>
        <ul v-if="gallery" ref="gallery-list" class="admin-reference-grid" :aria-label="libraryName + '素材画廊'"
            :style="{ '--row-height': rowHeight ? rowHeight + 'px' : undefined }">
          <UiCard v-for="(item, index) in data.items" :key="item.id" as="li" class="reference-tile admin-media-card border-0"
                  :data-selected="checked.has(item.id)">
            <AdminMediaGlow />
            <div class="reference-cover" :data-library="library" :data-source="item.source.key">
              <button type="button" class="block size-full" :aria-label="'查看 ' + item.title" @click="detail = item">
                <UiImageReveal class="size-full">
                  <!-- 姿势图需要保留头脚，用同一缩略图延伸底色，前景保持清晰。 -->
                  <ReferencePicture v-if="library === 'pose'" :image="item.images[coverIndex(item)]" thumbnail alt="" aria-hidden="true"
                                    loading="lazy" class="pointer-events-none absolute inset-0 size-full scale-125 object-cover blur-xl" />
                  <ReferencePicture :image="item.images[coverIndex(item)]" thumbnail :alt="item.images[coverIndex(item)]?.alt || item.title"
                                    :loading="index < fittedGallerySize ? 'eager' : 'lazy'" class="reference-thumbnail relative size-full">
                    暂无图片
                  </ReferencePicture>
                </UiImageReveal>
              </button>
              <ShadcnCheckbox class="reference-check" :model-value="checked.has(item.id)" :disabled="listBusy"
                              :aria-label="'选择 ' + item.title" @update:model-value="checkRow(item.id, $event)" />
            </div>
            <div class="reference-heading">
              <button type="button" class="mr-auto truncate text-left font-semibold hover:text-primary" :title="item.title"
                      @click="detail = item">{{ item.title }}</button>
              <UiBadge v-if="item.sensitive" variant="warning">敏感</UiBadge>
            </div>
            <div class="reference-caption">
              <span class="truncate">{{ item.facets.map(tag => tag.label).join(' · ') || item.source.name }}</span>
              <span class="mr-auto shrink-0">· {{ item.images.length }}张</span>
              <UiBadge :variant="item.published ? 'success' : 'outline'">{{ item.published ? '已发布' : '未发布' }}</UiBadge>
            </div>
            <div class="reference-tile-footer">
              <span class="mr-auto truncate text-left text-muted-foreground" dir="rtl" :title="item.externalId"><bdi dir="ltr">{{ item.externalId }}</bdi></span>
              <UiButton unstyled type="button" @click="detail = item">详情</UiButton>
              <UiButton unstyled type="button" :disabled="listBusy" @click="edit(item)">编辑</UiButton>
            </div>
          </UiCard>
        </ul>
        <UiTable v-else :label="libraryName + '素材列表'" :class="autoPageSize && data.items.length === data.pageSize ? 'table-fill' : ''">
          <template #header>
            <ShadcnTableRow>
              <ShadcnTableHead scope="col" class="w-12 text-center">
                <ShadcnCheckbox :model-value="allChecked" :disabled="listBusy" aria-label="全选本页" class="align-middle"
                                @update:model-value="checkPage">
                  <template v-if="allChecked === 'indeterminate'" #default><Minus class="size-3.5" aria-hidden="true" /></template>
                </ShadcnCheckbox>
              </ShadcnTableHead>
              <ShadcnTableHead>素材</ShadcnTableHead>
              <ShadcnTableHead>来源</ShadcnTableHead>
              <ShadcnTableHead>图片</ShadcnTableHead>
              <ShadcnTableHead>状态</ShadcnTableHead>
              <ShadcnTableHead class="text-right">操作</ShadcnTableHead>
            </ShadcnTableRow>
          </template>
          <ShadcnTableRow v-for="item in data.items" :key="item.id" :data-state="checked.has(item.id) ? 'selected' : undefined">
            <ShadcnTableCell class="text-center">
              <ShadcnCheckbox :model-value="checked.has(item.id)" :disabled="listBusy" :aria-label="'选择 ' + item.title"
                              class="align-middle" @update:model-value="checkRow(item.id, $event)" />
            </ShadcnTableCell>
            <ShadcnTableCell>
              <button type="button" class="flex max-w-[24rem] items-center gap-2 text-left hover:text-primary" :disabled="listBusy" @click="detail = item">
                <ReferencePicture :image="item.images[coverIndex(item)]" thumbnail alt=""
                                  class="size-9 shrink-0 rounded-md bg-muted object-cover" loading="lazy" />
                <span class="min-w-0"><strong class="block truncate">{{ item.title }}</strong><small class="text-muted-foreground">{{ item.externalId }}</small></span>
              </button>
            </ShadcnTableCell>
            <ShadcnTableCell class="max-w-52 truncate" :title="item.source.name">{{ item.source.name }}</ShadcnTableCell>
            <ShadcnTableCell>{{ item.images.length }}</ShadcnTableCell>
            <ShadcnTableCell class="whitespace-nowrap">
              <UiBadge :variant="item.published ? 'success' : 'outline'">{{ item.published ? '已发布' : '未发布' }}</UiBadge>
              <UiBadge v-if="item.sensitive" variant="warning" class="ml-1">敏感</UiBadge>
            </ShadcnTableCell>
            <ShadcnTableCell class="text-right">
              <div class="inline-flex items-center gap-1.5">
                <UiButton type="button" size="sm" variant="outline" :disabled="listBusy" @click="edit(item)"><Pencil aria-hidden="true" /> 编辑</UiButton>
                <UiButton type="button" size="sm" :variant="item.published ? 'destructive-outline' : 'outline'" :disabled="listBusy"
                          @click="setPublication([item], !item.published)">{{ item.published ? '下架' : '发布' }}</UiButton>
                <UiButton type="button" size="icon" variant="destructive-outline" class="size-8" :disabled="listBusy" :aria-label="'删除 ' + item.title"
                          @click="confirmDelete([item])"><Trash2 aria-hidden="true" /></UiButton>
              </div>
            </ShadcnTableCell>
          </ShadcnTableRow>
        </UiTable>
        <UiPagination v-if="gallery" :page="data.page" :page-size="data.pageSize" :total="data.total" :page-sizes="gallerySizes"
                      :busy="listBusy" label="素材画廊分页" @page="page = $event"
                      @page-size="manualGallerySize = $event === fittedGallerySize ? undefined : $event" />
        <UiPagination v-else :page="data.page" :page-size="data.pageSize" :total="data.total"
                      :auto-fit="autoPageSize" fill-rows :fit-paused="selected.length > 0" :busy="listBusy" @page="page = $event"
                      @page-size="autoPageSize = false; tableSize = $event" @auto-size="autoPageSize = true; tableSize = $event" />
      </template>
    </UiCard>
    <AdminReferenceDetail v-if="detail" :item="detail" :initial-image="coverIndex(detail)" @edit="edit" @close="detail = undefined" />
    <AdminReferenceEditor v-if="draft" v-model="draft" :editing="Boolean(editingId)" :busy="busy"
                          :initial-image="editingImage" @save="save" @close="draft = undefined" />
    <AdminReferenceXImport v-if="xImportOpen && library !== 'portrait'" v-model:open="xImportOpen"
                           :library="library" @imported="refreshList" />
    <UiDialog :open="importOpen" title="导入参考素材" panel-class="max-w-xl"
              :description="`上传 v1 格式的 JSON，每批最多 ${maxImportItems} 条。素材按文件中的图库字段归类。导出的 ZIP 可解压后逐个上传。`"
              body-class="[scrollbar-width:none] overscroll-contain"
              :close-on-outside="false" :close-on-esc="!busy" @update:open="value => { if (!busy) importOpen = value }">
      <div class="admin-stack mt-4 pb-1">
        <InspiraFileUpload id="reference-import-file" :model-value="importFiles" title="选择或拖入 JSON 文件"
                           :description="`UTF-8 JSON，最大 ${maxImportMiB} MiB`" accept=".json" required :disabled="busy"
                           @update:model-value="readImportFile" @invalid="resetImportSelection([], $event)" />
        <p v-if="manifest" role="status" class="text-sm text-muted-foreground">已读取 {{ manifest.items.length }} 条素材</p>
        <div class="admin-check">
          <ShadcnCheckbox id="reference-import-publish" :model-value="publishOnImport" :disabled="busy"
                          @update:model-value="publishOnImport = $event === true" />
          <ShadcnLabel for="reference-import-publish">导入后立即发布</ShadcnLabel>
        </div>
      </div>
      <template #footer>
        <UiButton type="button" variant="outline" :disabled="busy" @click="importOpen = false">取消</UiButton>
        <UiButton type="button" :disabled="!manifest || busy" @click="ingest">{{ busy ? '正在导入…' : '开始导入' }}</UiButton>
      </template>
    </UiDialog>
    <UiDialog :open="deleteTargets.length > 0" :title="deleteTargets.length > 1 ? `删除 ${deleteTargets.length} 条参考素材` : '删除参考素材'"
              description="删除后会一并移除关联图片与标签，且无法撤销。" :close-on-esc="!busy" :close-on-outside="false"
              @update:open="value => { if (!value && !busy) deleteTargets = [] }">
      <p v-if="deleteTargets.length === 1" class="mt-4 text-sm">{{ deleteTargets[0]?.title }}</p>
      <template #footer>
        <UiButton type="button" variant="outline" :disabled="busy" @click="deleteTargets = []">取消</UiButton>
        <UiButton type="button" variant="destructive" :disabled="busy" @click="remove">确认删除</UiButton>
      </template>
    </UiDialog>
  </div>
</template>

<style scoped>
.reference-filters { border: 0; padding: 0; }
.reference-filter-controls { display: contents; }
.reference-filter-controls .admin-search-field {
  flex: 1 1 14rem;
  max-width: clamp(20rem, 20vw, 26rem);
}
.reference-facets {
  display: grid;
  grid-template-columns: 1.35fr;
  grid-auto-columns: 1fr;
  grid-auto-flow: column;
  flex: 1 1 37rem;
  min-width: 0;
  gap: 8px;
}
.reference-filters :deep([data-slot="select-value"]) { display: block; overflow: hidden; text-overflow: ellipsis; }
@container workspace (max-width: 1510px) {
  .reference-facets { order: 1; flex-basis: 100%; }
}
@container workspace (max-width: 650px) {
  .reference-facets { grid-auto-flow: row; grid-template-columns: repeat(2, minmax(0, 1fr)); }
}
.reference-filters > .admin-actions { margin-inline-start: auto; gap: 12px; }
.reference-filters :deep([data-slot="select-trigger"]),
.reference-filters .admin-segments {
  height: var(--admin-control-height);
  border-radius: 8px;
  font-size: var(--admin-label);
}
.reference-filters .admin-segments { padding: 3px; gap: 3px; }
.reference-filters .admin-segments button { height: 100%; padding-inline: .8em; }
.reference-gallery-panel { border: 0; border-radius: 0; background: transparent; box-shadow: none; }
.admin-reference-grid {
  display: grid;
  /* 最多 12 列 × 4 行，符合素材接口每页 48 条的上限。 */
  --tile-width: clamp(10.5rem, 10.5vw, 11.5rem);
  grid-template-columns: repeat(auto-fill, minmax(min(100%, max(var(--tile-width), 8%)), 1fr));
  grid-auto-rows: min(var(--row-height, 300px), 360px);
  align-content: start;
  gap: min(.9em, var(--admin-gap));
  min-height: 0;
  flex: 1;
  overflow: auto;
  overscroll-behavior: contain;
  margin-block-end: 1em;
}
.reference-tile {
  display: flex;
  flex-direction: column;
  min-width: 0;
  overflow: hidden;
  border-radius: 12px;
  font-size: var(--admin-label);
}
.reference-tile[data-selected=true] .reference-heading { color: var(--primary); }
.reference-cover {
  position: relative;
  flex: 1;
  min-height: 0;
  overflow: hidden;
}
.reference-cover :deep(img.reference-thumbnail) { object-fit: cover; }
.reference-cover[data-library="portrait"] :deep(img.reference-thumbnail) { object-position: 55% top; }
.reference-cover[data-library="pose"] :deep(img.reference-thumbnail) { object-fit: contain; }
/* 全身立绘有白底和透明底两种，统一衬底，保持头脚完整。 */
.reference-cover[data-source="ai-niang"] :deep(img.reference-thumbnail) {
  object-fit: contain;
  object-position: center;
  background: #fff;
}
.reference-cover :deep(.reference-check) {
  position: absolute;
  top: 8px;
  left: 8px;
  width: 18px;
  height: 18px;
  border-color: color-mix(in srgb, var(--muted-foreground) 45%, transparent);
  box-shadow: 0 1px 3px #0002;
}
.reference-cover :deep(.reference-check[data-state=unchecked]) { background: var(--card); }
.reference-heading, .reference-caption, .reference-tile-footer {
  display: flex;
  align-items: center;
  flex: none;
  gap: .5em;
  padding-inline: .625rem;
}
.reference-heading { margin-block: .45rem .2rem; }
.reference-tile :deep(.ui-badge) { flex: none; padding: .1em .35em; }
.reference-caption, .reference-tile-footer { font-size: var(--admin-small); }
.reference-caption { gap: .25em; color: var(--muted-foreground); }
.reference-tile-footer { gap: .75em; padding-block: .1rem .25rem; }
.reference-tile-footer button { color: var(--primary); flex: none; padding-block: .28em; }
.reference-tile-footer button:hover { text-decoration: underline; }
</style>

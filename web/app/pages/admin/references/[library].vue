<script setup lang="ts">
import { Download, LayoutGrid, List, Minus, Pencil, Plus, RotateCcw, Search, Trash2, UploadCloud } from '@lucide/vue'
import { useToastManager } from 'reka-ui'
import type { AdminPage } from '~/types/admin'
import type { ReferenceDictionaryOption, ReferenceImportResult, ReferenceInput, ReferenceItem, ReferenceLibrary } from '~/types/reference'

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
const facetKey = { pose: 'action', costume: 'style', portrait: 'hair-length' } as const
const group = referenceFacetGroups[library].find(option => option.key === facetKey[library])!
const facet = ref('_all')
const { data: dictionary, error: dictionaryError, refresh: retryDictionary } =
  useAdminRead<ReferenceDictionaryOption[]>(endpoint + '/dictionary/' + library + '/' + group.key)
const facetOptions = computed(() => [
  { value: '_all', label: '全部' + group.label },
  ...(dictionary.value ?? []).map(item => ({ value: item.key, label: item.name })),
])
const search = ref('')
const q = ref('')
const page = ref(1)
const gallery = ref(true)
const gallerySize = ref(4)
const tableSize = ref(15)
const pageSize = computed(() => gallery.value ? gallerySize.value : tableSize.value)
const detail = shallowRef<ReferenceItem>()
const galleryList = useTemplateRef<HTMLElement>('gallery-list')
const autoPageSize = ref(true)
const hasFilters = computed(() => !!(search.value || q.value || publication.value !== '_all' || facet.value !== '_all'))
const filters = computed(() => ({
  q: q.value, library,
  facet: facet.value === '_all' ? undefined : group.key + ':' + facet.value,
  published: publication.value === '_all' ? undefined : publication.value,
}))
const { data, status, error: readError, refresh } = useAdminRead<AdminPage<ReferenceItem>>(endpoint, () => ({ ...filters.value, page, pageSize }))
const checked = reactive(new Set<number>())
const rows = computed(() => data.value?.items ?? [])
const selected = computed(() => rows.value.filter(item => checked.has(item.id)))
const allChecked = computed(() => selected.value.length === 0 ? false : selected.value.length === rows.value.length ? true : 'indeterminate')
const canPublish = computed(() => selected.value.filter(item => !item.published))
const canWithdraw = computed(() => selected.value.filter(item => item.published))
watch([filters, pageSize], () => { page.value = 1 })
watch([filters, page, pageSize], () => checked.clear())
watch([page, pageSize, filters], () => galleryList.value?.scrollTo(0, 0))
const { mutate } = useAdminAuth()
const { add: notify } = useToastManager()
const draft = ref<ReferenceInput>()
const editingId = ref<number>()
const editError = ref('')
const deleteTargets = ref<ReferenceItem[]>([])
const busy = ref(false)
const { download, exporting } = useAdminExport()
const listBusy = computed(() => busy.value || status.value === 'pending')
const problem = ref('')
const importOpen = ref(false)
const importFile = useTemplateRef<HTMLInputElement>('import-file')
const fileName = ref('')
const manifest = ref<{ version: number; publish?: boolean; items: unknown[] }>()
const publishOnImport = ref(false)
const importError = ref('')

/** 清空筛选条件并重置回第 1 页 */
function clearFilters() {
  search.value = ''
  q.value = ''
  publication.value = '_all'
  facet.value = '_all'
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
  problem.value = ''
  deleteTargets.value = [...items]
}

/** 刷新参考素材列表，并在页码超出范围时对齐服务端返回的页码 */
async function refreshList() {
  await refresh()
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
  editError.value = ''
  draft.value = {
    library,
    externalId: '', title: '', source: { key: '', name: '', url: '' }, sensitive: false, facets: [],
    images: [{ url: '', variant: library === 'pose' ? 'mannequin' : 'reference' }],
  }
}

/** 深拷贝待编辑参考素材并打开编辑弹窗 */
function edit(item: ReferenceItem) {
  detail.value = undefined
  editingId.value = item.id
  editError.value = ''
  const { id, published, ...input } = JSON.parse(JSON.stringify(item)) as ReferenceItem
  draft.value = input
}

/** 提交新建或更新参考素材的请求 */
async function save() {
  if (!draft.value || busy.value) return
  editError.value = ''
  busy.value = true
  try {
    await mutate(editingId.value ? endpoint + '/' + editingId.value : endpoint, editingId.value ? 'PUT' : 'POST', draft.value)
    draft.value = undefined
    notify({ status: 'success', title: '参考素材已保存' })
    await refreshList()
  } catch (error) {
    editError.value = adminErrorMessage(error, '保存失败，请检查填写内容。')
  } finally {
    busy.value = false
  }
}

/** 批量发布或下架指定参考素材 */
async function setPublication(items: ReferenceItem[], published: boolean) {
  if (listBusy.value || !items.length) return
  busy.value = true
  problem.value = ''
  const ids = items.map(item => item.id)
  try {
    const { updated } = await mutate<{ updated: number }>(endpoint + '/bulk-publication', 'PATCH', { ids, published })
    for (const id of ids) checked.delete(id)
    notify({ status: 'success', title: updated ? `已${published ? '发布' : '下架'} ${updated} 条素材` : '所选素材的状态已更新' })
    await refreshList()
  } catch (error) {
    problem.value = adminErrorMessage(error)
  } finally {
    busy.value = false
  }
}

/** 执行确认后的批量删除参考素材操作 */
async function remove() {
  if (!deleteTargets.value.length || busy.value) return
  busy.value = true
  problem.value = ''
  const ids = deleteTargets.value.map(item => item.id)
  try {
    const { deleted } = await mutate<{ deleted: number }>(endpoint + '/bulk-delete', 'POST', { ids })
    for (const id of ids) checked.delete(id)
    deleteTargets.value = []
    notify({ status: 'success', title: deleted ? `已删除 ${deleted} 条素材` : '所选素材已删除' })
    await refreshList()
  } catch (error) {
    problem.value = adminErrorMessage(error)
  } finally {
    busy.value = false
  }
}

/** 重置导入表单状态并打开 JSON 导入弹窗 */
function showImport() {
  fileName.value = ''
  manifest.value = undefined
  publishOnImport.value = false
  importError.value = ''
  importOpen.value = true
}

/** 读取并校验用户选择的 v1 参考素材 JSON 文件（单批限 24 MiB、1–200 条） */
async function readFile(event: Event) {
  const control = event.target as HTMLInputElement
  const file = control.files?.[0]
  if (!file) return
  manifest.value = undefined
  importError.value = ''
  fileName.value = file.name
  try {
    if (file.size > 24 * 1024 * 1024) throw new Error('文件超过 24 MiB，请拆成多个批次。')
    const payload = JSON.parse((await file.text()).replace(/^\uFEFF/, ''))
    if (control.files?.[0] !== file) return
    if (payload?.version !== 1 || !Array.isArray(payload.items) || payload.items.length < 1 || payload.items.length > 200) {
      throw new Error('请选择 v1 格式的 JSON 文件，每批应包含 1–200 条素材。')
    }
    manifest.value = payload
    publishOnImport.value = payload.publish === true
  } catch (error) {
    if (control.files?.[0] === file) importError.value = error instanceof SyntaxError ? 'JSON 格式有误。' : (error as Error).message
  }
}

/** 将校验通过的参考素材 JSON 清单提交至后端入库 */
async function ingest() {
  if (!manifest.value || busy.value) return
  const payload = { ...manifest.value, publish: publishOnImport.value }
  busy.value = true
  importError.value = ''
  try {
    const result = await mutate<ReferenceImportResult>(endpoint + '/import', 'POST', payload)
    importOpen.value = false
    notify({ status: 'success', title: '已导入 ' + result.processed + ' 条参考素材' })
    await refreshList()
  } catch (error) {
    importError.value = adminErrorMessage(error, '导入失败，请检查文件。')
  } finally {
    busy.value = false
  }
}
</script>

<template>
  <div class="admin-page-stack admin-table-page">
    <h1 class="sr-only">{{ libraryName }}</h1>
    <div class="admin-filterbar reference-filters">
      <form class="flex flex-wrap items-center gap-2" role="search" @submit.prevent="q = search.trim()">
        <UiSearchInput v-model="search" appearance="field" maxlength="120" class="w-72 max-w-full" aria-label="搜索参考素材"
                       placeholder="搜索标题、来源或编号" :has-applied-query="!!q" @clear="q = ''" />
        <UiSelect v-model="publication" label="发布状态筛选" size="sm" class="min-w-32"
                  :options="[{ value: '_all', label: '全部发布状态' }, { value: 'true', label: '已发布' }, { value: 'false', label: '未发布' }]" />
        <UiButton v-if="dictionaryError" type="button" size="sm" variant="outline" @click="retryDictionary()">
          重新加载{{ group.label }}筛选
        </UiButton>
        <UiSelect v-else v-model="facet" :label="group.label + '筛选'" :options="facetOptions" size="sm" class="w-32" lazy-options />
        <UiButton type="submit" variant="outline" size="sm"><Search aria-hidden="true" /> 搜索</UiButton>
        <UiButton type="button" variant="ghost" size="sm" :disabled="!hasFilters" @click="clearFilters">
          <RotateCcw aria-hidden="true" /> 清空筛选
        </UiButton>
      </form>
      <div class="admin-actions">
        <div class="admin-segments" role="group" aria-label="素材展示方式">
          <button type="button" :aria-pressed="gallery" aria-label="画廊视图" title="画廊视图" @click="gallery = true">
            <LayoutGrid class="size-4" aria-hidden="true" />
          </button>
          <button type="button" :aria-pressed="!gallery" aria-label="表格视图" title="表格视图" @click="gallery = false">
            <List class="size-4" aria-hidden="true" />
          </button>
        </div>
        <UiButton type="button" variant="ghost" size="sm" :disabled="listBusy || exporting || !data?.total" @click="exportReferences()">
          <Download aria-hidden="true" /> {{ exporting ? '正在导出…' : '导出筛选结果' }}
        </UiButton>
        <UiButton type="button" variant="outline" size="sm" :disabled="busy" @click="showImport"><UploadCloud aria-hidden="true" /> 导入 JSON</UiButton>
        <UiButton type="button" size="sm" :disabled="busy" @click="create"><Plus aria-hidden="true" /> 新增素材</UiButton>
      </div>
    </div>
    <p v-if="problem" class="admin-error" role="alert">{{ problem }}</p>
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
          <UiButton type="button" variant="ghost" size="sm" :disabled="listBusy || !selected.length" @click="checkPage(false)">取消选择</UiButton>
        </div>
        <ul v-if="gallery" ref="gallery-list" class="admin-reference-grid" :aria-label="libraryName + '素材画廊'">
          <li v-for="(item, index) in data.items" :key="item.id" class="reference-tile">
            <div class="reference-cover" :class="{ selected: checked.has(item.id) }">
              <button type="button" class="block size-full" :aria-label="'查看 ' + item.title" @click="detail = item">
                <img v-if="item.images[0]" :src="item.images[0].thumbnailUrl || item.images[0].url"
                     :alt="item.images[0].alt || item.title" :loading="index < 4 ? 'eager' : 'lazy'" referrerpolicy="no-referrer">
                <span v-else class="text-muted-foreground">暂无图片</span>
              </button>
              <ShadcnCheckbox class="reference-check" :model-value="checked.has(item.id)" :disabled="listBusy"
                              :aria-label="'选择 ' + item.title" @update:model-value="checkRow(item.id, $event)" />
            </div>
            <div class="flex items-center gap-2">
              <button type="button" class="mr-auto truncate text-left font-semibold hover:text-primary" :title="item.title"
                      @click="detail = item">{{ item.title }}</button>
              <UiBadge v-if="item.sensitive" variant="warning">敏感</UiBadge>
              <UiBadge :variant="item.published ? 'success' : 'outline'">{{ item.published ? '已发布' : '未发布' }}</UiBadge>
            </div>
            <div class="reference-caption">
              <span class="truncate">{{ item.facets.map(tag => tag.label).join(' · ') || item.source.name }}</span>
              <span class="shrink-0">{{ item.images.length }} 张图片</span>
            </div>
            <div class="reference-tile-footer">
              <span class="mr-auto truncate text-muted-foreground" :title="item.externalId">{{ item.externalId }}</span>
              <button type="button" @click="detail = item">详情</button>
              <button type="button" :disabled="listBusy" @click="edit(item)">编辑</button>
            </div>
          </li>
        </ul>
        <UiTable v-else :label="libraryName + '素材列表'">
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
                <img v-if="item.images[0]" :src="item.images[0].thumbnailUrl || item.images[0].url" alt=""
                     class="size-9 shrink-0 rounded-md bg-muted object-cover" loading="lazy" referrerpolicy="no-referrer">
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
        <UiPagination v-if="gallery" :page="data.page" :page-size="data.pageSize" :total="data.total" :page-sizes="[4, 8, 16]"
                      :busy="listBusy" label="素材画廊分页" @page="page = $event" @page-size="gallerySize = $event" />
        <UiPagination v-else :page="data.page" :page-size="data.pageSize" :total="data.total" :page-sizes="[15, 30, 48]"
                      :auto-fit="autoPageSize" :fit-paused="selected.length > 0" :busy="listBusy" @page="page = $event"
                      @page-size="autoPageSize = false; tableSize = $event" @auto-size="autoPageSize = true; tableSize = $event" />
      </template>
    </UiCard>
    <AdminReferenceDetail v-if="detail" :item="detail" @edit="edit" @close="detail = undefined" />
    <AdminReferenceEditor v-if="draft" v-model="draft" :editing="Boolean(editingId)" :busy="busy" :error="editError"
                          @save="save" @close="draft = undefined" />
    <UiDialog :open="importOpen" title="导入参考素材" panel-class="max-w-xl" description="上传 v1 格式的 JSON，每批最多 200 条，文件不超过 24 MiB。素材按文件中的图库字段归类。导出的 ZIP 可解压后逐个上传。"
              :close-on-outside="false" :close-on-esc="!busy" @update:open="value => { if (!busy) importOpen = value }">
      <div class="admin-stack mt-4">
        <input ref="import-file" type="file" accept=".json,application/json" class="sr-only" tabindex="-1" aria-label="参考素材 JSON 文件"
               :disabled="busy" @change="readFile">
        <UiButton type="button" variant="outline" class="w-full border-dashed py-10" :disabled="busy" @click="importFile?.click()"><UploadCloud aria-hidden="true" /> 选择 JSON 文件</UiButton>
        <p v-if="fileName" class="break-all text-sm text-muted-foreground">{{ fileName }}{{ manifest ? ' · ' + manifest.items.length + ' 条' : '' }}</p>
        <div class="admin-check">
          <ShadcnCheckbox id="reference-import-publish" :model-value="publishOnImport" :disabled="busy"
                          @update:model-value="publishOnImport = $event === true" />
          <ShadcnLabel for="reference-import-publish">导入后立即发布</ShadcnLabel>
        </div>
        <p v-if="importError" class="admin-error" role="alert">{{ importError }}</p>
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
      <p v-if="problem" class="admin-error mt-2" role="alert">{{ problem }}</p>
      <template #footer>
        <UiButton type="button" variant="outline" :disabled="busy" @click="deleteTargets = []">取消</UiButton>
        <UiButton type="button" variant="destructive" :disabled="busy" @click="remove">确认删除</UiButton>
      </template>
    </UiDialog>
  </div>
</template>

<style scoped>
.reference-filters { border: 0; padding: 0; }
.reference-filters > form { gap: 12px; }
.reference-filters > .admin-actions { margin-inline-start: auto; }
.reference-gallery-panel { container-type: inline-size; border: 0; box-shadow: none; }
.admin-reference-grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  align-content: start;
  gap: var(--admin-gap, 1.25rem);
  min-height: 0;
  flex: 1;
  overflow: auto;
  padding-block: .4rem 1.25rem;
}
.reference-tile { min-width: 0; }
.reference-cover {
  position: relative;
  aspect-ratio: 4 / 5;
  width: 100%;
  max-height: max(16rem, calc(100dvh - 26rem));
  margin-block-end: 1rem;
  border-radius: .85rem;
  background: var(--muted);
  overflow: hidden;
}
.reference-cover img { width: 100%; height: 100%; object-fit: contain; }
.reference-cover:is(.selected, :focus-within) { outline: solid 2px var(--primary); outline-offset: -2px; }
.reference-cover .reference-check {
  position: absolute;
  top: .85rem;
  left: .85rem;
  width: 1.25rem;
  height: 1.25rem;
  box-shadow: 0 1px 3px #0002;
}
.reference-check:not([data-state=checked]) { background: var(--card); }
.reference-caption, .reference-tile-footer { display: flex; align-items: center; gap: 1em; font-size: .9em; }
.reference-caption { margin-block: .6em 1em; color: var(--muted-foreground); }
.reference-caption > span + span { border-left: 1px solid var(--border); padding-inline-start: 1em; }
.reference-tile-footer { border-top: 1px solid var(--border); padding-block-start: .5em; }
.reference-tile-footer button { color: var(--primary); flex: none; padding-block: .4em; }
.reference-tile-footer button:hover { text-decoration: underline; }
@container (width < 950px) { .admin-reference-grid { grid-template-columns: repeat(2, minmax(0, 1fr)); } }
@container (width < 510px) { .admin-reference-grid { grid-template-columns: minmax(0, 1fr); } }
</style>

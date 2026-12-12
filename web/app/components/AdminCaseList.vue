<script setup lang="ts">
import { Archive, CheckCircle2, Download, FilePenLine, FileText, ImageOff, Images, LayoutGrid, Link2, List, Minus, Plus, RotateCcw, Trash2, UploadCloud } from '@lucide/vue'
import type { CaseListAction } from '~/components/AdminCaseActionDialog.vue'
import type { AdminCaseSummary, AdminOption, AdminPage, CaseStatus } from '~/types/admin'

/**
 * 后台案例管理与纯提示词管理共用的列表工作区组件。
 * 负责 URL 查询参数双向同步、状态/分类/来源/关键词筛选、表格与画廊视图切换、多选批量操作及分页导出。
 */
interface CaseFilters {
  /** 可选分类列表 */
  categories: AdminOption[]
  /** 各发布状态对应的数量统计 */
  statuses: { status: CaseStatus; count: number }[]
  /** 各来源渠道对应的数量统计 */
  sources: { key: string; name: string; count: number }[]
}

const route = useRoute()
const router = useRouter()
const props = defineProps<{ promptOnly?: boolean }>()
const promptOnly = computed(() => props.promptOnly === true)
const sectionPath = computed(() => promptOnly.value ? '/admin/prompts' : '/admin/cases')
const entryName = computed(() => promptOnly.value ? '纯提示词' : '案例')
const statusOptions = [
  { value: '', label: '全部', icon: props.promptOnly ? FileText : Images, tone: 'currentColor' },
  { value: 'PUBLISHED', label: caseStatusLabels.PUBLISHED, icon: CheckCircle2, tone: 'var(--admin-green-fg)' },
  { value: 'DRAFT', label: caseStatusLabels.DRAFT, icon: FilePenLine, tone: 'var(--admin-amber-fg)' },
  { value: 'UNPUBLISHED', label: caseStatusLabels.UNPUBLISHED, icon: Archive, tone: 'currentColor' },
] as const

/** 安全读取并截断指定名称的 URL 查询参数 */
function queryText(key: string, maxLength: number) {
  const value = route.query[key]
  return typeof value === 'string' ? value.slice(0, maxLength) : ''
}

const status = computed(() => statusOptions.find(option => option.value === route.query.status)?.value ?? '')
const category = computed(() => queryText('category', 80))
const source = computed(() => queryText('source', 180))
const sourceKey = computed(() => queryText('sourceKey', 80))
const q = computed(() => queryText('q', 240).trim())
const page = computed(() => {
  const value = typeof route.query.page === 'string' ? Number(route.query.page) : 1
  return Number.isInteger(value) && value >= 1 && value <= 2_147_483_647 ? value : 1
})
const view = computed(() => route.query.view === 'table' ? 'table' : 'grid')
const explicitPageSize = computed(() => [10, 20, 50].find(size => size === Number(route.query.pageSize)))
const fittedPageSize = ref(10)
const fittedGalleryPageSize = ref(promptOnly.value ? 15 : 10)
const fitGallery = computed(() => view.value === 'grid' && !explicitPageSize.value)
const pageSize = computed(() => fitGallery.value ? fittedGalleryPageSize.value : explicitPageSize.value ?? fittedPageSize.value)
const search = ref(q.value)

/** 局部更新 URL 查询参数（使用 replace 避免堆积无意义历史记录） */
function changeQuery(patch: Record<string, string | undefined>) {
  return router.replace({ query: { ...route.query, ...patch } })
}

/** 提交关键词搜索并重置到第 1 页 */
function applySearch() {
  const value = search.value.trim()
  if (q.value !== value) return changeQuery({ q: value || undefined, page: undefined })
}

/** 切换状态或分类筛选条件 */
function chooseFilter(key: 'status' | 'category', value: string) {
  return changeQuery({ [key]: value || undefined, q: search.value.trim() || undefined, page: undefined })
}

function chooseStatus(value: unknown) {
  const option = statusOptions.find(option => (option.value || 'all') === value)
  if (option) return chooseFilter('status', option.value)
}

/** 切换来源筛选条件（优先使用稳定的 sourceKey） */
function chooseSource(value: string) {
  return changeQuery({ source: undefined, sourceKey: value || undefined, q: search.value.trim() || undefined, page: undefined })
}

/** 重置全部筛选条件和关键词 */
function clearFilters() {
  search.value = ''
  return changeQuery({ status: undefined, category: undefined, source: undefined, sourceKey: undefined, q: undefined, page: undefined })
}

watch(q, value => {
  if (search.value.trim() !== value) search.value = value
})
watch(search, (_, __, onCleanup) => {
  const timer = setTimeout(applySearch, 260)
  onCleanup(() => clearTimeout(timer))
})

const { data, error, status: loadStatus, refresh } = useAdminRead<AdminPage<AdminCaseSummary>>('/api/admin/cases', {
  status, category, source, sourceKey, q, page, pageSize, promptOnly,
})
const { data: filters, error: filterError, refresh: refreshFilters } = useAdminRead<CaseFilters>('/api/admin/cases/filters', { promptOnly })
const { prefetch } = useAdminReadCache()
const { download, exporting } = useAdminExport()

/** 并行刷新列表与筛选项统计，并在页码越界时自动修正到服务端返回页 */
async function refreshList() {
  await Promise.all([refresh(), refreshFilters()])
  if (data.value && data.value.page !== page.value) await changePage(data.value.page)
}

defineExpose({ refresh: refreshList })

// Reka Select 以空字符串表示没有选项，全部项使用独立值。
const allOption = '__all__'
const categories = computed(() => [
  { value: allOption, label: '全部分类' },
  ...(filters.value?.categories ?? []).map(item => ({ value: item.key, label: item.name })),
])
const sources = computed(() => [
  { value: allOption, label: '全部来源' },
  ...(filters.value?.sources ?? []).map(item => ({ value: item.key, label: item.name + ' · ' + item.count })),
])
const selectedSource = computed(() => sourceKey.value || filters.value?.sources.find(item => item.name === source.value)?.key || allOption)
const statusTotals = computed(() => Object.fromEntries(filters.value?.statuses.map(entry => [entry.status, entry.count]) ?? []))
const totalCases = computed(() => filters.value?.statuses.reduce((sum, entry) => sum + entry.count, 0))
const hasFilters = computed(() => Boolean(status.value || category.value || source.value || sourceKey.value || q.value))

/** 生成保留当前筛选上下文的案例详情/编辑跳转路由 */
function caseLink(id: number, edit = false) {
  const currentPage = data.value?.page ?? page.value
  return {
    path: sectionPath.value + '/' + id,
    query: { ...route.query, page: currentPage === 1 ? undefined : String(currentPage), edit: edit ? '1' : undefined },
  }
}

/** 鼠标悬停或聚焦时预取案例详情接口以降低打开弹窗的延迟 */
function preloadCase(id: number) {
  prefetch(`/api/admin/cases/${id}`)
}

const failedCovers = reactive(new Set<number>())
const checkedIds = ref(new Set<number>())
const xImportOpen = ref(false)
const actionOpen = ref(false)
const pendingAction = ref<CaseListAction>('delete')
const actionTargets = ref<AdminCaseSummary[]>([])
const actionBusy = ref(false)
const rows = computed(() => data.value?.items ?? [])
watch([rows, view], () => failedCovers.clear())
const galleryPageSizes = computed(() => [...new Set([fittedGalleryPageSize.value, 20, 50])])

const fillTableRows = computed(() => view.value === 'table' && explicitPageSize.value === undefined
  && rows.value.length === data.value?.pageSize)
const actionsFor = (status: CaseStatus) => caseReviewActions(status)
const selectedRows = computed(() => rows.value.filter(row => checkedIds.value.has(row.id)))
const allChecked = computed(() => selectedRows.value.length === 0 ? false
  : selectedRows.value.length === rows.value.length ? true : 'indeterminate')
const selectedReviewActions = computed(() => caseReviewOrder.map(action => ({
  action,
  targets: selectedRows.value.filter(row => actionsFor(row.status).includes(action)),
})).filter(item => item.targets.length))

/** 返回审核操作按钮样式（删除与下架使用高警示描边样式） */
function actionVariant(action: CaseListAction) {
  return action === 'delete' || action === 'withdraw' ? 'destructive-outline' : 'outline'
}

// 筛选条件或分页变化时清空当前勾选，避免误操作上一页遗留的 ID。
watch([status, category, source, sourceKey, q, page, pageSize, view], () => { checkedIds.value = new Set() })

/** 切换单条案例的勾选状态 */
function checkRow(id: number, checked: boolean | 'indeterminate') {
  if (actionBusy.value || loadStatus.value === 'pending') return
  if (checked === true) checkedIds.value.add(id)
  else checkedIds.value.delete(id)
}

/** 切换当前页全选/取消全选状态 */
function checkPage(checked: boolean | 'indeterminate') {
  if (actionBusy.value || loadStatus.value === 'pending') return
  checkedIds.value = new Set(checked === true ? rows.value.map(row => row.id) : [])
}

/** 打开批量或单条审核/删除确认弹窗 */
function confirmAction(action: CaseListAction, targets: AdminCaseSummary[]) {
  if (actionBusy.value || !targets.length || loadStatus.value === 'pending') return
  pendingAction.value = action
  actionTargets.value = targets.slice()
  actionOpen.value = true
}

/** 审核/删除操作完成后移除已处理勾选并刷新列表与侧栏角标计数 */
async function handleActionCompleted(ids: number[]) {
  for (const id of ids) checkedIds.value.delete(id)
  await Promise.all([refreshList(), refreshNuxtData('admin-shell-counts')])
}

/** 拼接后台案例封面图代理地址 */
function coverUrl(item: AdminCaseSummary) {
  return '/api/admin/cases/' + item.id + '/media/' + (item.mediaPosition ?? 1)
}

/** 切换当前页码 */
function changePage(value: number) {
  return changeQuery({ page: value === 1 ? undefined : String(value) })
}

/** 手动切换每页条数并回到第 1 页 */
function changePageSize(value: number) {
  const galleryDefault = view.value === 'grid' && value === fittedGalleryPageSize.value
  return changeQuery({ pageSize: galleryDefault ? undefined : String(value), page: undefined })
}

/** 自适应每页条数变化时，保留原页第一件作品所在的页码 */
function pageForSize(value: number) {
  const firstIndex = ((data.value?.page ?? page.value) - 1) * (data.value?.pageSize ?? pageSize.value)
  return Math.floor(firstIndex / value) + 1
}

function useFittedPageSize(value: number) {
  const nextPage = pageForSize(value)
  fittedPageSize.value = value
  if (explicitPageSize.value || nextPage !== page.value) {
    return changeQuery({ pageSize: undefined, page: nextPage === 1 ? undefined : String(nextPage) })
  }
}

function useFittedGalleryPageSize(value: number) {
  if (value === fittedGalleryPageSize.value) return
  const nextPage = pageForSize(value)
  fittedGalleryPageSize.value = value
  if (fitGallery.value && nextPage !== page.value) return changePage(nextPage)
}

/** 导出当前筛选结果或已勾选案例为 CSV 文件 */
function exportCases(selected?: AdminCaseSummary[]) {
  const filename = promptOnly.value ? 'frameset-prompts' : 'frameset-cases'
  return download('/api/admin/cases/export', `${filename}${selected ? '-selection' : ''}.csv`, {
    status: status.value, category: category.value, source: source.value, sourceKey: sourceKey.value, q: q.value,
    promptOnly: String(promptOnly.value),
    ids: selected?.map(item => item.id).join(','),
  })
}
</script>

<template>
  <div class="admin-page-stack admin-table-page case-page">
    <h1 class="sr-only">{{ entryName }}管理</h1>
    <div class="case-toolbar">
      <ShadcnToggleGroup type="single" :model-value="status || 'all'" size="sm" :spacing="1" :aria-label="entryName + '状态'"
                         class="case-status-filters" @update:model-value="chooseStatus">
        <ShadcnToggleGroupItem v-for="option in statusOptions" :key="option.value" :value="option.value || 'all'"
                               type="button" class="h-auto">
          <component :is="option.icon" :size="16" :stroke-width="1.8" :style="{ '--status-tone': option.tone }" aria-hidden="true" />
          <span>{{ option.label }}</span>
          <span v-if="totalCases !== undefined" class="case-filter-count">
            {{ (option.value ? statusTotals[option.value] ?? 0 : totalCases).toLocaleString('zh-CN') }}
          </span>
        </ShadcnToggleGroupItem>
      </ShadcnToggleGroup>
      <div class="case-toolbar-controls">
        <UiButton type="button" variant="outline" :disabled="exporting || loadStatus === 'pending' || !data?.total"
                  @click="exportCases()"><Download aria-hidden="true" /> {{ exporting ? '正在导出…' : promptOnly ? '导出筛选结果' : '导出' }}</UiButton>
        <UiButton v-if="!promptOnly" to="/admin/imports" variant="outline"><UploadCloud aria-hidden="true" /> 导入素材</UiButton>
        <UiButton v-if="!promptOnly" type="button" variant="outline" aria-haspopup="dialog" @click="xImportOpen = true">
          <Link2 aria-hidden="true" /> 从 X 导入
        </UiButton>
        <UiButton :to="{ path: `${sectionPath}/new`, query: { ...route.query, kind: undefined } }" aria-haspopup="dialog">
          <Plus aria-hidden="true" /> 新增{{ entryName }}
        </UiButton>
      </div>
    </div>
    <div class="case-secondary-filters">
      <InspiraHaloSearch v-model="search" appearance="toolbar" class="admin-search-field case-search"
                         :aria-label="`搜索${entryName}`" label="输入标题、模型或提示词" :maxlength="240"
                         placeholder="搜索标题、模型或提示词" :has-applied-query="!!q"
                         @submit="applySearch" @clear="applySearch" />
      <UiSelect class="case-filter-select" label="分类" :options="categories" :model-value="category || allOption"
                @update:model-value="chooseFilter('category', $event === allOption ? '' : $event)" />
      <UiSelect class="case-filter-select" label="来源" :options="sources" :model-value="selectedSource"
                @update:model-value="chooseSource($event === allOption ? '' : $event)" />
      <UiButton type="button" variant="outline" :disabled="!hasFilters && !search" @click="clearFilters">
        <RotateCcw aria-hidden="true" /> 清空筛选
      </UiButton>
      <span v-if="filterError" class="case-filter-error" role="status">
        筛选选项加载失败 <UiButton unstyled type="button" @click="refreshFilters()">重试</UiButton>
      </span>
      <div class="case-view-controls">
        <ShadcnLabel v-if="view === 'grid' && rows.length" class="flex items-center gap-2 text-muted-foreground">
          <ShadcnCheckbox :model-value="allChecked" :disabled="actionBusy || loadStatus === 'pending'" @update:model-value="checkPage">
            <template v-if="allChecked === 'indeterminate'" #default><Minus class="size-3.5" aria-hidden="true" /></template>
          </ShadcnCheckbox>
          全选本页
        </ShadcnLabel>
        <div class="admin-segments case-views" role="group" :aria-label="entryName + '视图'">
          <UiButton unstyled type="button" :aria-pressed="view === 'grid'" aria-label="画廊视图" title="画廊视图"
                  @click="changeQuery({ view: undefined })">
            <LayoutGrid aria-hidden="true" />
          </UiButton>
          <UiButton unstyled type="button" :aria-pressed="view === 'table'" aria-label="表格视图" title="表格视图"
                  @click="changeQuery({ view: 'table' })">
            <List aria-hidden="true" />
          </UiButton>
        </div>
      </div>
    </div>

    <section class="admin-list-panel case-panel" :aria-label="entryName + '内容'" :aria-busy="loadStatus === 'pending' || !data && !error">
      <AdminEmptyState v-if="error" :title="`${entryName}加载失败`" role="alert">
        <UiButton type="button" variant="outline" size="sm" @click="refresh()">重试</UiButton>
      </AdminEmptyState>
      <AdminLoading v-else-if="!data" :label="`正在加载${entryName}`" :variant="view === 'grid' ? 'grid' : 'table'" :columns="8" />
      <template v-else-if="data?.items.length">
        <div v-if="selectedRows.length" class="case-selection-bar" role="group" :aria-label="entryName + '批量操作'">
          <span class="text-muted-foreground" role="status">已选 {{ selectedRows.length }} 件</span>
          <UiButton type="button" variant="outline" size="sm" :disabled="exporting || loadStatus === 'pending'"
                    @click="exportCases(selectedRows)"><Download aria-hidden="true" /> 导出所选</UiButton>
          <UiButton v-for="item in selectedReviewActions" :key="item.action" type="button" :variant="actionVariant(item.action)" size="sm"
                    :disabled="actionBusy || loadStatus === 'pending'" @click="confirmAction(item.action, item.targets)">
            {{ caseActionLabel(item.action) }} {{ item.targets.length }} 件
          </UiButton>
          <UiButton type="button" variant="destructive-outline" size="sm" :disabled="actionBusy || loadStatus === 'pending'"
                    @click="confirmAction('delete', selectedRows)"><Trash2 aria-hidden="true" /> 删除所选</UiButton>
          <UiButton type="button" variant="outline" size="sm" :disabled="actionBusy" @click="checkPage(false)">取消选择</UiButton>
        </div>
        <UiTable v-if="view === 'table'" :label="`${entryName}列表`"
                 :class="fillTableRows ? 'case-table table-fill' : 'case-table'">
          <template #header>
            <ShadcnTableRow>
              <ShadcnTableHead scope="col" class="case-check-cell">
                <ShadcnCheckbox :model-value="allChecked" aria-label="全选本页" :disabled="actionBusy || loadStatus === 'pending'"
                                @update:model-value="checkPage">
                  <template v-if="allChecked === 'indeterminate'" #default><Minus class="size-3.5" aria-hidden="true" /></template>
                </ShadcnCheckbox>
              </ShadcnTableHead>
              <ShadcnTableHead scope="col">作品</ShadcnTableHead>
              <ShadcnTableHead scope="col">分类</ShadcnTableHead>
              <ShadcnTableHead scope="col">模型</ShadcnTableHead>
              <ShadcnTableHead scope="col">来源</ShadcnTableHead>
              <ShadcnTableHead scope="col">状态</ShadcnTableHead>
              <ShadcnTableHead scope="col">时间</ShadcnTableHead>
              <ShadcnTableHead scope="col" class="text-right">操作</ShadcnTableHead>
            </ShadcnTableRow>
          </template>
          <ShadcnTableRow v-for="item in data.items" :key="item.id" :data-state="checkedIds.has(item.id) ? 'selected' : undefined">
            <ShadcnTableCell class="case-check-cell">
              <ShadcnCheckbox :model-value="checkedIds.has(item.id)" :aria-label="`选择 ${item.title}`"
                              :disabled="actionBusy || loadStatus === 'pending'" @update:model-value="checkRow(item.id, $event)" />
            </ShadcnTableCell>
            <ShadcnTableCell class="case-work-cell">
              <div class="case-work">
                <span class="case-thumb" :title="item.promptOnly ? '纯提示词' : undefined">
                  <FileText v-if="item.promptOnly" :size="18" aria-label="纯提示词" />
                  <img v-else-if="item.mediaPosition !== null && !failedCovers.has(item.id)" :src="coverUrl(item)"
                       @vue:mounted="$event.el?.complete && !$event.el.naturalWidth && failedCovers.add(item.id)"
                       alt="" width="40" height="40" loading="lazy" @error="failedCovers.add(item.id)">
                  <ImageOff v-else :size="18" :aria-label="item.mediaPosition === null ? '暂无封面' : '封面加载失败'" />
                </span>
                <div class="case-work-text">
                  <NuxtLink :to="caseLink(item.id)" class="case-work-title" :title="item.title" aria-haspopup="dialog"
                            @pointerenter="preloadCase(item.id)" @focus="preloadCase(item.id)">{{ item.title }}</NuxtLink>
                  <small v-if="item.originalPrompt" class="case-prompt">{{ item.originalPrompt }}</small>
                  <small v-else-if="item.demo" class="case-prompt">演示素材</small>
                </div>
              </div>
            </ShadcnTableCell>
            <ShadcnTableCell><span class="case-category">{{ item.category }}</span></ShadcnTableCell>
            <ShadcnTableCell>
              <span class="case-model" :title="item.modelName ?? undefined">{{ item.modelName || '—' }}</span>
            </ShadcnTableCell>
            <ShadcnTableCell>
              <span class="case-source" :title="item.sourceName">
                <span>{{ item.sourceName || '—' }}</span>
              </span>
            </ShadcnTableCell>
            <ShadcnTableCell><AdminCaseStatus :status="item.status" /></ShadcnTableCell>
            <ShadcnTableCell class="case-date">
              <time v-if="item.collectedAt" :datetime="item.collectedAt"
                    :title="item.sourceType === 'IMPORTED' ? '导入时间' : '发布时间'">
                {{ formatAdminTime(item.collectedAt) }}
              </time>
              <span v-else>—</span>
            </ShadcnTableCell>
            <ShadcnTableCell class="text-right">
              <div class="case-row-actions">
                <UiButton unstyled :to="caseLink(item.id, true)" aria-haspopup="dialog" :aria-label="'编辑 ' + item.title"
                          @pointerenter="preloadCase(item.id)" @focus="preloadCase(item.id)">编辑</UiButton>
                <UiButton unstyled v-for="action in actionsFor(item.status)" :key="action" type="button"
                        :aria-label="caseActionLabel(action) + ' ' + item.title" :disabled="actionBusy || loadStatus === 'pending'"
                        @click="confirmAction(action, [item])">{{ caseActionLabel(action) }}</UiButton>
                <UiButton unstyled type="button" class="case-delete" :aria-label="'删除 ' + item.title" title="删除"
                        :disabled="actionBusy || loadStatus === 'pending'" @click="confirmAction('delete', [item])">
                  <Trash2 :size="16" aria-hidden="true" />
                </UiButton>
              </div>
            </ShadcnTableCell>
          </ShadcnTableRow>
        </UiTable>
        <AdminCaseGalleryGrid v-else :items="data.items" :prompt-only="promptOnly" :checked-ids="checkedIds" :failed-covers="failedCovers"
                              :disabled="actionBusy || loadStatus === 'pending'" :case-link="caseLink" :cover-url="coverUrl"
                              @toggle="checkRow" @preload="preloadCase" @cover-error="failedCovers.add($event)"
                              @action="(action, item) => confirmAction(action, [item])" @fit-size="useFittedGalleryPageSize" />
      </template>
      <AdminEmptyState v-else :title="hasFilters ? `暂无符合筛选条件的${entryName}` : `暂无${entryName}`">
        <UiButton v-if="hasFilters" type="button" variant="outline" size="sm" @click="clearFilters">清除筛选</UiButton>
        <UiButton v-else to="/admin/imports" size="sm"><UploadCloud aria-hidden="true" /> 导入素材</UiButton>
      </AdminEmptyState>

      <UiPagination v-if="data && !error" :page="data.page" :page-size="data.pageSize" :total="data.total"
                    :page-sizes="view === 'grid' ? galleryPageSizes : undefined"
                    :auto-fit="view === 'table' ? explicitPageSize === undefined : undefined" :fit-paused="selectedRows.length > 0"
                    :fill-rows="fillTableRows"
                    :max-page-size="50" :busy="loadStatus === 'pending'" @page="changePage" @page-size="changePageSize"
                    @auto-size="useFittedPageSize" />
    </section>
  </div>
  <AdminXPostImport v-if="xImportOpen" v-model:open="xImportOpen" @published="handleActionCompleted([])" />
  <AdminCaseActionDialog v-model:open="actionOpen" :action="pendingAction" :targets="actionTargets"
                         :entry-name="entryName" :prompt-only="promptOnly"
                         @busy="actionBusy = $event" @completed="handleActionCompleted" />
</template>

<style scoped>
.admin-table-page.case-page {
  --case-gap: var(--admin-gap, 20px);
  --case-control: var(--admin-control-height, 38px);
  --case-label: clamp(.8125rem, .55rem + .28vw, 1rem);
  display: flex;
  flex-direction: column;
  gap: min(1em, var(--case-gap));
  height: var(--admin-body-height, 100%);
  min-height: 30rem;
  container: case-page / inline-size;
}

.case-toolbar,
.case-toolbar-controls,
.case-secondary-filters,
.case-view-controls,
.case-row-actions,
.case-selection-bar,
.case-work {
  display: flex;
  align-items: center;
  gap: .75em;
}

.case-toolbar,
.case-secondary-filters,
.case-toolbar-controls,
.case-selection-bar {
  flex-wrap: wrap;
}

.case-toolbar {
  --toolbar-inset: .5em;
  justify-content: space-between;
  border-bottom: 1px solid var(--border);
}

.case-toolbar-controls {
  padding-bottom: var(--toolbar-inset);
}

.case-toolbar-controls > *,
.case-secondary-filters > :is(.case-search, button),
.case-secondary-filters :deep(.case-filter-select) {
  min-height: var(--case-control);
  font-size: var(--case-label);
}

.case-status-filters {
  align-self: stretch;
  max-width: 100%;
  gap: clamp(1.2rem, 1.55vw, 2rem);
  overflow-x: auto;
  border-radius: 0;
}

.case-status-filters :deep([data-slot='toggle-group-item']) {
  position: relative;
  gap: .42em;
  min-height: calc(var(--case-control) + var(--toolbar-inset));
  padding: 0 0 var(--toolbar-inset);
  border-radius: 0;
  border: 0;
  background: transparent;
  color: var(--muted-foreground);
  font-size: inherit;
}

.case-status-filters :deep([data-state='off']:not(:hover) svg) { color: var(--status-tone); }
.case-status-filters :deep([data-slot='toggle-group-item']:focus-visible) { outline: 2px solid var(--ring); outline-offset: -2px; }
.case-status-filters :deep([data-state='on']) {
  color: var(--primary);
  font-weight: 600;
}

.case-filter-count {
  font-size: var(--admin-small);
  font-weight: 500;
  font-variant-numeric: tabular-nums;
}

.case-secondary-filters :deep(.case-filter-select) { min-width: 8em; max-width: min(14em, 100%); }
.case-view-controls { margin-inline-start: auto; gap: 1.3em; }
.case-view-controls :deep(label) { font-size: var(--case-label); }
.case-views { flex: none; padding: 3px; gap: 3px; }
.case-views button { min-height: calc(var(--case-control) - 8px); padding-inline: .8em; }
.case-views svg { flex: none; width: 1.1em; height: 1.1em; }
.case-filter-error { color: var(--muted-foreground); font-size: var(--case-label); }
.case-filter-error button, .case-work-title:hover { text-decoration: underline; text-underline-offset: 3px; }

.case-page .case-panel {
  display: flex;
  flex-direction: column;
  flex: 1 1 0;
  min-height: 14rem;
  border: none;
  border-radius: 0;
  background: transparent;
  box-shadow: none;
}

.case-panel :deep(.admin-empty) { flex: 1; align-content: center; }
.case-panel :deep(.ui-pagination) { margin-top: var(--case-gap); padding: .95em 0 0; }
.case-panel :deep(.ui-table-scroll) {
  border: 1px solid var(--border);
  border-radius: 12px;
}

.case-panel :deep(.case-table) {
  min-width: 1040px;
  table-layout: fixed;
  border-collapse: separate;
  border-spacing: 0;
  font-size: var(--case-label);
}

.case-panel :deep(.case-table th) { position: sticky; z-index: 1; top: 0; background: var(--muted); }
.case-panel :deep(.case-table :is(th, td)) { min-width: 0; padding-inline: 1em; vertical-align: middle; }
.case-panel :deep(.case-table tbody tr:last-child td) { border-bottom: 0; }
.case-panel :deep(.case-table th:nth-child(1)) { width: 3.6em; }
.case-panel :deep(.case-table th:nth-child(3)) { width: 9%; }
.case-panel :deep(.case-table th:nth-child(4)) { width: 12%; }
.case-panel :deep(.case-table th:nth-child(5)) { width: 12%; }
.case-panel :deep(.case-table th:nth-child(6)) { width: 7.8em; }
.case-panel :deep(.case-table th:nth-child(7)) { width: 12.6em; }
.case-panel :deep(.case-table th:nth-child(8)) { width: 12.5em; }
.case-panel :deep(.case-check-cell) { text-align: center; }
.case-panel :deep(.case-check-cell button) { vertical-align: middle; }
.case-row-actions { justify-content: flex-end; color: var(--primary); font-weight: 500; white-space: nowrap; }
.case-row-actions>* { display: grid; min-height: 30px; min-width: 28px; place-items: center; }
.case-row-actions button:disabled { opacity: .5; }
.case-row-actions a:hover, .case-row-actions button:hover { text-decoration: underline; }
.case-row-actions .case-delete { color: var(--muted-foreground); }
.case-row-actions .case-delete:hover { color: var(--destructive); }

.case-selection-bar {
  flex: none;
  margin-bottom: 1em;
  border-radius: 9px;
  background: var(--selected);
  padding: .7em 1em;
  font-size: var(--case-label);
}

.case-selection-bar > span { margin-right: auto; font-weight: 600; color: var(--foreground); }
.case-thumb {
  display: grid;
  place-items: center;
  flex: none;
  width: 3.85em;
  height: 3em;
  border-radius: 7px;
  overflow: hidden;
  color: var(--muted-foreground);
  background: var(--muted);
}

.case-thumb img { display: block; width: 100%; height: 100%; object-fit: cover; object-position: center 30%; }
.case-work-text { min-width: 0; }
.case-work-title { font-weight: 600; }
.case-work-title:hover { color: var(--primary); }
.case-work-title,
.case-prompt,
.case-model,
.case-category,
.case-source {
  display: block;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.case-prompt { margin-top: .25em; color: var(--muted-foreground); font-size: .9em; }
.case-date { color: var(--muted-foreground); font-variant-numeric: tabular-nums; white-space: nowrap; }
@container case-page (width < 960px) {
  .case-toolbar-controls > * { padding-inline: .7em; }
  .case-secondary-filters, .case-toolbar-controls { gap: .5em; }
}
@container case-page (width < 864px) {
  .case-toolbar { gap: .8em; border-bottom: 0; }
  .case-status-filters { width: 100%; border-bottom: 1px solid var(--border); }
  .case-toolbar-controls { width: 100%; padding-bottom: 0; }
}
@container case-page (width < 800px) {
  .case-search { flex: 1 1 100%; width: 100%; }
  .case-secondary-filters :deep(.case-filter-select) { max-width: 46%; }
}
@container case-page (width < 465px) {
  .case-toolbar-controls { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); }
  .case-status-filters { justify-content: space-between; gap: .5em; }
  .case-status-filters :deep(svg) { display: none; }
  .case-status-filters :deep([data-slot='toggle-group-item']) { gap: .3em; font-size: var(--admin-label); }
}
@container case-page (width < 360px) {
  .case-status-filters :deep([data-slot='toggle-group-item']) { flex-direction: column; flex: 1; gap: 0; }
}
</style>

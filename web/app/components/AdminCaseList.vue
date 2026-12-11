<script setup lang="ts">
import { Archive, CircleCheck, Download, FilePenLine, FileText, FunnelX, Globe, LayoutGrid, Link2, List, ListFilter, Minus, Pencil, Plus, Search, Shapes, Trash2, UploadCloud } from '@lucide/vue'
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
  { value: '', label: '全部', icon: ListFilter },
  { value: 'PUBLISHED', label: caseStatusLabels.PUBLISHED, icon: CircleCheck },
  { value: 'DRAFT', label: caseStatusLabels.DRAFT, icon: FilePenLine },
  { value: 'UNPUBLISHED', label: caseStatusLabels.UNPUBLISHED, icon: Archive },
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
const view = computed(() => route.query.view === 'grid' ? 'grid' : 'table')
const explicitPageSize = computed(() => [10, 20, 50].find(size => size === Number(route.query.pageSize)))
const fittedPageSize = ref(10)
const fittedGalleryPageSize = ref(10)
const fitGallery = computed(() => view.value === 'grid' && (explicitPageSize.value ?? 10) <= 10)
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

const categories = computed(() => [
  { key: '', name: '全部分类' },
  ...(filters.value?.categories ?? []),
])
const sources = computed(() => [
  { key: '', name: '全部来源', count: null },
  ...(filters.value?.sources ?? []),
])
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

/** 鼠标悬停或聚焦时预取案例详情接口以降低打开抽屉/弹窗的延迟 */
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
watch([status, category, source, sourceKey, q, page, pageSize], () => { checkedIds.value = new Set() })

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
    <div class="admin-filterbar case-filters">
      <div class="case-toolbar">
        <ShadcnToggleGroup type="single" :model-value="status || 'all'" size="sm" :spacing="1" aria-label="案例状态"
                           class="admin-segments case-status-filters" @update:model-value="chooseStatus">
          <ShadcnToggleGroupItem v-for="option in statusOptions" :key="option.value" :value="option.value || 'all'"
                                 type="button">
            <component :is="option.icon" class="case-filter-icon" aria-hidden="true" />
            {{ option.label }}
            <span v-if="totalCases !== undefined" class="case-filter-count">
              {{ option.value ? statusTotals[option.value] ?? 0 : totalCases }}
            </span>
          </ShadcnToggleGroupItem>
        </ShadcnToggleGroup>
        <div class="case-toolbar-controls">
          <form class="admin-search-field case-search" role="search" :aria-label="`搜索${entryName}`" @submit.prevent="applySearch">
            <Search aria-hidden="true" />
            <UiSearchInput v-model="search" maxlength="240" class="flex-1" aria-label="输入标题、模型或提示词"
                           placeholder="搜索标题、模型或提示词…" :has-applied-query="!!q" @clear="applySearch" />
          </form>
          <div class="admin-segments case-views" role="group" aria-label="案例视图">
            <button type="button" :aria-pressed="view === 'table'" aria-label="表格视图" title="表格视图"
                    @click="changeQuery({ view: undefined })">
              <List aria-hidden="true" />
            </button>
            <button type="button" :aria-pressed="view === 'grid'" aria-label="画廊视图" title="画廊视图"
                    @click="changeQuery({ view: 'grid' })">
              <LayoutGrid aria-hidden="true" />
            </button>
          </div>
          <UiButton type="button" variant="outline" size="sm" :disabled="exporting || loadStatus === 'pending' || !data?.total"
                    @click="exportCases()"><Download aria-hidden="true" /> {{ exporting ? '正在导出…' : '导出筛选结果' }}</UiButton>
          <UiButton v-if="!promptOnly" to="/admin/imports" variant="outline" size="sm"><UploadCloud aria-hidden="true" /> 导入素材</UiButton>
          <UiButton v-if="!promptOnly" type="button" variant="outline" size="sm" aria-haspopup="dialog" @click="xImportOpen = true">
            <Link2 aria-hidden="true" /> 从 X 导入
          </UiButton>
          <UiButton :to="{ path: `${sectionPath}/new`, query: { ...route.query, kind: undefined } }" size="sm" aria-haspopup="dialog">
            <Plus aria-hidden="true" /> 新增{{ entryName }}
          </UiButton>
        </div>
      </div>
      <div class="case-secondary-filters">
        <div class="case-filter-options">
          <div class="case-chip-group" role="group" aria-label="分类">
            <UiButton v-for="option in categories" :key="option.key" type="button" variant="ghost" size="sm"
                      class="case-filter-chip" :aria-pressed="category === option.key" @click="chooseFilter('category', option.key)">
              <Shapes v-if="!option.key" class="case-filter-icon" aria-hidden="true" />
              {{ option.name }}
            </UiButton>
          </div>
          <div class="case-chip-group case-chip-group-source" role="group" aria-label="来源">
            <UiButton v-for="option in sources" :key="option.key" type="button" variant="ghost" size="sm" class="case-filter-chip"
                      :aria-pressed="sourceKey ? sourceKey === option.key : source ? source === option.name : option.key === ''"
                      @click="chooseSource(option.key)">
              <Globe v-if="!option.key" class="case-filter-icon" aria-hidden="true" />
              {{ option.name }}
              <span v-if="option.count !== null" class="case-filter-count">{{ option.count }}</span>
            </UiButton>
          </div>
          <span v-if="filterError" class="case-filter-error" role="status">
            筛选选项加载失败 <button type="button" @click="refreshFilters()">重试</button>
          </span>
        </div>
        <UiButton type="button" variant="outline" size="sm" :disabled="!hasFilters && !search" @click="clearFilters">
          <FunnelX aria-hidden="true" /> 清空筛选
        </UiButton>
      </div>
    </div>

    <UiCard class="admin-list-panel case-panel" :aria-busy="loadStatus === 'pending' || !data && !error">
      <AdminEmptyState v-if="error" :title="`${entryName}加载失败`" role="alert">
        <UiButton type="button" variant="outline" size="sm" @click="refresh()">重试</UiButton>
      </AdminEmptyState>
      <AdminLoading v-else-if="!data" :label="`正在加载${entryName}`" :variant="view === 'grid' ? 'grid' : 'table'" :columns="8" />
      <template v-else-if="data?.items.length">
        <div class="case-selection-bar" role="group" :aria-label="`${entryName}批量操作`">
          <ShadcnLabel v-if="view === 'grid'" class="flex items-center gap-2">
            <ShadcnCheckbox :model-value="allChecked" :disabled="actionBusy || loadStatus === 'pending'" @update:model-value="checkPage">
              <template v-if="allChecked === 'indeterminate'" #default><Minus class="size-3.5" aria-hidden="true" /></template>
            </ShadcnCheckbox>
            全选本页
          </ShadcnLabel>
          <span class="text-muted-foreground" role="status">已选 {{ selectedRows.length }} 件</span>
          <UiButton type="button" variant="outline" size="sm" :disabled="exporting || loadStatus === 'pending' || !selectedRows.length"
                    @click="exportCases(selectedRows)"><Download aria-hidden="true" /> 导出所选</UiButton>
          <template v-if="selectedRows.length">
            <UiButton v-for="item in selectedReviewActions" :key="item.action" type="button" :variant="actionVariant(item.action)" size="sm"
                      :disabled="actionBusy || loadStatus === 'pending'" @click="confirmAction(item.action, item.targets)">
              {{ caseActionLabel(item.action) }} {{ item.targets.length }} 件
            </UiButton>
            <UiButton type="button" variant="destructive-outline" size="sm" :disabled="actionBusy || loadStatus === 'pending'"
                      @click="confirmAction('delete', selectedRows)"><Trash2 aria-hidden="true" /> 删除所选</UiButton>
            <UiButton type="button" variant="ghost" size="sm" :disabled="actionBusy" @click="checkPage(false)">取消选择</UiButton>
          </template>
        </div>
        <UiTable v-if="view === 'table'" :label="`${entryName}列表`"
                 :class="fillTableRows ? 'case-table case-table-fill' : 'case-table'">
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
                <span class="case-thumb">
                  <span v-if="item.promptOnly" class="grid h-full place-items-center text-muted-foreground" title="纯提示词"><FileText :size="18" aria-label="纯提示词" /></span>
                  <img v-else-if="item.mediaPosition !== null && !failedCovers.has(item.id)" :src="coverUrl(item)"
                       alt="" width="40" height="40" loading="lazy" @error="failedCovers.add(item.id)">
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
              <span class="admin-source-chip case-source" :title="item.sourceName">
                <UploadCloud v-if="item.sourceType === 'IMPORTED'" aria-hidden="true" />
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
                <UiButton :to="caseLink(item.id, true)" variant="outline" size="sm" class="h-7 gap-1 px-2"
                          aria-haspopup="dialog" :aria-label="`编辑 ${item.title}`"
                          @pointerenter="preloadCase(item.id)" @focus="preloadCase(item.id)">
                  <Pencil class="size-3" aria-hidden="true" /> 编辑
                </UiButton>
                <UiButton v-for="action in actionsFor(item.status)" :key="action" type="button"
                          :variant="actionVariant(action)" size="sm" class="h-7 px-2"
                          :aria-label="`${caseActionLabel(action)} ${item.title}`" :disabled="actionBusy || loadStatus === 'pending'"
                          @click="confirmAction(action, [item])">
                  {{ caseActionLabel(action) }}
                </UiButton>
                <UiButton type="button" variant="destructive-outline" size="icon" class="size-7" :aria-label="`删除 ${item.title}`"
                          :disabled="actionBusy || loadStatus === 'pending'" @click="confirmAction('delete', [item])">
                  <Trash2 aria-hidden="true" />
                </UiButton>
              </div>
            </ShadcnTableCell>
          </ShadcnTableRow>
        </UiTable>
        <AdminCaseGalleryGrid v-else :items="data.items" :checked-ids="checkedIds" :failed-covers="failedCovers"
                              :disabled="actionBusy || loadStatus === 'pending'" :case-link="caseLink" :cover-url="coverUrl"
                              @toggle="checkRow" @preload="preloadCase" @cover-error="failedCovers.add($event)"
                              @fit-size="useFittedGalleryPageSize" />
      </template>
      <AdminEmptyState v-else :title="hasFilters ? `暂无符合筛选条件的${entryName}` : `暂无${entryName}`">
        <UiButton v-if="hasFilters" type="button" variant="outline" size="sm" @click="clearFilters">清除筛选</UiButton>
        <UiButton v-else to="/admin/imports" size="sm"><UploadCloud aria-hidden="true" /> 导入素材</UiButton>
      </AdminEmptyState>

      <UiPagination v-if="data && !error" :page="data.page" :page-size="data.pageSize" :total="data.total"
                    :page-sizes="view === 'grid' ? [fittedGalleryPageSize, 20] : undefined"
                    :auto-fit="view === 'table' ? explicitPageSize === undefined : undefined" :fit-paused="selectedRows.length > 0"
                    :fill-rows="fillTableRows"
                    :max-page-size="50" :busy="loadStatus === 'pending'" @page="changePage" @page-size="changePageSize"
                    @auto-size="useFittedPageSize" />
    </UiCard>
  </div>
  <AdminXPostImport v-if="xImportOpen" v-model:open="xImportOpen" @published="handleActionCompleted([])" />
  <AdminCaseActionDialog v-model:open="actionOpen" :action="pendingAction" :targets="actionTargets"
                         :entry-name="entryName" :prompt-only="promptOnly"
                         @busy="actionBusy = $event" @completed="handleActionCompleted" />
</template>

<style scoped>
.case-page {
  height: 100%;
}

.case-filters {
  flex: none;
  flex-direction: column;
  align-items: stretch;
  gap: 12px;
}

.case-toolbar,
.case-toolbar-controls,
.case-filter-options,
.case-chip-group {
  display: flex;
  align-items: center;
  gap: 8px;
}

.case-toolbar {
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 12px;
}

.case-toolbar-controls {
  min-width: 0;
  flex-wrap: wrap;
  justify-content: flex-end;
}

.case-search {
  width: 256px;
  max-width: 100%;
}

.case-views {
  flex: none;
}

.case-views button {
  display: grid;
  place-items: center;
  width: 27px;
  padding-inline: 0;
}

.case-views svg,
.case-search svg {
  flex: none;
  width: 14px;
  height: 14px;
}

.case-secondary-filters {
  display: flex;
  align-items: flex-start;
  gap: 8px;
  padding-top: 10px;
  border-top: 1px solid var(--border);
}

.case-filter-options {
  flex: 1;
  flex-wrap: wrap;
  min-width: 0;
  min-height: 32px;
  gap: 8px 12px;
}

.case-chip-group {
  --chip-background: var(--admin-blue-bg);
  --chip-foreground: var(--admin-blue-fg);
  flex-wrap: wrap;
  gap: 4px;
}

.case-chip-group-source {
  --chip-background: var(--admin-green-bg);
  --chip-foreground: var(--admin-green-fg);
}

.case-status-filters {
  max-width: 100%;
}

.case-status-filters :deep([data-slot='toggle-group-item']) {
  height: 26px;
}

.case-filters :deep(.case-filter-chip) {
  height: auto;
  min-height: 26px;
  max-width: 100%;
  gap: 4px;
  padding: 2px 6px;
  border: 1px solid transparent;
  color: var(--muted-foreground);
  font-weight: 500;
  overflow-wrap: anywhere;
  white-space: normal;
  text-align: start;
}

.case-filters :deep(.case-filter-chip:hover) {
  background: var(--muted);
  color: var(--foreground);
}

.case-filters :deep(.case-filter-chip:is([aria-pressed='true'], [data-state='on'])) {
  background: var(--chip-background);
  color: var(--chip-foreground);
}

.case-filter-icon {
  width: 13px;
  height: 13px;
  color: var(--chip-foreground);
}

.case-status-filters .case-filter-icon {
  width: 14px;
  height: 14px;
  color: currentColor;
}

.case-filter-count {
  padding-inline: 3px;
  border-radius: 4px;
  background: var(--muted);
  font-size: 10px;
  font-variant-numeric: tabular-nums;
  line-height: 1.5;
}

.case-status-filters .case-filter-count {
  min-width: 16px;
  padding-inline: 4px;
  background: color-mix(in srgb, var(--foreground) 6%, transparent);
  font-size: 11px;
  text-align: center;
}

.case-filter-chip:is([aria-pressed='true'], [data-state='on']) .case-filter-count {
  background: color-mix(in srgb, var(--chip-foreground) 12%, transparent);
}

.case-filter-error {
  color: var(--muted-foreground);
  font-size: 12px;
}

.case-filter-error button,
.case-work-title:hover {
  text-decoration: underline;
  text-underline-offset: 3px;
}

.case-page .case-panel {
  flex: 1 1 auto;
}

.case-panel :deep(.admin-empty) {
  flex: 1;
  align-content: center;
}

.case-panel :deep(.case-table) {
  min-width: 1020px;
  table-layout: fixed;
  border-collapse: separate;
  border-spacing: 0;
}

.case-panel :deep(.case-table-fill) { height: 100%; }
.case-panel :deep(.case-table-fill thead) { height: 0; }

.case-panel :deep(.case-table th) {
  position: sticky;
  z-index: 1;
  top: 0;
}

.case-panel :deep(.case-table :is(th, td)) {
  min-width: 0;
  padding: 10px 12px;
  border-bottom: 1px solid var(--border);
  vertical-align: middle;
}

.case-panel :deep(.case-table tbody tr:last-child td) {
  border-bottom: 0;
}

.case-panel :deep(.case-table th:nth-child(1)) { width: 42px; }
.case-panel :deep(.case-table th:nth-child(3)) { width: 8%; }
.case-panel :deep(.case-table th:nth-child(4)) { width: 9%; }
.case-panel :deep(.case-table th:nth-child(5)) { width: 11%; }
.case-panel :deep(.case-table th:nth-child(6)) { width: 8%; }
.case-panel :deep(.case-table th:nth-child(7)) { width: 12%; }
.case-panel :deep(.case-table th:nth-child(8)) { width: 250px; }

.case-panel :deep(.case-check-cell) { text-align: center; }
.case-panel :deep(.case-check-cell button) { vertical-align: middle; }
.case-row-actions { display: flex; align-items: center; justify-content: flex-end; gap: 6px; }
.case-selection-bar {
  display: flex;
  flex: none;
  align-items: center;
  flex-wrap: wrap;
  min-height: 49px;
  gap: 8px 12px;
  padding: 8px 14px;
  border-bottom: 1px solid var(--border);
  font-size: 13px;
}

.case-work {
  display: flex;
  align-items: center;
  gap: 12px;
}

.case-thumb {
  flex: 0 0 40px;
  height: 40px;
  border: 1px solid var(--border);
  border-radius: 8px;
  overflow: hidden;
  background: var(--muted);
}

.case-thumb img {
  display: block;
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.case-work-text {
  min-width: 0;
}

.case-work-title {
  font-size: 13px;
  font-weight: 600;
}

.case-work-title,
.case-prompt,
.case-model,
.case-source span {
  display: block;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.case-prompt {
  margin-top: 2px;
  color: var(--muted-foreground);
  font: 11px / 1.5 var(--font-mono, monospace);
}

.case-category {
  display: block;
  width: fit-content;
  max-width: 100%;
  padding: 1px 7px;
  overflow: hidden;
  border-radius: 5px;
  background: var(--muted);
  color: var(--foreground);
  font-size: 11px;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.case-model,
.case-date {
  font-size: 12px;
}

.case-date {
  color: var(--muted-foreground);
  font-variant-numeric: tabular-nums;
  white-space: nowrap;
}

.case-source {
  max-width: 100%;
}

.case-source svg {
  flex: none;
  width: 12px;
  height: 12px;
}

@media (max-width: 700px) {
  .case-toolbar-controls {
    flex: 1 0 100%;
  }

  .case-search {
    flex: 1;
  }
}
</style>

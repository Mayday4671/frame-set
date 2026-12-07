<script setup lang="ts">
import { Download, FileText, LayoutGrid, List, Minus, Pencil, Plus, RotateCcw, Search, Trash2, UploadCloud } from '@lucide/vue'
import { useToastManager } from 'reka-ui'
import type { AdminCaseDeletion, AdminCaseSummary, AdminOption, AdminPage, CaseReviewAction, CaseStatus } from '~/types/admin'

type ListAction = CaseReviewAction | 'delete'

interface CaseFilters {
  localTestMode: boolean
  categories: AdminOption[]
  statuses: { status: CaseStatus; count: number }[]
  sources: { key: string; name: string; count: number }[]
}

const route = useRoute()
const router = useRouter()
const props = defineProps<{ promptOnly?: boolean }>()
const promptOnly = computed(() => props.promptOnly === true)
const sectionPath = computed(() => promptOnly.value ? '/admin/prompts' : '/admin/cases')
const entryName = computed(() => promptOnly.value ? '纯提示词' : '案例')
const statusOrder: CaseStatus[] = ['PUBLISHED', 'PENDING_REVIEW', 'DRAFT', 'REJECTED', 'UNPUBLISHED']
const statusOptions = [
  { value: '', label: '全部' },
  ...statusOrder.map(value => ({ value, label: caseStatusLabels[value] })),
]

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
const pageSize = computed(() => explicitPageSize.value ?? (view.value === 'table' ? fittedPageSize.value : 10))
const search = ref(q.value)

function changeQuery(patch: Record<string, string | undefined>) {
  return router.replace({ query: { ...route.query, ...patch } })
}

function applySearch() {
  const value = search.value.trim()
  if (q.value !== value) return changeQuery({ q: value || undefined, page: undefined })
}

function chooseFilter(key: 'status' | 'category', value: string) {
  return changeQuery({ [key]: value || undefined, q: search.value.trim() || undefined, page: undefined })
}

function chooseSource(value: string) {
  return changeQuery({ source: undefined, sourceKey: value || undefined, q: search.value.trim() || undefined, page: undefined })
}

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
const { mutate } = useAdminAuth()
const { download, exporting } = useAdminExport()
const { add: notify } = useToastManager()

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

function caseLink(id: number, edit = false) {
  const currentPage = data.value?.page ?? page.value
  return {
    path: sectionPath.value + '/' + id,
    query: { ...route.query, page: currentPage === 1 ? undefined : String(currentPage), edit: edit ? '1' : undefined },
  }
}

function preloadCase(id: number) {
  prefetch(`/api/admin/cases/${id}`)
}

const failedCovers = reactive(new Set<number>())
const checkedIds = ref(new Set<number>())
const actionOpen = ref(false)
const pendingAction = ref<ListAction>('delete')
const actionTargets = ref<AdminCaseSummary[]>([])
const actionBusy = ref(false)
const actionError = ref('')
const actionNote = ref('')
const rows = computed(() => data.value?.items ?? [])
const localTestMode = computed(() => filters.value?.localTestMode === true)
const actionsFor = (status: CaseStatus) => filters.value ? caseReviewActions(status, localTestMode.value) : []
const selectedRows = computed(() => rows.value.filter(row => checkedIds.value.has(row.id)))
const allChecked = computed(() => selectedRows.value.length === 0 ? false
  : selectedRows.value.length === rows.value.length ? true : 'indeterminate')
const selectedReviewActions = computed(() => caseReviewOrder.map(action => ({
  action,
  targets: selectedRows.value.filter(row => actionsFor(row.status).includes(action)),
})).filter(item => item.targets.length))
const actionLabel = computed(() => pendingAction.value === 'delete' ? '删除' : caseActionLabel(pendingAction.value, localTestMode.value))
const actionTitle = computed(() => actionTargets.value.length === 1
  ? `${actionLabel.value}${entryName.value}` : `${actionLabel.value} ${actionTargets.value.length} 件${entryName.value}`)
const publicationPage = computed(() => promptOnly.value ? '纯提示词栏目' : '图库')
const actionDescription = computed(() => ({
  delete: '删除后，关联的收藏、反馈和审核记录会一并移除。',
  submit: '所选案例将进入待审核。',
  publish: localTestMode.value ? `所选内容将在本地测试${publicationPage.value}展示。` : `审核通过后，所选内容将在公开${publicationPage.value}展示。`,
  reject: '驳回原因会记入每件案例的审核记录。',
  republish: `所选内容将重新在公开${publicationPage.value}展示。`,
  withdraw: `所选内容将从公开${publicationPage.value}下架。`,
})[pendingAction.value])

function actionVariant(action: ListAction) {
  return action === 'delete' || action === 'withdraw' || action === 'reject' ? 'destructive-outline' : 'outline'
}

watch([status, category, source, sourceKey, q, page, pageSize], () => { checkedIds.value = new Set() })

function checkRow(id: number, checked: boolean | 'indeterminate') {
  if (actionBusy.value || loadStatus.value === 'pending') return
  if (checked === true) checkedIds.value.add(id)
  else checkedIds.value.delete(id)
}

function checkPage(checked: boolean | 'indeterminate') {
  if (actionBusy.value || loadStatus.value === 'pending') return
  checkedIds.value = new Set(checked === true ? rows.value.map(row => row.id) : [])
}

function confirmAction(action: ListAction, targets: AdminCaseSummary[]) {
  if (actionBusy.value || !targets.length || loadStatus.value === 'pending') return
  pendingAction.value = action
  actionTargets.value = targets.slice()
  actionError.value = ''
  actionNote.value = ''
  actionOpen.value = true
}

function setActionOpen(open: boolean) {
  if (!actionBusy.value) actionOpen.value = open
}

async function performAction() {
  const ids = actionTargets.value.map(item => item.id)
  const action = pendingAction.value
  const note = actionNote.value.trim() || null
  if (actionBusy.value || !ids.length || (action === 'reject' && !note)) return
  actionBusy.value = true
  actionError.value = ''
  try {
    let count = ids.length
    if (action === 'delete') {
      const result = ids.length === 1
        ? await mutate<AdminCaseDeletion>(`/api/admin/cases/${ids[0]}`, 'DELETE')
        : await mutate<AdminCaseDeletion>('/api/admin/cases/bulk-delete', 'POST', { ids })
      count = result.deleted
    } else if (ids.length === 1) {
      await mutate(`/api/admin/cases/${ids[0]}/review`, 'POST', { action, note })
    } else {
      const result = await mutate<{ updated: number }>('/api/admin/cases/bulk-review', 'POST', { ids, decision: { action, note } })
      count = result.updated
    }
    for (const id of ids) checkedIds.value.delete(id)
    actionOpen.value = false
    notify({ status: 'success', title: count ? `已${actionLabel.value} ${count} 件案例` : '所选案例已删除' })
    await Promise.all([refreshList(), refreshNuxtData('admin-shell-counts')])
  } catch (error) {
    actionError.value = adminErrorMessage(error, '操作未完成，请刷新列表后重试。')
  } finally {
    actionBusy.value = false
  }
}

function coverUrl(item: AdminCaseSummary) {
  return '/api/admin/cases/' + item.id + '/media/' + (item.mediaPosition ?? 1)
}

function changePage(value: number) {
  return changeQuery({ page: value === 1 ? undefined : String(value) })
}

function changePageSize(value: number) {
  return changeQuery({ pageSize: String(value), page: undefined })
}

function useFittedPageSize(value: number) {
  const firstIndex = ((data.value?.page ?? page.value) - 1) * (data.value?.pageSize ?? pageSize.value)
  const nextPage = Math.floor(firstIndex / value) + 1
  fittedPageSize.value = value
  if (explicitPageSize.value || nextPage !== page.value) {
    return changeQuery({ pageSize: undefined, page: nextPage === 1 ? undefined : String(nextPage) })
  }
}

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
        <div class="admin-segments" role="group" aria-label="案例状态">
          <button v-for="option in statusOptions" :key="option.value" type="button"
                  :aria-pressed="status === option.value" @click="chooseFilter('status', option.value)">
            {{ option.label }}
            <span v-if="totalCases !== undefined" class="case-filter-count">
              {{ option.value ? statusTotals[option.value] ?? 0 : totalCases }}
            </span>
          </button>
        </div>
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
          <UiButton :to="{ path: `${sectionPath}/new`, query: { ...route.query, kind: undefined } }" size="sm" aria-haspopup="dialog">
            <Plus aria-hidden="true" /> 新增{{ entryName }}
          </UiButton>
        </div>
      </div>
      <div class="case-secondary-filters">
        <div class="case-chip-group" role="group" aria-label="分类">
          <span aria-hidden="true">分类</span>
          <button v-for="option in categories" :key="option.key" type="button"
                  :aria-pressed="category === option.key" @click="chooseFilter('category', option.key)">
            {{ option.name }}
          </button>
        </div>
        <div class="case-chip-group" role="group" aria-label="来源">
          <span aria-hidden="true">来源</span>
          <button v-for="option in sources" :key="option.key" type="button"
                  :aria-pressed="sourceKey ? sourceKey === option.key : source ? source === option.name : option.key === ''"
                  @click="chooseSource(option.key)">
            {{ option.name }}
            <span v-if="option.count !== null" class="case-filter-count">{{ option.count }}</span>
          </button>
        </div>
        <span v-if="filterError" class="case-filter-error" role="status">
          筛选选项加载失败 <button type="button" @click="refreshFilters()">重试</button>
        </span>
        <UiButton type="button" variant="ghost" size="sm" :disabled="!hasFilters && !search" @click="clearFilters">
          <RotateCcw aria-hidden="true" /> 清空筛选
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
              {{ caseActionLabel(item.action, localTestMode) }} {{ item.targets.length }} 件
            </UiButton>
            <UiButton type="button" variant="destructive-outline" size="sm" :disabled="actionBusy || loadStatus === 'pending'"
                      @click="confirmAction('delete', selectedRows)"><Trash2 aria-hidden="true" /> 删除所选</UiButton>
            <UiButton type="button" variant="ghost" size="sm" :disabled="actionBusy" @click="checkPage(false)">取消选择</UiButton>
          </template>
        </div>
        <UiTable v-if="view === 'table'" :label="`${entryName}列表`" class="case-table">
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
                          :aria-label="`${caseActionLabel(action, localTestMode)} ${item.title}`" :disabled="actionBusy || loadStatus === 'pending'"
                          @click="confirmAction(action, [item])">
                  {{ caseActionLabel(action, localTestMode) }}
                </UiButton>
                <UiButton type="button" variant="destructive-outline" size="icon" class="size-7" :aria-label="`删除 ${item.title}`"
                          :disabled="actionBusy || loadStatus === 'pending'" @click="confirmAction('delete', [item])">
                  <Trash2 aria-hidden="true" />
                </UiButton>
              </div>
            </ShadcnTableCell>
          </ShadcnTableRow>
        </UiTable>
        <ul v-else class="case-gallery" aria-label="案例画廊">
          <li v-for="item in data.items" :key="item.id">
            <ShadcnCheckbox class="case-gallery-check" :model-value="checkedIds.has(item.id)" :aria-label="`选择 ${item.title}`"
                            :disabled="actionBusy || loadStatus === 'pending'" @update:model-value="checkRow(item.id, $event)" />
            <NuxtLink :to="caseLink(item.id)" class="case-gallery-card" aria-haspopup="dialog"
                      :data-selected="checkedIds.has(item.id)"
                      @pointerenter="preloadCase(item.id)" @focus="preloadCase(item.id)">
              <div class="case-gallery-cover">
                <p v-if="item.promptOnly" class="line-clamp-5 p-3 text-sm leading-relaxed text-muted-foreground break-words">{{ item.originalPrompt }}</p>
                <img v-else-if="item.mediaPosition !== null && !failedCovers.has(item.id)" :src="coverUrl(item)"
                     alt="" loading="lazy" @error="failedCovers.add(item.id)">
                <span class="admin-source-chip case-source" :title="item.sourceName">
                  <UploadCloud v-if="item.sourceType === 'IMPORTED'" aria-hidden="true" />
                  <span>{{ item.sourceName || '—' }}</span>
                </span>
              </div>
              <div class="case-gallery-body">
                <strong :title="item.title">{{ item.title }}</strong>
                <div class="case-gallery-meta">
                  <span :title="item.modelName ?? undefined">{{ item.promptOnly ? '纯提示词' : item.modelName || '—' }}</span>
                  <AdminCaseStatus :status="item.status" />
                </div>
              </div>
            </NuxtLink>
          </li>
        </ul>
      </template>
      <AdminEmptyState v-else :title="hasFilters ? `暂无符合筛选条件的${entryName}` : `暂无${entryName}`">
        <UiButton v-if="hasFilters" type="button" variant="outline" size="sm" @click="clearFilters">清除筛选</UiButton>
        <UiButton v-else to="/admin/imports" size="sm"><UploadCloud aria-hidden="true" /> 导入素材</UiButton>
      </AdminEmptyState>

      <UiPagination v-if="data && !error" :page="data.page" :page-size="data.pageSize" :total="data.total"
                    :auto-fit="view === 'table' ? explicitPageSize === undefined : undefined" :fit-paused="selectedRows.length > 0"
                    :max-page-size="50" :busy="loadStatus === 'pending'" @page="changePage" @page-size="changePageSize"
                    @auto-size="useFittedPageSize" />
    </UiCard>
  </div>
  <UiDialog :open="actionOpen" :title="actionTitle" :description="actionDescription"
            :close-on-esc="!actionBusy" :close-on-outside="!actionBusy" @update:open="setActionOpen">
    <p v-if="actionTargets.length === 1" class="mt-4 break-words text-sm">{{ actionTargets[0]?.title }}</p>
    <ShadcnLabel v-if="pendingAction === 'reject'" class="mt-4 grid gap-2">驳回原因
      <UiTextarea :model-value="actionNote" :disabled="actionBusy" maxlength="1000" rows="3" required
                  @update:model-value="actionNote = $event ?? ''" />
    </ShadcnLabel>
    <p v-if="actionError" class="mt-3 text-sm text-destructive" role="alert">{{ actionError }}</p>
    <template #footer>
      <UiButton type="button" variant="outline" :disabled="actionBusy" @click="setActionOpen(false)">取消</UiButton>
      <UiButton type="button" :variant="actionVariant(pendingAction) === 'destructive-outline' ? 'destructive' : 'default'"
                :disabled="actionBusy || (pendingAction === 'reject' && !actionNote.trim())" @click="performAction">
        {{ actionBusy ? '正在处理…' : `确认${actionLabel}` }}
      </UiButton>
    </template>
  </UiDialog>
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
.case-secondary-filters,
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
  flex-wrap: wrap;
  gap: 8px 16px;
  padding-top: 10px;
  border-top: 1px solid var(--border);
}

.case-chip-group {
  flex-wrap: wrap;
  gap: 4px;
}

.case-chip-group > span {
  margin-right: 4px;
  color: var(--muted-foreground);
  font-size: 11px;
}

.case-chip-group button {
  padding: 3px 9px;
  border-radius: 6px;
  color: var(--muted-foreground);
  font-size: 12px;
  overflow-wrap: anywhere;
}

.case-chip-group button:hover {
  background: var(--muted);
  color: var(--foreground);
}

.case-chip-group button[aria-pressed='true'] {
  background: var(--primary);
  color: var(--primary-foreground);
}

.case-filter-count {
  margin-left: 2px;
  font-variant-numeric: tabular-nums;
  opacity: .85;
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

.case-thumb img,
.case-gallery-cover img {
  display: block;
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.case-work-text {
  min-width: 0;
}

.case-work-title,
.case-gallery-body strong {
  font-size: 13px;
  font-weight: 600;
}

.case-work-title,
.case-prompt,
.case-model,
.case-source span,
.case-gallery-body strong,
.case-gallery-meta > span:first-child {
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

.case-gallery {
  display: grid;
  flex: 1;
  min-height: 0;
  grid-template-columns: repeat(auto-fill, minmax(min(144px, 100%), 1fr));
  align-content: start;
  gap: 14px;
  padding: 14px;
  overflow: auto;
}

.case-gallery li {
  position: relative;
  min-width: 0;
}

.case-gallery-check {
  position: absolute;
  z-index: 1;
  top: 8px;
  right: 8px;
  width: 22px;
  height: 22px;
  background: var(--card);
}

.case-gallery-card {
  display: block;
  overflow: hidden;
  border: 1px solid var(--border);
  border-radius: 11px;
  background: var(--card);
}

.case-gallery-card:hover { background: var(--muted); }
.case-gallery-card[data-selected='true'] { background: var(--selected); }

.case-gallery-card:focus-visible {
  outline-offset: 2px;
}

.case-gallery-cover {
  position: relative;
  aspect-ratio: 4 / 3;
  background: var(--muted);
}

.case-gallery-cover .case-source {
  position: absolute;
  top: 8px;
  left: 8px;
  max-width: calc(100% - 46px);
  background: var(--card);
}

.case-gallery-body {
  display: grid;
  gap: 5px;
  padding: 10px 12px;
}

.case-gallery-meta {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 5px;
  color: var(--muted-foreground);
  font-size: 11px;
}

.case-loading {
  padding: 30px 14px;
  color: var(--muted-foreground);
  text-align: center;
}

@media (min-width: 1080px) {
  .case-chip-group + .case-chip-group {
    padding-left: 16px;
    border-left: 1px solid var(--border);
  }
}

@media (min-width: 1250px) {
  .case-gallery {
    grid-template-columns: repeat(5, minmax(0, 1fr));
  }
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

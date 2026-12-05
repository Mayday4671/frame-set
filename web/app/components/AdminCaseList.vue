<script setup lang="ts">
import { LayoutGrid, List, Search, UploadCloud } from '@lucide/vue'
import type { AdminCaseSummary, AdminOption, AdminPage, CaseStatus } from '~/types/admin'

interface CaseFilters {
  categories: AdminOption[]
  statuses: { status: CaseStatus; count: number }[]
  sources: { key: string; name: string; count: number }[]
}

const route = useRoute()
const router = useRouter()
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
const pageSize = computed(() => [20, 50].includes(Number(route.query.pageSize)) ? Number(route.query.pageSize) : 10)
const view = computed(() => route.query.view === 'grid' ? 'grid' : 'table')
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
  status, category, source, sourceKey, q, page, pageSize,
})
const { data: filters, error: filterError, refresh: refreshFilters } = useAdminRead<CaseFilters>('/api/admin/cases/filters')
const { prefetch } = useAdminReadCache()

defineExpose({ refresh: () => Promise.all([refresh(), refreshFilters()]) })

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

function caseLink(id: number) {
  const currentPage = data.value?.page ?? page.value
  return {
    path: '/admin/cases/' + id,
    query: { ...route.query, page: currentPage === 1 ? undefined : String(currentPage) },
  }
}

function preloadCase(id: number) {
  prefetch(`/api/admin/cases/${id}`)
}

const failedCovers = reactive(new Set<number>())

function coverUrl(item: AdminCaseSummary) {
  return '/api/admin/cases/' + item.id + '/media/' + (item.mediaPosition ?? 1)
}

function changePage(value: number) {
  return changeQuery({ page: value === 1 ? undefined : String(value) })
}

function changePageSize(value: number) {
  return changeQuery({ pageSize: value === 10 ? undefined : String(value), page: undefined })
}
</script>

<template>
  <div class="admin-page-stack case-page">
    <h1 class="sr-only">案例管理</h1>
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
          <form class="admin-search-field case-search" role="search" aria-label="搜索案例" @submit.prevent="applySearch">
            <Search aria-hidden="true" />
            <input v-model="search" type="search" maxlength="240" aria-label="输入标题、模型或提示词"
                   placeholder="搜索标题、模型或提示词…">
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
          <UiButton to="/admin/imports" size="sm"><UploadCloud aria-hidden="true" /> 导入素材</UiButton>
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
      </div>
    </div>

    <UiCard class="admin-list-panel case-panel" :aria-busy="loadStatus === 'pending' || !data && !error">
      <AdminEmptyState v-if="error" title="案例加载失败" role="alert">
        <UiButton type="button" variant="outline" size="sm" @click="refresh()">重试</UiButton>
      </AdminEmptyState>
      <AdminLoading v-else-if="!data" label="正在加载案例" :variant="view === 'grid' ? 'grid' : 'table'" :columns="7" />
      <template v-else-if="data?.items.length">
        <UiTable v-if="view === 'table'" label="案例列表" class="case-table">
          <template #header>
            <ShadcnTableRow>
              <ShadcnTableHead scope="col">作品</ShadcnTableHead>
              <ShadcnTableHead scope="col">分类</ShadcnTableHead>
              <ShadcnTableHead scope="col">模型</ShadcnTableHead>
              <ShadcnTableHead scope="col">来源</ShadcnTableHead>
              <ShadcnTableHead scope="col">状态</ShadcnTableHead>
              <ShadcnTableHead scope="col">时间</ShadcnTableHead>
              <ShadcnTableHead scope="col" class="text-right">操作</ShadcnTableHead>
            </ShadcnTableRow>
          </template>
          <ShadcnTableRow v-for="item in data.items" :key="item.id">
            <ShadcnTableCell class="case-work-cell">
              <div class="case-work">
                <span class="case-thumb">
                  <img v-if="item.mediaPosition !== null && !failedCovers.has(item.id)" :src="coverUrl(item)"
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
              <NuxtLink :to="caseLink(item.id)" class="case-action" aria-haspopup="dialog"
                        @pointerenter="preloadCase(item.id)" @focus="preloadCase(item.id)"
                        :aria-label="`${item.status === 'PUBLISHED' ? '查看' : '编辑'} ${item.title}`">
                {{ item.status === 'PUBLISHED' ? '查看' : '编辑' }}
              </NuxtLink>
            </ShadcnTableCell>
          </ShadcnTableRow>
        </UiTable>
        <ul v-else class="case-gallery" aria-label="案例画廊">
          <li v-for="item in data.items" :key="item.id">
            <NuxtLink :to="caseLink(item.id)" class="case-gallery-card" aria-haspopup="dialog"
                      @pointerenter="preloadCase(item.id)" @focus="preloadCase(item.id)">
              <div class="case-gallery-cover">
                <img v-if="item.mediaPosition !== null && !failedCovers.has(item.id)" :src="coverUrl(item)"
                     alt="" loading="lazy" @error="failedCovers.add(item.id)">
                <span class="admin-source-chip case-source" :title="item.sourceName">
                  <UploadCloud v-if="item.sourceType === 'IMPORTED'" aria-hidden="true" />
                  <span>{{ item.sourceName || '—' }}</span>
                </span>
              </div>
              <div class="case-gallery-body">
                <strong :title="item.title">{{ item.title }}</strong>
                <div class="case-gallery-meta">
                  <span :title="item.modelName ?? undefined">{{ item.modelName || '—' }}</span>
                  <AdminCaseStatus :status="item.status" />
                </div>
              </div>
            </NuxtLink>
          </li>
        </ul>
      </template>
      <AdminEmptyState v-else :title="hasFilters ? '暂无符合筛选条件的案例' : '暂无案例'">
        <UiButton v-if="hasFilters" type="button" variant="outline" size="sm" @click="clearFilters">清除筛选</UiButton>
        <UiButton v-else to="/admin/imports" size="sm"><UploadCloud aria-hidden="true" /> 导入素材</UiButton>
      </AdminEmptyState>

      <UiPagination v-if="data && !error" :page="data.page" :page-size="data.pageSize" :total="data.total"
                    :busy="loadStatus === 'pending'" @page="changePage" @page-size="changePageSize" />
    </UiCard>
  </div>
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
}

.case-search {
  width: min(256px, 100%);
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
.case-action:hover,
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
  min-width: 820px;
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

.case-panel :deep(.case-table th:nth-child(1)) { width: 36%; }
.case-panel :deep(.case-table th:nth-child(2)) { width: 8%; }
.case-panel :deep(.case-table th:nth-child(3)) { width: 11%; }
.case-panel :deep(.case-table th:nth-child(4)) { width: 14%; }
.case-panel :deep(.case-table th:nth-child(5)) { width: 9%; }
.case-panel :deep(.case-table th:nth-child(6)) { width: 15%; }
.case-panel :deep(.case-table th:nth-child(7)) { width: 7%; }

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
.case-date,
.case-action {
  font-size: 12px;
}

.case-date {
  color: var(--muted-foreground);
  font-variant-numeric: tabular-nums;
  white-space: nowrap;
}

.case-action {
  font-weight: 500;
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
  min-width: 0;
}

.case-gallery-card {
  display: block;
  overflow: hidden;
  border: 1px solid var(--border);
  border-radius: 11px;
  background: var(--card);
}

.case-gallery-card:hover {
  border-color: var(--muted-foreground);
}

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
  max-width: calc(100% - 16px);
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

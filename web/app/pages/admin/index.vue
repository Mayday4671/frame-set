<script setup lang="ts">
import { CheckCircle2, FileText, UploadCloud } from '@lucide/vue'
import type { AdminCaseSummary, AdminImportBatch, AdminPage } from '~/types/admin'

/**
 * 管理后台运营工作台首页（/admin）。
 * 聚合展示案例与纯提示词计数指标、7/14/30 天导入趋势图、待上架草稿队列、最新作品与最近导入批次。
 */
interface Overview {
  totalCases: number
  publishedCases: number
  draftCases: number
  unpublishedCases: number
  pendingCases: number
  promptOnlyCases: number
  illustratedPublishedCases: number
  illustratedDraftCases: number
  illustratedUnpublishedCases: number
  illustratedPendingCases: number
}

interface ImportDay {
  date: string
  count: number
}

definePageMeta({ layout: 'admin', middleware: 'admin-auth' })
useSeoMeta({ title: '运营工作台', robots: 'noindex' })

const overview = useLazyFetch<Overview>('/api/admin/overview', { retry: 0, key: 'admin-shell-counts', dedupe: 'defer' })
const trend = useAdminRead<ImportDay[]>('/api/admin/overview/trend')
const drafts = useAdminRead<AdminPage<AdminCaseSummary>>('/api/admin/cases', {
  page: 1, pageSize: 4, status: 'DRAFT',
})
const latest = useAdminRead<AdminPage<AdminCaseSummary>>('/api/admin/cases', { page: 1, pageSize: 8 })
const imports = useAdminRead<AdminImportBatch[]>('/api/admin/imports')
const { prefetch } = useAdminReadCache()

const days = ref(14)
const windows = [7, 14, 30]
const stats = [
  { key: 'publishedCases', label: '已上架', status: 'PUBLISHED', description: '公开展示中的作品' },
  { key: 'draftCases', label: '草稿', status: 'DRAFT', description: '待完善或待上架' },
  { key: 'unpublishedCases', label: '已下架', status: 'UNPUBLISHED', description: '暂未公开展示' },
  { key: 'totalCases', label: '案例总数', status: '', description: '图文案例总数' },
] as const

const queue = computed(() => drafts.data.value?.items.slice(0, 4) ?? [])
const latestCases = computed(() => latest.data.value?.items ?? [])
const recentBatches = computed(() => imports.data.value?.slice(0, 3) ?? [])
const bars = computed(() => trend.data.value?.slice(-days.value) ?? [])
const scale = computed(() => Math.max(1, ...bars.value.map(bar => bar.count)))
const midScale = computed(() => Math.round(scale.value / 2))
const windowTotal = computed(() => bars.value.reduce((sum, day) => sum + day.count, 0))
const totalImported = computed(() => trend.data.value?.reduce((sum, day) => sum + day.count, 0))
const axisLabels = computed(() => {
  const list = bars.value
  if (!list.length) return []
  const format = (date: string) => date.slice(5)
  const first = list[0]!
  const middle = list[Math.floor(list.length / 2)]!
  const last = list[list.length - 1]!
  return [format(first.date), format(middle.date), format(last.date)]
})
const illustratedCounts = computed(() => {
  const data = overview.data.value
  if (!data) return undefined
  return {
    totalCases: data.totalCases - (data.promptOnlyCases ?? 0),
    publishedCases: data.illustratedPublishedCases ?? data.publishedCases,
    draftCases: data.illustratedDraftCases ?? data.draftCases,
    unpublishedCases: data.illustratedUnpublishedCases ?? data.unpublishedCases ?? 0,
  }
})
const publishShare = computed(() => illustratedCounts.value?.totalCases
  ? (illustratedCounts.value.publishedCases * 100 / illustratedCounts.value.totalCases).toFixed(1) : '0.0')
const hasDraftPrompts = computed(() => (overview.data.value?.draftCases ?? 0) > (illustratedCounts.value?.draftCases ?? 0))

/** 按案例类型返回对应的后台详情页路径 */
function casePath(item: AdminCaseSummary) {
  return `${item.promptOnly ? '/admin/prompts' : '/admin/cases'}/${item.id}`
}
</script>

<template>
  <div class="admin-page-stack dashboard-page">
    <h1 class="sr-only">工作台</h1>
    <UiCard v-if="overview.error.value" role="alert">
      <AdminEmptyState title="统计加载失败">
        <UiButton type="button" variant="outline" size="sm" @click="overview.refresh()">重试</UiButton>
      </AdminEmptyState>
    </UiCard>
    <div v-else class="dashboard-metrics" aria-label="案例统计">
      <UiCard v-for="stat in stats" :key="stat.key" class="dashboard-metric-card">
        <NuxtLink :to="{ path: '/admin/cases', query: stat.status ? { status: stat.status } : {} }" class="dashboard-metric">
          <span class="dashboard-metric-label">{{ stat.label }}</span>
          <span class="dashboard-metric-aside">
            <template v-if="stat.key === 'publishedCases' && overview.data.value">
              <span class="dashboard-dot dashboard-dot-green" /> {{ publishShare }}%
            </template>
            <UiBadge v-else-if="stat.key === 'draftCases' && illustratedCounts?.draftCases" variant="warning" class="rounded-full">
              <span class="dashboard-dot" /> 待上架
            </UiBadge>
            <span v-else-if="stat.key === 'unpublishedCases'" class="dashboard-dot dashboard-dot-muted" />
            <span v-else-if="stat.key === 'totalCases' && totalImported !== undefined">近 30 天 +{{ totalImported }}</span>
          </span>
          <strong v-if="illustratedCounts" class="dashboard-metric-value">{{ illustratedCounts[stat.key] }}</strong>
          <ShadcnSkeleton v-else class="h-6 w-12" aria-hidden="true" />
          <span class="dashboard-metric-hint">{{ stat.description }}</span>
        </NuxtLink>
      </UiCard>
    </div>

    <div class="dashboard-columns">
      <div class="dashboard-column dashboard-column-main">
        <UiCard class="dashboard-trend">
          <header class="dashboard-trend-header">
            <div><h2>近 {{ days }} 日收录趋势</h2><span>共入库 {{ windowTotal }} 条</span></div>
            <div class="admin-segments" role="group" aria-label="收录趋势时间范围">
              <button v-for="window in windows" :key="window" type="button" :aria-pressed="window === days" @click="days = window">
                {{ window }}天
              </button>
            </div>
          </header>
          <AdminEmptyState v-if="trend.error.value" title="收录趋势加载失败" role="alert">
            <UiButton type="button" variant="outline" size="sm" @click="trend.refresh()">重试</UiButton>
          </AdminEmptyState>
          <div v-else-if="bars.length" class="dashboard-chart">
            <div class="dashboard-chart-body">
              <div class="dashboard-y-axis" aria-hidden="true">
                <span>{{ scale }}</span>
                <span>{{ midScale }}</span>
                <span>0</span>
              </div>
              <ul class="dashboard-bars" :style="{ '--dashboard-days': bars.length }" :aria-label="`近 ${days} 日导入量`">
                <li v-for="bar in bars" :key="bar.date" tabindex="0">
                  <span class="sr-only">{{ bar.date }}，{{ bar.count }} 条</span>
                  <span class="dashboard-bar-tip" aria-hidden="true">{{ bar.date.slice(5) }} · {{ bar.count }} 条</span>
                  <span class="dashboard-bar" :class="{ 'dashboard-bar-active': bar.count > 0 }"
                        :style="{ height: `${Math.max(bar.count / scale * 100, 3)}%` }" aria-hidden="true" />
                </li>
              </ul>
            </div>
            <div class="dashboard-x-axis" aria-hidden="true">
              <span v-for="(label, idx) in axisLabels" :key="idx">{{ label }}</span>
            </div>
          </div>
          <AdminLoading v-else label="正在加载收录趋势" variant="chart" />
        </UiCard>

        <UiCard class="dashboard-latest admin-list-panel">
          <header class="admin-card-header">
            <h2>最近案例</h2>
            <NuxtLink class="dashboard-more" to="/admin/cases">查看全部</NuxtLink>
          </header>
          <AdminEmptyState v-if="latest.error.value" title="案例加载失败" role="alert">
            <UiButton type="button" variant="outline" size="sm" @click="latest.refresh()">重试</UiButton>
          </AdminEmptyState>
          <UiTable v-else-if="latestCases.length" class="dashboard-case-table" label="最近案例">
            <template #header>
              <ShadcnTableRow>
                <ShadcnTableHead scope="col">作品</ShadcnTableHead>
                <ShadcnTableHead scope="col">来源</ShadcnTableHead>
                <ShadcnTableHead scope="col">模型</ShadcnTableHead>
                <ShadcnTableHead scope="col">状态</ShadcnTableHead>
                <ShadcnTableHead scope="col" class="text-right">操作</ShadcnTableHead>
              </ShadcnTableRow>
            </template>
            <ShadcnTableRow v-for="item in latestCases" :key="item.id">
              <ShadcnTableCell>
                  <NuxtLink :to="casePath(item)" class="dashboard-case-link"
                          @pointerenter="prefetch(`/api/admin/cases/${item.id}`)" @focus="prefetch(`/api/admin/cases/${item.id}`)">
                    <FileText v-if="item.promptOnly" :size="18" class="shrink-0 text-muted-foreground" aria-label="纯提示词" />
                    <img v-else class="admin-record-thumb" :src="`/api/admin/cases/${item.id}/media/${item.mediaPosition ?? 1}`" alt="" width="32" height="32" loading="lazy">
                  <span>{{ item.title }}</span>
                </NuxtLink>
              </ShadcnTableCell>
              <ShadcnTableCell><span class="admin-source-chip"><UploadCloud aria-hidden="true" />{{ item.sourceName }}</span></ShadcnTableCell>
              <ShadcnTableCell>{{ item.modelName ?? '—' }}</ShadcnTableCell>
              <ShadcnTableCell><AdminCaseStatus :status="item.status" /></ShadcnTableCell>
                <ShadcnTableCell class="text-right"><NuxtLink class="dashboard-more" :to="casePath(item)"
                                                           :aria-label="`查看案例 ${item.title}`">查看</NuxtLink></ShadcnTableCell>
            </ShadcnTableRow>
          </UiTable>
          <AdminLoading v-else-if="!latest.data.value" label="正在加载最近案例" />
          <AdminEmptyState v-else title="暂无案例" />
        </UiCard>
      </div>

      <div class="dashboard-column dashboard-column-side">
        <UiCard class="dashboard-queue">
          <header class="admin-card-header">
            <h2>待上架草稿 <span v-if="overview.data.value" class="admin-source-chip">{{ overview.data.value.draftCases }}</span></h2>
            <div class="flex flex-wrap items-center gap-3">
              <NuxtLink class="dashboard-more" to="/admin/cases?status=DRAFT">查看草稿案例</NuxtLink>
              <NuxtLink v-if="hasDraftPrompts" class="dashboard-more" to="/admin/prompts?status=DRAFT">查看草稿提示词</NuxtLink>
            </div>
          </header>
          <AdminEmptyState v-if="drafts.error.value" title="草稿队列加载失败" role="alert">
            <UiButton type="button" variant="outline" size="sm" @click="drafts.refresh()">重试</UiButton>
          </AdminEmptyState>
          <ul v-else-if="queue.length" class="dashboard-records">
            <li v-for="item in queue" :key="item.id">
              <div class="dashboard-record">
                  <FileText v-if="item.promptOnly" :size="18" class="shrink-0 text-muted-foreground" aria-label="纯提示词" />
                  <img v-else class="admin-record-thumb" :src="`/api/admin/cases/${item.id}/media/${item.mediaPosition ?? 1}`" alt="" width="32" height="32" loading="lazy">
                <span class="admin-record-text"><strong>{{ item.title }}</strong><small>{{ item.category }}<template v-if="item.modelName"> · {{ item.modelName }}</template></small></span>
                  <UiButton :to="`${casePath(item)}?status=DRAFT`" size="sm">处理</UiButton>
              </div>
            </li>
          </ul>
          <AdminLoading v-else-if="!drafts.data.value" label="正在加载待上架草稿" variant="list" :rows="2" :columns="2" />
          <AdminEmptyState v-else :icon="CheckCircle2" title="暂无待上架草稿" />
        </UiCard>

        <UiCard class="dashboard-fill">
          <header class="admin-card-header">
            <h2>最近导入</h2>
            <NuxtLink class="dashboard-more" to="/admin/imports">素材导入</NuxtLink>
          </header>
          <AdminEmptyState v-if="imports.error.value" title="导入记录加载失败" role="alert">
            <UiButton type="button" variant="outline" size="sm" @click="imports.refresh()">重试</UiButton>
          </AdminEmptyState>
          <ul v-else-if="recentBatches.length" class="dashboard-records">
            <li v-for="batch in recentBatches" :key="batch.id">
              <div class="dashboard-record dashboard-import">
                <span class="admin-record-text"><strong>{{ batch.sourceName }}</strong><small>{{ formatAdminTime(batch.createdAt) }} · {{ batch.createdBy }}</small></span>
                <UiBadge variant="outline">+{{ batch.importedCases }} 条</UiBadge>
              </div>
            </li>
          </ul>
          <AdminLoading v-else-if="!imports.data.value" label="正在加载最近导入" variant="list" :rows="3" :columns="2" />
          <AdminEmptyState v-else :icon="UploadCloud" title="暂无导入记录" />
        </UiCard>
      </div>
    </div>
  </div>
</template>

<style scoped>
.dashboard-metrics, .dashboard-columns, .dashboard-column { display: grid; min-width: 0; gap: 12px; }
.dashboard-metrics { grid-template-columns: repeat(4, minmax(0, 1fr)); }
.dashboard-metric {
  display: grid;
  grid-template-columns: minmax(0, 1fr) auto;
  align-content: space-between;
  align-items: center;
  gap: 6px 10px;
  min-height: 89px;
  padding: 12px 16px;
  border-radius: inherit;
}
.dashboard-metric:focus-visible { outline-offset: -3px; }
.dashboard-metric-label { color: var(--muted-foreground); font-size: 12px; }
.dashboard-metric-aside, .dashboard-metric-hint { color: var(--muted-foreground); font-size: 11px; text-align: end; }
.dashboard-metric-aside { display: flex; align-items: center; justify-content: flex-end; gap: 5px; min-height: 21px; }
.dashboard-metric-value { font-size: 24px; font-weight: 650; font-variant-numeric: tabular-nums; }
.dashboard-dot { display: inline-block; width: 6px; height: 6px; border-radius: 50%; background: currentColor; }
.dashboard-dot-green { background: var(--admin-green-fg); }
.dashboard-dot-muted { background: var(--muted-foreground); opacity: .5; }
.dashboard-columns { flex: 1; grid-template-columns: minmax(0, 1fr); }
.dashboard-column-main { grid-template-rows: minmax(178px, auto) minmax(0, 1fr); }
.dashboard-column-side { grid-template-columns: repeat(2, minmax(0, 1fr)); }
.dashboard-trend { display: grid; grid-template-rows: auto 1fr; padding: 14px 16px 16px; gap: 12px; }
.dashboard-trend-header { display: flex; align-items: center; justify-content: space-between; gap: 8px; }
.dashboard-trend-header > div:first-child { display: flex; align-items: baseline; flex-wrap: wrap; gap: 5px 8px; }
.dashboard-trend-header > div:first-child span { color: var(--muted-foreground); font-size: 11px; }
.dashboard-trend-header .admin-segments button { min-height: 20px; padding-inline: 6px; font-size: 11px; }
.dashboard-chart { display: grid; grid-template-rows: 1fr auto; gap: 6px; min-height: 118px; }
.dashboard-chart-body { display: grid; grid-template-columns: auto minmax(0, 1fr); gap: 8px; min-height: 96px; }
.dashboard-y-axis { display: flex; flex-direction: column; justify-content: space-between; min-width: 20px; text-align: end; color: var(--muted-foreground); font-size: 10px; font-variant-numeric: tabular-nums; line-height: 1; }
.dashboard-x-axis { display: flex; justify-content: space-between; padding-inline-start: 28px; color: var(--muted-foreground); font-size: 10px; font-variant-numeric: tabular-nums; }
.dashboard-bars {
  position: relative;
  display: grid;
  grid-template-columns: repeat(var(--dashboard-days), minmax(0, 1fr));
  align-items: end;
  gap: 4px;
  min-height: 96px;
  padding: 0 2px;
  background-image:
    linear-gradient(to bottom, color-mix(in srgb, var(--border) 60%, transparent) 1px, transparent 1px),
    linear-gradient(to bottom, color-mix(in srgb, var(--border) 45%, transparent) 1px, transparent 1px),
    linear-gradient(to top, var(--border) 1px, transparent 1px);
  background-size: 100% 1px;
  background-position: 0 0, 0 50%, 0 100%;
  background-repeat: no-repeat;
}
.dashboard-bars li { position: relative; display: flex; justify-content: center; align-items: flex-end; height: 100%; outline: none; }
.dashboard-bar { width: min(100%, 24px); min-height: 3px; background: var(--admin-bar); border-radius: 3px 3px 0 0; transition: height .2s ease, background-color .15s ease; }
.dashboard-bar-active { background: color-mix(in srgb, var(--primary) 58%, var(--admin-bar)); }
.dashboard-bars li:is(:hover, :focus-visible) .dashboard-bar { background: var(--primary); }
.dashboard-bar-tip {
  position: absolute;
  bottom: calc(100% + 4px);
  left: 50%;
  z-index: 4;
  translate: -50% 0;
  pointer-events: none;
  opacity: 0;
  padding: 3px 7px;
  border: 1px solid var(--border);
  border-radius: 6px;
  background: var(--card);
  color: var(--foreground);
  box-shadow: 0 4px 12px #0002;
  font-size: 11px;
  font-variant-numeric: tabular-nums;
  white-space: nowrap;
  transition: opacity .14s ease;
}
.dashboard-bars li:is(:hover, :focus-visible) .dashboard-bar-tip { opacity: 1; }
.dashboard-fill { min-width: 0; }
.dashboard-latest { align-self: start; min-height: 0; }
.dashboard-case-table { min-width: 610px; }
.dashboard-case-link { display: flex; align-items: center; gap: 10px; min-width: 170px; font-weight: 500; }
.dashboard-case-link:hover span, .dashboard-more:hover { text-decoration: underline; text-underline-offset: 3px; }
.dashboard-case-link img, .dashboard-record img { width: 32px; height: 32px; flex: none; }
.dashboard-more { color: var(--muted-foreground); font-size: 12px; white-space: nowrap; }
.dashboard-records { display: grid; gap: 8px; padding: 12px 14px 14px; }
.dashboard-record { display: flex; align-items: center; min-height: 48px; gap: 8px; padding: 6px 8px; border: 1px solid var(--border); border-radius: 8px; background: var(--background); }
.dashboard-record strong { font-size: 12px; font-weight: 550; }
.dashboard-record small { font-size: 11px; }
.dashboard-record > :last-child { flex-shrink: 0; }
.dashboard-record a { height: 28px; }
.dashboard-import { min-height: 56px; padding-inline: 12px; }
@media (width > 1080px) {
  .dashboard-columns {
    grid-template-columns: minmax(0, 2fr) minmax(280px, .98fr);
    grid-template-rows: minmax(240px, max-content) minmax(0, 1fr);
    gap: 12px 14px;
  }
  .dashboard-column {
    grid-row: span 2;
    grid-template-columns: minmax(0, 1fr);
    grid-template-rows: minmax(240px, max-content) minmax(0, 1fr);
    grid-template-rows: subgrid;
  }
}
@media (max-width: 850px) { .dashboard-metrics { grid-template-columns: repeat(2, minmax(0, 1fr)); } }
@media (max-width: 620px) {
  .dashboard-column-side { grid-template-columns: minmax(0, 1fr); }
  .dashboard-metric { padding: 10px; }
  .dashboard-metric-hint { display: none; }
}
</style>

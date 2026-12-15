<script setup lang="ts">
/**
 * 管理后台运营工作台首页（/admin）。
 * 聚合展示案例与纯提示词计数指标、7/14/30 天导入趋势图、待上架草稿队列、最新作品与最近导入批次。
 */
import { Archive, CalendarDays, CheckCircle2, FilePenLine, FileText, FolderDown, ImageOff, Images, Plus, UploadCloud } from '@lucide/vue'
import type { AdminCaseSummary, AdminImportBatch, AdminPage } from '~/types/admin'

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

const overview = useLazyFetch<Overview>('/api/admin/overview', { retry: 0, key: 'admin-shell-counts', dedupe: 'defer' })
const trend = useAdminRead<ImportDay[]>('/api/admin/overview/trend')
const drafts = useAdminRead<AdminPage<AdminCaseSummary>>('/api/admin/cases', {
  page: 1, pageSize: 4, status: 'DRAFT',
})
const latest = useAdminRead<AdminPage<AdminCaseSummary>>('/api/admin/cases', { page: 1, pageSize: 6, promptOnly: false })
const imports = useAdminRead<AdminImportBatch[]>('/api/admin/imports')
const { prefetch } = useAdminReadCache()

const days = useState('admin-workbench-period', () => 14)
const windows = [7, 14, 30].map(value => ({ value: String(value), label: value + ' 天' }))
const stats = [
  { key: 'totalCases', label: '图文案例', status: '', icon: Images, tone: 'var(--primary)' },
  { key: 'publishedCases', label: '已上架', status: 'PUBLISHED', icon: CheckCircle2, tone: 'var(--admin-green-fg)' },
  { key: 'draftCases', label: '草稿', status: 'DRAFT', icon: FilePenLine, tone: 'var(--admin-amber-fg)' },
  { key: 'unpublishedCases', label: '已下架', status: 'UNPUBLISHED', icon: Archive, tone: 'var(--muted-foreground)' },
] as const
const date = useState('admin-work-date', () => new Date().toISOString())
const today = computed(() => new Intl.DateTimeFormat('zh-CN', {
  month: 'long', day: 'numeric', weekday: 'long', timeZone: 'Asia/Shanghai',
}).format(new Date(date.value)))

const queue = computed(() => drafts.data.value?.items.slice(0, 4) ?? [])
const latestCases = computed(() => latest.data.value?.items ?? [])
const failedCovers = reactive(new Set<number>())
watch([queue, latestCases], () => failedCovers.clear())

function coverUrl(item: AdminCaseSummary) {
  return `/api/admin/cases/${item.id}/media/${item.mediaPosition ?? 1}`
}

const recentBatches = computed(() => imports.data.value?.slice(0, 3) ?? [])
const series = computed(() => trend.data.value?.slice(-days.value) ?? [])
const windowTotal = computed(() => series.value.reduce((sum, day) => sum + day.count, 0))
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
const extraStats = computed(() => {
  const counters = illustratedCounts.value
  const rate = counters?.totalCases ? (100 * counters.publishedCases / counters.totalCases).toFixed(1) : '0.0'
  const total = trend.data.value?.reduce((sum, day) => sum + day.count, 0)
  return {
    totalCases: total == null ? '' : `近 30 天入库 ${total} 条`,
    publishedCases: `上架占比 ${rate}%`,
    draftCases: '待完善或待上架',
    unpublishedCases: '暂未公开展示',
  }
})
const hasDraftPrompts = computed(() => (overview.data.value?.draftCases ?? 0) > (illustratedCounts.value?.draftCases ?? 0))

/** 按案例类型返回对应的后台详情页路径 */
function casePath(item: AdminCaseSummary) {
  return `${item.promptOnly ? '/admin/prompts' : '/admin/cases'}/${item.id}?from=workbench`
}
</script>

<template>
  <div class="workbench">
    <h1 class="sr-only">工作台</h1>
    <div class="shortcuts">
      <span><CalendarDays aria-hidden="true" />{{ today }}</span>
      <UiButton to="/admin/imports" variant="outline"><UploadCloud aria-hidden="true" />导入素材</UiButton>
      <UiButton to="/admin/cases/new?from=workbench"><Plus aria-hidden="true" />新增案例</UiButton>
    </div>

    <div class="overview">
      <section class="summary" aria-label="图文案例统计">
        <AdminEmptyState v-if="overview.error.value" title="统计加载失败" role="alert">
          <UiButton type="button" variant="outline" @click="overview.refresh()">重试</UiButton>
        </AdminEmptyState>
        <div v-else class="metrics">
          <NuxtLink v-for="stat in stats" :key="stat.key" :title="extraStats[stat.key]" :to="{ path: '/admin/cases', query: stat.status ? { status: stat.status } : {} }">
            <span><component :is="stat.icon" :style="{ color: stat.tone }" aria-hidden="true" />{{ stat.label }}</span>
            <strong v-if="illustratedCounts">{{ illustratedCounts[stat.key].toLocaleString('en-US') }}</strong>
            <ShadcnSkeleton v-else class="mt-2 h-8 w-16" />
          </NuxtLink>
        </div>
        <header>
          <h2>收录趋势</h2>
          <span v-if="trend.data.value" class="period" aria-live="polite">近 {{ days }} 天入库 <b>{{ windowTotal }}</b> 条</span>
          <UiSegmentedControl class="trend-period" label="收录趋势时间范围" :options="windows"
                              :model-value="String(days)" @update:model-value="days = Number($event)" />
        </header>
        <AdminEmptyState v-if="trend.error.value" title="收录趋势加载失败" role="alert">
          <UiButton type="button" variant="outline" @click="trend.refresh()">重试</UiButton>
        </AdminEmptyState>
        <AdminTrendChart v-else-if="series.length" :days="series" />
        <AdminLoading v-else-if="!trend.data.value" label="正在加载收录趋势" variant="chart" />
        <AdminEmptyState v-else title="暂无收录记录" />
      </section>

      <section class="queue">
        <header>
          <h2>待上架草稿</h2>
          <span v-if="overview.data.value" class="count">{{ overview.data.value.draftCases }}</span>
          <NuxtLink class="more" to="/admin/cases?status=DRAFT">案例</NuxtLink>
          <NuxtLink v-if="hasDraftPrompts" class="more" to="/admin/prompts?status=DRAFT">提示词</NuxtLink>
        </header>
        <AdminEmptyState v-if="drafts.error.value" title="草稿队列加载失败" role="alert">
          <UiButton type="button" variant="outline" @click="drafts.refresh()">重试</UiButton>
        </AdminEmptyState>
        <ul v-else-if="queue.length">
          <li v-for="item in queue" :key="item.id">
            <NuxtLink :to="casePath(item)" class="draft" @pointerenter="prefetch(`/api/admin/cases/${item.id}`)" @focus="prefetch(`/api/admin/cases/${item.id}`)">
              <span v-if="item.promptOnly" class="draft-cover" aria-label="纯提示词"><FileText aria-hidden="true" /></span>
              <img v-else-if="item.mediaPosition !== null && !failedCovers.has(item.id)" class="draft-cover"
                   @vue:mounted="$event.el?.complete && !$event.el.naturalWidth && failedCovers.add(item.id)"
                   :src="coverUrl(item)" alt="" @error="failedCovers.add(item.id)">
              <span v-else class="draft-cover"><ImageOff :aria-label="item.mediaPosition === null ? '暂无封面' : '封面加载失败'" /></span>
              <span class="copy"><b>{{ item.title }}</b><small>{{ item.promptOnly ? '纯提示词' : item.category }}<template v-if="item.modelName"> · {{ item.modelName }}</template></small></span>
            </NuxtLink>
            <UiButton :to="casePath(item)" variant="outline" size="sm" :aria-label="`处理草稿 ${item.title}`">处理</UiButton>
          </li>
        </ul>
        <AdminLoading v-else-if="!drafts.data.value" label="正在加载待上架草稿" variant="list" :rows="3" :columns="2" />
        <AdminEmptyState v-else :icon="CheckCircle2" title="暂无待上架草稿" />
      </section>
    </div>
    <section class="recent">
      <header><h2>最近案例</h2><NuxtLink class="more" to="/admin/cases">全部案例</NuxtLink></header>
      <AdminEmptyState v-if="latest.error.value" title="案例加载失败" role="alert">
        <UiButton type="button" variant="outline" @click="latest.refresh()">重试</UiButton>
      </AdminEmptyState>
      <div v-else-if="latestCases.length" class="previews">
        <NuxtLink v-for="item in latestCases" :key="item.id" :to="casePath(item)" class="copy"
                  @pointerenter="prefetch(`/api/admin/cases/${item.id}`)" @focus="prefetch(`/api/admin/cases/${item.id}`)">
          <div class="preview-cover">
            <AdminMediaGlow :radius="11" />
            <UiImageReveal v-if="item.mediaPosition !== null && !failedCovers.has(item.id)" class="size-full">
              <img class="absolute inset-0 size-full object-cover object-[center_30%]"
                   @vue:mounted="$event.el?.complete && !$event.el.naturalWidth && failedCovers.add(item.id)"
                   :src="coverUrl(item)" alt="" @error="failedCovers.add(item.id)">
            </UiImageReveal>
            <ImageOff v-else :aria-label="item.mediaPosition === null ? '暂无封面' : '封面加载失败'" />
          </div>
          <span class="caption"><b>{{ item.title }}</b><AdminCaseStatus :status="item.status" /></span>
          <small>{{ item.modelName || item.sourceName }}</small>
        </NuxtLink>
      </div>
      <AdminLoading v-else-if="!latest.data.value" label="正在加载最近案例" />
      <AdminEmptyState v-else title="暂无案例" />
    </section>
    <section class="batches">
      <h2>最近导入</h2>
      <span v-if="imports.error.value" role="alert">导入记录加载失败 <UiButton type="button" variant="outline" size="sm" @click="imports.refresh()">重试</UiButton></span>
      <template v-else-if="recentBatches.length">
        <div v-for="batch in recentBatches" :key="batch.id" :title="batch.createdBy">
          <FolderDown aria-hidden="true" /><b>{{ batch.sourceName }}</b>
          <time :datetime="batch.createdAt">{{ formatAdminTime(batch.createdAt) }}</time><b>+{{ batch.importedCases }} 条</b>
        </div>
      </template>
      <span v-else role="status">{{ imports.data.value ? '暂无导入记录' : '正在加载导入记录…' }}</span>
      <NuxtLink class="more" to="/admin/imports">导入历史</NuxtLink>
    </section>
  </div>
</template>

<style scoped>
.workbench { display: grid; gap: var(--admin-gap); }
.shortcuts, header, .metrics span, .batches, .batches div, .draft, li, .caption {
  display: flex;
  align-items: center;
  gap: .8em;
}
.shortcuts > span, .metrics span { display: flex; align-items: center; gap: .6em; color: var(--muted-foreground); }
.shortcuts > span { margin-inline-end: auto; font-size: var(--admin-label); }
.shortcuts svg, .batches svg, .metrics svg { width: 1.15em; height: 1.15em; }
.overview { display: grid; grid-template-columns: minmax(0, 1.94fr) minmax(360px, 1fr); gap: var(--admin-gap); }
.overview > section {
  min-width: 0;
  display: flex;
  flex-direction: column;
  min-height: clamp(368px, calc((var(--admin-body-height) - var(--admin-control-height) - var(--admin-gap)) * .55), 695px);
  padding: var(--admin-gap) clamp(18px, 1.48vw, 40px);
  border: 1px solid var(--border);
  border-radius: 14px;
  background: var(--card);
}
.metrics { display: grid; grid-template-columns: repeat(4, minmax(0,1fr)); padding-block-end: 1.32em; border-bottom: 1px solid var(--border); margin-bottom: 1.1em; }
.metrics a + a { padding-inline-start: 1.8em; border-inline-start: 1px solid var(--border); }
.metrics strong { display: block; margin-top: .12em; line-height: 1.2; letter-spacing: -.035em; font-weight: 640; font-size: clamp(1.8rem, 1rem + 1.14vw, 3.25rem); }
.period, .more, .count, .batches { font-size: var(--admin-label); }
.period, .count, small, .batches time, .batches svg { color: var(--muted-foreground); }
.period b { color: var(--foreground); }
.trend-period, header .more:first-of-type { margin-inline-start: auto; }
.trend-period { display: flex; }
.trend-period :deep(.ui-segmented) { padding: 2px; }
.trend-period :deep(button[data-state="on"]:hover) { filter: brightness(.92); }
.trend-period :deep(button) { min-height: 0; font-size: var(--admin-small); padding-inline: .95em; height: calc(var(--admin-control-height) - 6px); }
.more, .workbench a:is(:hover, :focus-visible) b, .metrics a:hover strong { color: var(--primary); }
.more:hover { text-decoration: underline; text-underline-offset: .2em; }
.count { background: var(--muted); padding: .1em .5em; border-radius: 6px; }
.queue ul { flex: 1; display: grid; grid-template-rows: repeat(4, 1fr); margin-top: .75em; }
li { min-width: 0; justify-content: space-between; padding-block: .55em; }
li + li { border-top: 1px solid var(--border); }
.draft { min-width: 0; flex: 1; gap: 1em; }
.draft-cover, .preview-cover {
  display: grid;
  place-items: center;
  object-fit: cover;
  object-position: center 30%;
  background: var(--muted);
  color: var(--muted-foreground);
}
.draft-cover { width: clamp(56px,7.2dvh,103px); aspect-ratio: 1.32; flex: none; border-radius: 8px; }
.copy { display: grid; min-width: 0; gap: .25em; }
.copy b, small { min-width: 0; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
small { font-size: var(--admin-small); }
.previews { display: grid; grid-template-columns: repeat(5,minmax(0,1fr)); gap: var(--admin-gap); margin-top: 1em; }
.previews > :nth-child(n+6) { display: none; }
.preview-cover { position: relative; overflow: hidden; width: 100%; height: clamp(116px, 17.3dvh, 280px); border-radius: 11px; }
.caption { justify-content: space-between; margin-top: .46em; }
.batches { padding-top: var(--admin-gap); border-top: 1px solid var(--border); justify-content: space-between; flex-wrap: wrap; }
.batches div { white-space: nowrap; }
.batches > span { flex: 1; text-align: center; }
@container workspace (min-width: 1840px) {
  .previews { grid-template-columns: repeat(6, minmax(0,1fr)); }
  .previews > :nth-child(6) { display: grid; }
}
@media (max-height: 920px) {
  .workbench { gap: 14px; }
  .overview > section { padding-block: 14px; min-height: 340px; }
  .preview-cover { height: clamp(105px, 16dvh, 155px); }
  .batches { padding-top: 14px; }
}
/* 双栏时将剩余高度分给趋势图和案例封面，窄屏堆叠后按内容自然滚动。 */
@container workspace (width > 930px) {
  .workbench { display: flex; flex-direction: column; min-height: 100%; }
  .overview { flex-grow: 1; }
  .recent { display: flex; flex-direction: column; flex-grow: 1; }
  .previews { flex-grow: 1; }
  .previews > .copy { grid-template-rows: 1fr auto auto; }
  .preview-cover { height: auto; min-height: clamp(100px, 16dvh, 280px); }
  .batches { padding-top: var(--admin-padding-block); }
  @media (max-height: 800px) {
    .workbench { gap: 10px; }
    .overview > section { padding-block: 10px; min-height: 320px; }
    .previews { margin-top: .6em; }
    .preview-cover { min-height: 96px; }
  }
}
@container workspace (max-width: 1180px) {
  .previews { grid-template-columns: repeat(4,minmax(0,1fr)); }
  .previews > :nth-child(5) { display: none; }
  .metrics a + a { padding-inline-start: .95em; }
  .batches div { gap: .45em; }
}
@container workspace (max-width: 930px) {
  .overview { grid-template-columns: 1fr; }
  .previews { grid-template-columns: repeat(3,minmax(0,1fr)); }
  .previews > :nth-child(4) { display: none; }
  .batches { display: grid; grid-template-columns: 1fr auto; }
  .batches div, .batches > span { grid-column: span 2; }
  .batches .more { grid-area: 1/2; }
}
@container workspace (max-width: 640px) {
  .shortcuts > span { display: none; }
  .metrics, .previews { grid-template-columns: repeat(2,minmax(0,1fr)); }
  .previews > :nth-child(4) { display: grid; }
  .metrics { row-gap: 1.25em; }
  .metrics a:nth-child(3) { border: 0; padding: 0; }
  header, .shortcuts, .batches div { flex-wrap: wrap; }
  .period { display: none; }
  .trend-period :deep(button) { padding-inline: .42em; }
  .trend-period { margin: 0; }
  .draft-cover { width: 44px; }
  .overview > section { padding: 14px; }
}
@container workspace (max-width: 395px) {
  .previews { grid-template-columns: minmax(0, 1fr); }
}
</style>

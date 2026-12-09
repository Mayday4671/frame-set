<script setup lang="ts">
import { Check, MessageSquare, RotateCcw, Search } from '@lucide/vue'
import { useDebounceFn } from '@vueuse/core'
import { useToastManager } from 'reka-ui'
import type { AdminPage } from '~/types/admin'

/** 后台问题反馈列表项结构 */
interface Feedback {
  /** 反馈主键 ID */
  id: number
  /** 关联案例 ID */
  caseId: number
  /** 关联案例标题 */
  title: string
  /** 反馈问题类型编码 */
  kind: keyof typeof feedbackKinds
  /** 用户填写的反馈详情 */
  message: string
  /** 处理状态（OPEN 待处理 / RESOLVED 已解决） */
  status: 'OPEN' | 'RESOLVED'
  /** 提交时间（ISO-8601） */
  createdAt: string
  /** 处理该反馈的管理员名称 */
  resolvedBy: string | null
  /** 标记为已解决的时间（ISO-8601） */
  resolvedAt?: string | null
}

/** 含待处理与已解决总数的反馈分页结构 */
interface FeedbackPage extends AdminPage<Feedback> {
  /** 待处理反馈总数 */
  openCount?: number
  /** 已解决反馈总数 */
  resolvedCount?: number
}

definePageMeta({ layout: 'admin', middleware: 'admin-auth' })
useSeoMeta({ title: '问题反馈', robots: 'noindex' })

const statusOptions = [
  { value: 'ALL', label: '全部' },
  { value: 'OPEN', label: '待处理' },
  { value: 'RESOLVED', label: '已解决' },
] as const
const statusLabels = { OPEN: '待处理', RESOLVED: '已解决' }
const pageSizes = [10, 20]
const autoPageSize = ref(true)
const search = ref('')
const query = ref({ page: 1, pageSize: 10, status: 'ALL', q: '' })
const updateSearch = useDebounceFn((value: string) => {
  const q = value.trim()
  if (q !== query.value.q) query.value = { ...query.value, page: 1, q }
}, 180)
watch(search, updateSearch)

/** 重置反馈状态与搜索关键词筛选 */
function clearFilters() {
  search.value = ''
  query.value = { ...query.value, page: 1, q: '', status: 'ALL' }
}

const { data, status, error, refresh } = useAdminRead<FeedbackPage>('/api/admin/feedback', query)
const counts = computed(() => {
  const open = data.value?.openCount
  const resolved = data.value?.resolvedCount
  return {
    OPEN: open,
    RESOLVED: resolved,
    ALL: open !== undefined && resolved !== undefined ? open + resolved : undefined,
  }
})
const { mutate } = useAdminAuth()
const { add: notify } = useToastManager()
const selected = ref<Feedback>()
const drawerOpen = ref(false)
const busy = ref(false)
const problem = ref('')

/** 打开反馈详情抽屉以查看内容或执行处理 */
function viewFeedback(item: Feedback) {
  if (busy.value) return
  selected.value = item
  problem.value = ''
  drawerOpen.value = true
}

/** 将当前待处理反馈标记为已解决，并同步刷新列表和侧栏未处理角标 */
async function resolve() {
  const item = selected.value
  if (busy.value || item?.status !== 'OPEN') return
  busy.value = true
  problem.value = ''
  try {
    await mutate(`/api/admin/feedback/${item.id}/resolve`, 'POST')
    drawerOpen.value = false
    notify({ status: 'success', title: '反馈已标为已解决' })
    await Promise.all([refresh(), refreshNuxtData('admin-shell-counts')])
  } catch (error) {
    problem.value = adminErrorMessage(error, '无法更新反馈状态，请重试。')
  } finally {
    busy.value = false
  }
}
</script>

<template>
  <div class="admin-page-stack admin-table-page feedback-page">
    <h1 class="sr-only">问题反馈</h1>
    <div class="admin-filterbar">
      <div class="admin-segments" role="group" aria-label="反馈状态">
        <button v-for="option in statusOptions" :key="option.value" type="button"
                :aria-pressed="query.status === option.value"
                @click="query = { ...query, page: 1, status: option.value }">
          {{ option.label }} <span v-if="counts[option.value] !== undefined">{{ counts[option.value] }}</span>
        </button>
      </div>
      <div class="admin-search-field">
        <Search :size="14" aria-hidden="true" />
        <UiSearchInput v-model="search" maxlength="200" class="flex-1" aria-label="搜索反馈"
                       placeholder="搜索编号、案例或反馈内容…" :has-applied-query="!!query.q" />
      </div>
      <UiButton type="button" variant="ghost" size="sm" :disabled="!search && !query.q && query.status === 'ALL'"
                @click="clearFilters"><RotateCcw aria-hidden="true" /> 清空筛选</UiButton>
    </div>

    <section class="admin-list-panel feedback-list" :class="{ 'feedback-list-empty': data?.items.length === 0 || error }"
             aria-label="反馈列表" :aria-busy="status === 'pending' || !data && !error">
      <AdminEmptyState v-if="error" title="反馈加载失败" role="alert">
        <UiButton type="button" variant="outline" size="sm" @click="refresh()">重试</UiButton>
      </AdminEmptyState>
      <AdminLoading v-else-if="!data" label="正在加载反馈" :columns="7" />
      <UiTable v-else-if="data?.items.length" label="反馈列表">
        <template #header>
          <tr>
            <th scope="col">编号</th>
            <th scope="col">反馈内容</th>
            <th scope="col">类型</th>
            <th scope="col">来源页面</th>
            <th scope="col">状态</th>
            <th scope="col">提交时间</th>
            <th scope="col" class="feedback-actions">操作</th>
          </tr>
        </template>
        <tr v-for="item in data.items" :key="item.id">
          <th scope="row" class="feedback-id font-mono">#{{ item.id }}</th>
          <td class="feedback-summary">
            <button type="button" class="feedback-title" :disabled="busy || status === 'pending'" @click="viewFeedback(item)">
              {{ item.title }}
            </button>
            <p>{{ item.message }}</p>
          </td>
          <td><span class="admin-source-chip">{{ feedbackKinds[item.kind] ?? item.kind }}</span></td>
          <td><NuxtLink :to="`/admin/cases/${item.caseId}`" class="feedback-case">案例 #{{ item.caseId }}</NuxtLink></td>
          <td><span class="feedback-status" :data-status="item.status">{{ statusLabels[item.status] }}</span></td>
          <td><time :datetime="item.createdAt" class="tabular-nums text-muted-foreground">{{ formatAdminTime(item.createdAt) }}</time></td>
          <td class="feedback-actions">
            <button type="button" :disabled="busy || status === 'pending'"
                    :aria-label="`${item.status === 'OPEN' ? '处理' : '查看'}反馈 #${item.id}`" @click="viewFeedback(item)">
              {{ item.status === 'OPEN' ? '处理' : '查看' }}
            </button>
          </td>
        </tr>
      </UiTable>
      <AdminEmptyState v-else :icon="MessageSquare"
                       :title="query.q ? '没有匹配的反馈' : query.status === 'OPEN' ? '暂无待处理反馈' : query.status === 'RESOLVED' ? '暂无已解决反馈' : '暂无问题反馈'" />
      <UiPagination v-if="data && !error" :page="data.page" :page-size="data.pageSize" :page-sizes="pageSizes"
                    :total="data.total" :busy="status === 'pending' || busy" :auto-fit="autoPageSize" @page="query.page = $event"
                    @page-size="autoPageSize = false; query = { ...query, page: 1, pageSize: $event }"
                    @auto-size="autoPageSize = true; query = { ...query, page: 1, pageSize: $event }" />
    </section>
  </div>

  <AdminDrawer v-if="selected" v-model:open="drawerOpen" :title="`反馈详情 #${selected.id}`" :width="460">
    <div class="grid gap-5 text-sm">
      <dl class="grid grid-cols-[auto_1fr] items-start gap-x-5 gap-y-3">
        <dt class="text-muted-foreground">状态</dt>
        <dd><span class="feedback-status" :data-status="selected.status">{{ statusLabels[selected.status] }}</span></dd>
        <dt class="text-muted-foreground">类型</dt>
        <dd><span class="admin-source-chip">{{ feedbackKinds[selected.kind] ?? selected.kind }}</span></dd>
        <dt class="text-muted-foreground">案例</dt>
        <dd class="wrap-anywhere"><NuxtLink :to="`/admin/cases/${selected.caseId}`" class="feedback-case" @click="drawerOpen = false">{{ selected.title }}</NuxtLink></dd>
        <dt class="text-muted-foreground">提交时间</dt>
        <dd><time :datetime="selected.createdAt" class="tabular-nums">{{ formatAdminTime(selected.createdAt) }}</time></dd>
        <template v-if="selected.resolvedBy">
          <dt class="text-muted-foreground">处理人</dt>
          <dd class="wrap-anywhere">{{ selected.resolvedBy }}</dd>
        </template>
        <template v-if="selected.resolvedAt">
          <dt class="text-muted-foreground">处理时间</dt>
          <dd><time :datetime="selected.resolvedAt" class="tabular-nums">{{ formatAdminTime(selected.resolvedAt) }}</time></dd>
        </template>
      </dl>
      <section>
        <h2 class="mb-2 font-semibold">反馈内容</h2>
        <p class="wrap-anywhere whitespace-pre-wrap rounded-lg border border-border bg-muted px-3.5 py-3">{{ selected.message }}</p>
      </section>
      <p v-if="problem" role="alert" class="text-destructive">{{ problem }}</p>
    </div>
    <template #footer>
      <UiButton type="button" variant="outline" :disabled="busy" @click="drawerOpen = false">关闭</UiButton>
      <UiButton v-if="selected.status === 'OPEN'" type="button" :disabled="busy" @click="resolve">
        <Check :size="14" aria-hidden="true" /> {{ busy ? '正在处理…' : '标为已解决' }}
      </UiButton>
    </template>
  </AdminDrawer>
</template>

<style scoped>
.feedback-page { height: 100%; }
.feedback-list { flex: 1; border: 1px solid var(--border); border-radius: 12px; background: var(--card); }
.feedback-list-empty { flex: none; }
.feedback-list > :deep(.admin-empty) { flex: 1; align-content: center; }
.feedback-list :deep(table) { min-width: 770px; }
.feedback-list :deep(thead tr) { height: 37px; }
.feedback-list :deep(thead th) { z-index: 2; }
.feedback-list :deep(tbody tr) { height: 58px; }
.feedback-list :deep(tbody :is(td, th)) { min-width: 0; white-space: nowrap; font-size: 13px; }
.feedback-list :deep(thead th:first-child) { min-width: 76px; }
.feedback-list :deep(thead th:nth-child(2)) { width: 36%; }
.feedback-list :deep(.feedback-id) {
  position: sticky;
  inset-block-start: auto;
  inset-inline-start: 0;
  background: var(--card);
  z-index: 1;
  font-size: 12px;
  font-weight: 400;
}
.feedback-list :deep(thead th:first-child) { inset-inline-start: 0; z-index: 3; }
.feedback-list :deep(tbody tr:hover .feedback-id) { background: var(--admin-row-hover, var(--muted)); }
.feedback-list :deep(tbody tr:last-child th) { border-bottom: 0; }
.feedback-summary { max-width: 0; }
.feedback-summary > :is(button, p) { display: block; overflow: hidden; max-width: 100%; text-overflow: ellipsis; white-space: nowrap; }
.feedback-summary p { margin-top: 2px; color: var(--muted-foreground); font-size: 12px; }
.feedback-title { color: var(--foreground); font-weight: 550; text-align: start; }
.feedback-title:disabled { cursor: default; }
.feedback-title:hover:not(:disabled), .feedback-case:hover, .feedback-actions button:hover:not(:disabled) { text-decoration: underline; text-underline-offset: 3px; }
.feedback-case, .feedback-actions button { color: var(--muted-foreground); }
.feedback-list :deep(.feedback-actions) { text-align: end; }
.feedback-actions button { min-width: 24px; min-height: 24px; font-size: 12px; }
.feedback-actions button:disabled { opacity: .55; }
.feedback-status {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  width: fit-content;
  padding: 2px 8px;
  border-radius: 999px;
  font-size: 11px;
  font-weight: 500;
  line-height: 16px;
  white-space: nowrap;
  color: var(--admin-amber-fg, #92400e);
  background: var(--admin-amber-bg, #fffbeb);
}
.feedback-status::before { content: ""; width: 6px; height: 6px; border-radius: 50%; background: currentColor; }
.feedback-status[data-status="RESOLVED"] {
  color: var(--admin-green-fg, #087554);
  background: var(--admin-green-bg, #ecfdf5);
}
</style>

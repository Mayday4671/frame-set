<script setup lang="ts">
import { Download, History } from '@lucide/vue'
import type { AdminImportBatch, AdminPage } from '~/types/admin'

type Batch = AdminImportBatch & { complete: boolean }

/**
 * 后台素材导入历史批次列表组件。
 * 独立管理分页、自适应每页行数与历史 CSV 导出，并向外暴露 `refreshFirstPage()` 供导入完成后回刷第一页。
 */
const { download, exporting } = useAdminExport()
const options = ref({ page: 1, pageSize: 6 })
const autoPageSize = ref(true)
const { data: batches, error: listError, status: listStatus, refresh } = useAdminRead<AdminPage<Batch>>('/api/admin/imports', options)

/** 导入新批次后切回或刷新第 1 页 */
async function refreshFirstPage() {
  if (options.value.page === 1) await refresh()
  else options.value.page = 1
}

defineExpose({ refreshFirstPage })
</script>

<template>
  <UiCard class="admin-list-panel import-history" :aria-busy="listStatus === 'pending'">
    <header class="import-history-header">
      <h2>导入历史记录</h2>
      <UiButton variant="outline" size="sm" :disabled="exporting || !batches?.total || !!listError"
                @click="download('/api/admin/imports/export', 'frameset-import-history.csv')">
        <Download aria-hidden="true" /> {{ exporting ? '正在导出…' : '导出历史' }}
      </UiButton>
    </header>
    <UiTable v-if="batches?.items.length && !listError" label="导入历史记录" class="import-history-table">
      <template #header>
        <ShadcnTableRow>
          <ShadcnTableHead scope="col">批次编号</ShadcnTableHead>
          <ShadcnTableHead scope="col">批次来源</ShadcnTableHead>
          <ShadcnTableHead scope="col">新增导入</ShadcnTableHead>
          <ShadcnTableHead scope="col">重复跳过</ShadcnTableHead>
          <ShadcnTableHead scope="col">操作人</ShadcnTableHead>
          <ShadcnTableHead scope="col">导入时间</ShadcnTableHead>
          <ShadcnTableHead scope="col">状态</ShadcnTableHead>
        </ShadcnTableRow>
      </template>
      <ShadcnTableRow v-for="batch in batches.items" :key="batch.id">
        <th scope="row" class="import-batch-id">#{{ batch.id }}</th>
        <ShadcnTableCell class="font-medium">{{ batch.sourceName }}</ShadcnTableCell>
        <ShadcnTableCell>+{{ batch.importedCases }} 条</ShadcnTableCell>
        <ShadcnTableCell class="import-record-detail">{{ batch.complete ? batch.totalCases - batch.importedCases : '—' }}</ShadcnTableCell>
        <ShadcnTableCell class="import-record-detail">{{ batch.createdBy }}</ShadcnTableCell>
        <ShadcnTableCell class="import-record-detail">
          <time :datetime="batch.createdAt">{{ formatAdminTime(batch.createdAt) }}</time>
        </ShadcnTableCell>
        <ShadcnTableCell>
          <UiBadge :variant="batch.complete ? 'success' : 'warning'" class="import-history-status">
            <span class="import-status-dot" aria-hidden="true" />
            {{ batch.complete ? '已完成' : '处理中' }}
          </UiBadge>
        </ShadcnTableCell>
      </ShadcnTableRow>
    </UiTable>
    <AdminEmptyState v-else-if="listError" title="导入记录加载失败" role="alert">
      <UiButton type="button" variant="outline" size="sm" @click="refresh()">重试</UiButton>
    </AdminEmptyState>
    <AdminLoading v-else-if="!batches" label="正在加载导入记录" :columns="7" />
    <AdminEmptyState v-else :icon="History" title="暂无导入记录" />
    <UiPagination v-if="batches?.total && !listError" :page="batches.page" :page-size="batches.pageSize" :total="batches.total"
                  :busy="listStatus === 'pending'" :page-sizes="[6, 12]" :auto-fit="autoPageSize" :max-page-size="50"
                  @page="options.page = $event" @page-size="autoPageSize = false; options = { page: 1, pageSize: $event }"
                  @auto-size="autoPageSize = true; options = { page: Math.floor((batches.page - 1) * batches.pageSize / $event) + 1, pageSize: $event }" />
  </UiCard>
</template>

<style scoped>
.import-history { flex: 1 1 0; }

.import-history-header {
  display: flex;
  flex: none;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  min-height: 39px;
  gap: 4px 12px;
  padding: 8px 16px;
  border-block-end: 1px solid var(--border);
}

.import-history :deep(.ui-table-scroll) {
  flex: 1;
  min-block-size: 0;
  overflow: auto;
}

.import-history :deep(.ui-pagination) { flex: none; }
.import-history :deep(.admin-empty) { flex: 1; align-content: center; }

.import-history :deep(.import-history-table) {
  min-width: 640px;
  border-collapse: separate;
  border-spacing: 0;
  font-size: 13px;
  font-variant-numeric: tabular-nums;
}

.import-history :deep(thead) {
  position: sticky;
  inset-block-start: 0;
  z-index: 2;
}

.import-history :deep(.import-history-table :is(th, td)) {
  min-width: 0;
  padding: 9px 12px;
  border-block-end: 1px solid color-mix(in srgb, var(--border) 58%, transparent);
  white-space: nowrap;
}

.import-history :deep(.import-history-table thead th) {
  block-size: 38px;
  background: var(--background);
  font-size: 11px;
}

.import-history :deep(thead th:nth-child(1)) { width: 18.7%; }
.import-history :deep(thead th:nth-child(2)) { width: 17%; }
.import-history :deep(thead th:nth-child(3)) { width: 10.2%; }
.import-history :deep(thead th:nth-child(4)) { width: 9.3%; }
.import-history :deep(thead th:nth-child(5)) { width: 12.3%; }
.import-history :deep(thead th:nth-child(7)) { width: 9%; }

.import-history :deep(.import-history-table tbody tr:last-child > *) { border-block-end: 0; }

.import-history :deep(.import-history-table tr > :first-child) {
  position: sticky;
  inset-inline-start: 0;
  padding-inline-start: 16px;
}

.import-history :deep(.import-batch-id) {
  inset-block-start: auto;
  z-index: 1;
  color: var(--muted-foreground);
  background: var(--card);
  font-family: ui-monospace, monospace;
  font-size: 12px;
  font-weight: 400;
}

.import-history :deep(tr:hover .import-batch-id) { background: var(--admin-row-hover); }

.import-history :deep(.import-history-table tr > :last-child) {
  padding-inline-end: 16px;
  text-align: end;
}

.import-record-detail { color: var(--muted-foreground); }

.import-history-status { border-radius: 999px; }

.import-status-dot {
  inline-size: 6px;
  block-size: 6px;
  border-radius: 50%;
  background: currentColor;
}
</style>

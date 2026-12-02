<script setup lang="ts">
import { Eye, UploadCloud } from '@lucide/vue'
import type { AdminCaseSummary, AdminPage } from '~/types/admin'

definePageMeta({ layout: 'admin', middleware: 'admin-auth' })
useSeoMeta({ title: '案例管理', robots: 'noindex' })

const route = useRoute()
const statusOptions = [
  { value: 'ALL', label: '全部状态' },
  ...Object.entries(caseStatusLabels).map(([value, label]) => ({ value, label })),
]
const routeStatus = computed(() => statusOptions.find(option => option.value === route.query.status)?.value ?? 'ALL')
const options = ref({ status: routeStatus.value, page: 1, pageSize: 10 })
const status = computed({
  get: () => options.value.status,
  set: value => { options.value = { ...options.value, status: value, page: 1 } },
})
watch(routeStatus, value => { status.value = value })
const query = computed(() => ({
  ...options.value,
  status: status.value === 'ALL' ? undefined : status.value,
}))
const { data, error, status: loadStatus, refresh } = await useFetch<AdminPage<AdminCaseSummary>>('/api/admin/cases', {
  query,
})
</script>

<template>
  <h1 class="sr-only">案例管理</h1>
  <UiCard :class="data && data.items.length === data.pageSize ? 'admin-case-list admin-case-list-full' : 'admin-case-list'"
          :aria-busy="loadStatus === 'pending'">
    <header class="admin-card-header">
      <UiSelect v-model="status" :options="statusOptions" label="案例状态" class="min-w-32" />
      <UiButton as-child><NuxtLink to="/admin/imports"><UploadCloud aria-hidden="true" /> 导入素材</NuxtLink></UiButton>
    </header>
    <AdminEmptyState v-if="error" title="案例加载失败" role="alert">
      <UiButton type="button" variant="outline" size="sm" @click="refresh()">重试</UiButton>
    </AdminEmptyState>
    <p v-else-if="!data && loadStatus === 'pending'" class="px-5 py-8 text-center text-muted-foreground" role="status">正在加载案例…</p>
    <UiTable v-else-if="data?.items.length" label="案例列表">
      <template #header><tr><th scope="col">作品</th><th scope="col">分类</th><th scope="col">来源</th><th scope="col">状态</th><th scope="col">操作</th></tr></template>
      <tr v-for="item in data.items" :key="item.id">
        <td class="w-2/5">
          <NuxtLink :to="`/admin/cases/${item.id}`" class="admin-table-case">
            <img class="admin-record-thumb" :src="`/api/admin/cases/${item.id}/media/1`" alt="" width="34" height="34" loading="lazy">
            <span><strong>{{ item.title }}</strong><small v-if="item.demo">演示素材</small></span>
          </NuxtLink>
        </td>
        <td>{{ item.category }}</td>
        <td>{{ item.sourceName }}</td>
        <td><AdminCaseStatus :status="item.status" /></td>
        <td>
          <UiButton as-child variant="outline" size="sm" class="min-w-20">
            <NuxtLink :to="`/admin/cases/${item.id}`" :aria-label="`查看 ${item.title}`"><Eye aria-hidden="true" /> 查看</NuxtLink>
          </UiButton>
        </td>
      </tr>
    </UiTable>
    <AdminEmptyState v-else title="这个状态下暂无案例">
      <UiButton v-if="status !== 'ALL'" type="button" variant="outline" size="sm" @click="status = 'ALL'">查看全部</UiButton>
    </AdminEmptyState>
    <UiPagination v-if="data && !error" :page="data.page" :page-size="data.pageSize" :total="data.total"
                  :busy="loadStatus === 'pending'" @page="options.page = $event"
                  @page-size="options = { ...options, page: 1, pageSize: $event }" />
  </UiCard>
</template>

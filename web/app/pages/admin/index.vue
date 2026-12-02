<script setup lang="ts">
import { ArrowRight, CheckCircle2, ClipboardList, FileText, History, Images, UploadCloud } from '@lucide/vue'
import type { AdminCasePage, AdminImportBatch } from '~/types/admin'

interface Overview {
  totalCases: number
  publishedCases: number
  draftCases: number
  pendingCases: number
}

definePageMeta({ layout: 'admin', middleware: 'admin-auth' })
useSeoMeta({ title: '运营工作台', robots: 'noindex' })

const [overview, pending, latest, imports] = await Promise.all([
  useFetch<Overview>('/api/admin/overview', { retry: 0 }),
  useFetch<AdminCasePage>('/api/admin/cases', { query: { status: 'PENDING_REVIEW' } }),
  useFetch<AdminCasePage>('/api/admin/cases'),
  useFetch<AdminImportBatch[]>('/api/admin/imports'),
])

const stats = [
  { key: 'pendingCases', label: '待审核', status: 'PENDING_REVIEW', icon: ClipboardList, tone: 'amber' },
  { key: 'publishedCases', label: '已发布', status: 'PUBLISHED', icon: CheckCircle2, tone: 'green' },
  { key: 'draftCases', label: '草稿', status: 'DRAFT', icon: FileText, tone: 'blue' },
  { key: 'totalCases', label: '案例总数', status: '', icon: Images, tone: 'violet' },
] as const

const queue = computed(() => pending.data.value?.items.slice(0, 4) ?? [])
const latestCases = computed(() => latest.data.value?.items.slice(0, 5) ?? [])
const recentBatches = computed(() => imports.data.value?.slice(0, 3) ?? [])
</script>

<template>
  <h1 class="sr-only">工作台</h1>

  <UiCard v-if="overview.error.value" class="mb-5" role="alert">
    <AdminEmptyState title="统计加载失败">
      <UiButton type="button" variant="outline" size="sm" @click="overview.refresh()">重试</UiButton>
    </AdminEmptyState>
  </UiCard>
  <div v-else class="admin-metric-grid" aria-label="案例统计">
    <InspiraCardSpotlight v-for="stat in stats" :key="stat.key" class="border-border bg-card text-foreground"
                         slot-class="w-full" gradient-color="var(--admin-spotlight)" :gradient-opacity="0.72">
      <NuxtLink :to="{ path: '/admin/cases', query: stat.status ? { status: stat.status } : {} }" class="admin-metric">
        <span class="admin-metric-icon" :data-tone="stat.tone"><component :is="stat.icon" :size="17" aria-hidden="true" /></span>
        <div class="admin-metric-copy">
          <span class="admin-metric-label">{{ stat.label }}</span>
          <strong v-if="overview.data.value" class="admin-metric-value">
            <span class="sr-only">{{ overview.data.value[stat.key] }}</span>
            <InspiraNumberTicker :value="overview.data.value[stat.key]" :duration="450" :decimal-places="0" aria-hidden="true" />
          </strong>
          <strong v-else class="admin-metric-value">—</strong>
        </div>
        <ArrowRight :size="15" class="admin-metric-arrow" aria-hidden="true" />
      </NuxtLink>
    </InspiraCardSpotlight>
  </div>

  <InspiraBentoGrid class="admin-dashboard-grid">
    <div class="admin-dashboard-column">
      <UiCard>
        <header class="admin-card-header">
          <h2><ClipboardList :size="18" aria-hidden="true" /> 审核队列</h2>
          <UiButton as-child variant="outline" size="sm">
            <NuxtLink to="/admin/cases?status=PENDING_REVIEW">查看待审 <ArrowRight aria-hidden="true" /></NuxtLink>
          </UiButton>
        </header>
        <AdminEmptyState v-if="pending.error.value" title="审核队列加载失败" role="alert">
          <UiButton type="button" variant="outline" size="sm" @click="pending.refresh()">重试</UiButton>
        </AdminEmptyState>
        <ul v-else-if="queue.length" class="admin-records">
          <li v-for="item in queue" :key="item.id">
            <NuxtLink :to="`/admin/cases/${item.id}`" class="admin-record">
              <span class="admin-record-text"><strong>{{ item.title }}</strong><small>{{ item.category }} · {{ item.sourceName }}</small></span>
              <AdminCaseStatus :status="item.status" />
              <ArrowRight :size="16" aria-hidden="true" />
            </NuxtLink>
          </li>
        </ul>
        <AdminEmptyState v-else :icon="CheckCircle2" title="暂无待审核案例" />
      </UiCard>

      <UiCard>
        <header class="admin-card-header">
          <h2><Images :size="18" aria-hidden="true" /> 最近案例</h2>
          <UiButton as-child variant="outline" size="sm">
            <NuxtLink to="/admin/cases">全部案例 <ArrowRight aria-hidden="true" /></NuxtLink>
          </UiButton>
        </header>
        <AdminEmptyState v-if="latest.error.value" title="案例加载失败" role="alert">
          <UiButton type="button" variant="outline" size="sm" @click="latest.refresh()">重试</UiButton>
        </AdminEmptyState>
        <ul v-else-if="latestCases.length" class="admin-records">
          <li v-for="item in latestCases" :key="item.id">
            <NuxtLink :to="`/admin/cases/${item.id}`" class="admin-record">
              <img class="admin-record-thumb" :src="`/api/admin/cases/${item.id}/media/1`" alt="" width="39" height="39" loading="lazy">
              <span class="admin-record-text"><strong>{{ item.title }}</strong><small>{{ item.category }}<template v-if="item.demo"> · 演示</template></small></span>
              <AdminCaseStatus :status="item.status" />
            </NuxtLink>
          </li>
        </ul>
        <AdminEmptyState v-else title="暂无案例" />
      </UiCard>
    </div>

    <UiCard>
      <header class="admin-card-header">
        <h2><History :size="18" aria-hidden="true" /> 最近导入</h2>
        <UiButton as-child variant="outline" size="sm">
          <NuxtLink to="/admin/imports"><UploadCloud aria-hidden="true" /> 导入素材</NuxtLink>
        </UiButton>
      </header>
      <AdminEmptyState v-if="imports.error.value" title="导入记录加载失败" role="alert">
        <UiButton type="button" variant="outline" size="sm" @click="imports.refresh()">重试</UiButton>
      </AdminEmptyState>
      <ul v-else-if="recentBatches.length" class="admin-records">
        <li v-for="batch in recentBatches" :key="batch.id">
          <div class="admin-record">
            <span class="admin-record-text"><strong>{{ batch.sourceName }}</strong><small>{{ formatAdminTime(batch.createdAt) }}</small></span>
            <UiBadge variant="secondary">{{ batch.importedCases }} 条</UiBadge>
          </div>
        </li>
      </ul>
      <AdminEmptyState v-else :icon="UploadCloud" title="暂无导入记录" />
    </UiCard>
  </InspiraBentoGrid>
</template>

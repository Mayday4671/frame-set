<script setup lang="ts">
import { MessageSquare } from '@lucide/vue'
interface Feedback {
  id: number
  caseId: number
  title: string
  kind: keyof typeof feedbackKinds
  message: string
  status: 'OPEN' | 'RESOLVED'
  createdAt: string
  resolvedBy: string | null
}

definePageMeta({ layout: 'admin', middleware: 'admin-auth' })
useSeoMeta({ title: '问题反馈', robots: 'noindex' })

const statusOptions = [{ value: 'OPEN', label: '待处理' }, { value: 'RESOLVED', label: '已处理' }]
const status = ref('OPEN')
const { mutate } = useAdminAuth()
const { data, status: loading, error, refresh } = await useFetch<Feedback[]>('/api/admin/feedback', {
  query: { status },
})
const busy = ref<number>()
const notice = ref('')
const problem = ref('')

async function resolve(id: number) {
  if (busy.value !== undefined) return
  busy.value = id
  notice.value = ''
  problem.value = ''
  try {
    await mutate(`/api/admin/feedback/${id}/resolve`, 'POST')
    notice.value = '反馈已标为已处理。'
    await refresh()
  } catch (error) {
    problem.value = adminErrorMessage(error, '无法更新反馈状态，请重试。')
  } finally {
    busy.value = undefined
  }
}
</script>

<template>
  <h1 class="sr-only">问题反馈</h1>
  <p v-if="notice" class="mb-3" role="status">{{ notice }}</p>
  <p v-if="problem" class="admin-error mb-3" role="alert">{{ problem }}</p>
  <UiCard>
    <header class="admin-card-header">
      <h2><MessageSquare :size="18" aria-hidden="true" /> 反馈列表</h2>
      <UiSelect v-model="status" :options="statusOptions" label="处理状态" class="min-w-28" />
    </header>
    <AdminEmptyState v-if="error" title="反馈加载失败" role="alert">
      <UiButton type="button" variant="outline" size="sm" @click="refresh()">重试</UiButton>
    </AdminEmptyState>
    <p v-else-if="loading === 'pending'" class="px-5 py-8 text-center text-muted-foreground" role="status">正在加载反馈…</p>
    <ul v-else-if="data?.length" class="admin-records">
    <li v-for="item in data" :key="item.id" class="admin-stack p-4">
      <div class="admin-actions">
        <NuxtLink :to="`/admin/cases/${item.caseId}`">{{ item.title }}</NuxtLink>
        <UiBadge>{{ feedbackKinds[item.kind] }}</UiBadge>
      </div>
      <p class="admin-feedback-message">{{ item.message }}</p>
      <div class="admin-actions">
        <time :datetime="item.createdAt" class="admin-muted">{{ formatAdminTime(item.createdAt) }}</time>
        <span v-if="item.resolvedBy">处理人 · {{ item.resolvedBy }}</span>
        <UiButton v-if="item.status === 'OPEN'" type="button" variant="outline" size="sm"
                  :disabled="busy !== undefined" @click="resolve(item.id)">
          {{ busy === item.id ? '正在处理…' : '标为已处理' }}
        </UiButton>
      </div>
    </li>
    </ul>
    <AdminEmptyState v-else :icon="MessageSquare" :title="status === 'OPEN' ? '暂无待处理反馈' : '暂无已处理反馈'" />
  </UiCard>
</template>

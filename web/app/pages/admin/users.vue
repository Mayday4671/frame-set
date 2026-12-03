<script setup lang="ts">
import { UsersRound } from '@lucide/vue'
import type { AdminPage } from '~/types/admin'

interface SiteUser {
  id: number
  email: string
  enabled: boolean
  passwordLogin: boolean
  googleLogin: boolean
  favoriteCount: number
  createdAt: string
}

definePageMeta({ layout: 'admin', middleware: 'admin-auth' })
useSeoMeta({ title: '用户管理', robots: 'noindex' })

const query = ref({ page: 1, pageSize: 10 })
const { data, status, error, refresh } = await useFetch<AdminPage<SiteUser>>('/api/admin/users', { query })
const { mutate } = useAdminAuth()
const selection = ref<SiteUser>()
const confirm = ref(false)
const busy = ref(false)
const problem = ref('')

function select(item: SiteUser) {
  selection.value = item
  problem.value = ''
  confirm.value = true
}

async function changeStatus() {
  const target = selection.value
  if (busy.value || !target) return
  busy.value = true
  problem.value = ''
  try {
    await mutate(`/api/admin/users/${target.id}/status`, 'PUT', { enabled: !target.enabled })
    confirm.value = false
    await refresh()
  } catch (error) {
    problem.value = adminErrorMessage(error, '无法更新账号状态，请重试。')
  } finally {
    busy.value = false
  }
}
</script>

<template>
  <h1 class="sr-only">用户管理</h1>
  <UiCard :aria-busy="status === 'pending'">
    <header class="admin-card-header"><h2><UsersRound :size="18" aria-hidden="true" /> 用户列表</h2></header>
    <AdminEmptyState v-if="error" title="用户加载失败" role="alert">
      <UiButton type="button" variant="outline" size="sm" @click="refresh()">重试</UiButton>
    </AdminEmptyState>
    <p v-else-if="!data && status === 'pending'" class="p-6 text-center text-muted-foreground" role="status">正在加载用户…</p>
    <UiTable v-else-if="data?.items.length" label="用户列表">
      <template #header>
        <ShadcnTableRow>
          <ShadcnTableHead scope="col">邮箱</ShadcnTableHead>
          <ShadcnTableHead scope="col">登录方式</ShadcnTableHead>
          <ShadcnTableHead scope="col">收藏数</ShadcnTableHead>
          <ShadcnTableHead scope="col">注册时间</ShadcnTableHead>
          <ShadcnTableHead scope="col">状态</ShadcnTableHead>
          <ShadcnTableHead scope="col">操作</ShadcnTableHead>
        </ShadcnTableRow>
      </template>
      <ShadcnTableRow v-for="item in data.items" :key="item.id">
        <ShadcnTableCell class="max-w-80 whitespace-normal break-all font-medium">{{ item.email }}</ShadcnTableCell>
        <ShadcnTableCell>
          <div class="flex flex-wrap gap-1.5">
            <UiBadge v-if="item.passwordLogin" variant="outline">邮箱密码</UiBadge>
            <UiBadge v-if="item.googleLogin" variant="outline">Google</UiBadge>
          </div>
        </ShadcnTableCell>
        <ShadcnTableCell class="tabular-nums">{{ item.favoriteCount }}</ShadcnTableCell>
        <ShadcnTableCell><time :datetime="item.createdAt">{{ formatAdminTime(item.createdAt) }}</time></ShadcnTableCell>
        <ShadcnTableCell><UiBadge :variant="item.enabled ? 'success' : 'secondary'">{{ item.enabled ? '正常' : '已停用' }}</UiBadge></ShadcnTableCell>
        <ShadcnTableCell>
          <UiButton type="button" variant="outline" size="sm" :aria-label="`${item.enabled ? '停用' : '启用'} ${item.email}`"
                    :disabled="busy" @click="select(item)">{{ item.enabled ? '停用' : '启用' }}</UiButton>
        </ShadcnTableCell>
      </ShadcnTableRow>
    </UiTable>
    <AdminEmptyState v-else :icon="UsersRound" title="暂无注册用户" />
    <UiPagination v-if="data && !error" :page="data.page" :page-size="data.pageSize" :total="data.total"
                  :busy="status === 'pending' || busy" @page="query.page = $event"
                  @page-size="query = { page: 1, pageSize: $event }" />
  </UiCard>

  <UiDialog v-if="selection" v-model:open="confirm" :title="selection.enabled ? '停用账号' : '启用账号'"
            :description="selection.enabled ? `${selection.email} 的登录会话将失效，已保存的收藏会保留。` : `${selection.email} 将恢复登录权限。`">
    <p v-if="problem" class="mt-3 text-sm text-destructive" role="alert">{{ problem }}</p>
    <template #footer>
      <UiButton type="button" variant="outline" :disabled="busy" @click="confirm = false">取消</UiButton>
      <UiButton type="button" :variant="selection.enabled ? 'destructive' : 'default'" :disabled="busy" @click="changeStatus">
        {{ busy ? '处理中…' : selection.enabled ? '确认停用' : '确认启用' }}
      </UiButton>
    </template>
  </UiDialog>
</template>

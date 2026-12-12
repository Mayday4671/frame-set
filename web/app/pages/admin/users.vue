<script setup lang="ts">
import { RotateCcw, Search, UsersRound } from '@lucide/vue'
import { useDebounceFn } from '@vueuse/core'
import { useToastManager } from 'reka-ui'
import '~/assets/css/admin-ops.css'
import type { AdminPage } from '~/types/admin'

/** 后台用户管理列表项结构 */
interface SiteUser {
  /** 用户主键 ID */
  id: number
  /** 绑定邮箱 */
  email: string
  /** 显示昵称 */
  displayName?: string | null
  /** 账号是否处于正常启用状态 */
  enabled: boolean
  /** 是否支持邮箱密码登录 */
  passwordLogin: boolean
  /** 是否绑定了 Google 登录 */
  googleLogin: boolean
  /** 收藏的案例总数 */
  favoriteCount: number
  /** 注册时间（ISO-8601） */
  createdAt: string
}

definePageMeta({ layout: 'admin', middleware: 'admin-auth' })
useSeoMeta({ title: '用户管理', robots: 'noindex' })

const loginOptions = [
  { value: 'ALL', label: '全部登录方式' },
  { value: 'PASSWORD', label: '邮箱密码' },
  { value: 'GOOGLE', label: 'Google' },
]
const statusOptions = [
  { value: 'ALL', label: '全部状态' },
  { value: 'enabled', label: '正常' },
  { value: 'disabled', label: '已停用' },
]
const pageSizes = [10, 20]
const autoPageSize = ref(true)
const search = ref('')
const query = ref({
  page: 1,
  pageSize: 10,
  q: '',
  enabled: undefined as boolean | undefined,
  login: undefined as 'PASSWORD' | 'GOOGLE' | undefined,
})
const loginFilter = computed({
  get: (): string => query.value.login ?? 'ALL',
  set: (value: string) => {
    const login = value === 'PASSWORD' || value === 'GOOGLE' ? value : undefined
    query.value = { ...query.value, page: 1, login }
  },
})
const statusFilter = computed({
  get: (): string => query.value.enabled === undefined ? 'ALL' : query.value.enabled ? 'enabled' : 'disabled',
  set: (value: string) => {
    query.value = { ...query.value, page: 1, enabled: value === 'ALL' ? undefined : value === 'enabled' }
  },
})
const updateSearch = useDebounceFn((value: string) => {
  const q = value.trim()
  if (q !== query.value.q) query.value = { ...query.value, page: 1, q }
}, 180)
watch(search, updateSearch)

/** 重置全部筛选条件并回到第 1 页 */
function clearFilters() {
  search.value = ''
  query.value = { ...query.value, page: 1, q: '', enabled: undefined, login: undefined }
}

const { data, status, error, refresh } = useAdminRead<AdminPage<SiteUser>>('/api/admin/users', query)
const { mutate } = useAdminAuth()
const { add: notify } = useToastManager()
const selection = ref<SiteUser>()
const drawerOpen = ref(false)
const busy = ref(false)
const problem = ref('')

/** 提取用户昵称或邮箱的首字符作为文字头像 */
function userInitial(user: SiteUser) {
  return Array.from(user.displayName?.trim() || user.email)[0]?.toUpperCase()
}

/** 选中用户并打开详情弹窗 */
function select(item: SiteUser) {
  if (busy.value || status.value === 'pending') return
  selection.value = item
  problem.value = ''
  drawerOpen.value = true
}

/** 切换所选用户账号的启用/停用状态并刷新列表 */
async function changeStatus() {
  const target = selection.value
  if (busy.value || !target) return
  busy.value = true
  problem.value = ''
  try {
    await mutate(`/api/admin/users/${target.id}/status`, 'PUT', { enabled: !target.enabled })
    drawerOpen.value = false
    notify({ status: 'success', title: target.enabled ? '账号已停用' : '账号已启用' })
    await refresh()
  } catch (error) {
    problem.value = adminErrorMessage(error, '无法更新账号状态，请重试。')
  } finally {
    busy.value = false
  }
}
</script>

<template>
  <div class="admin-page-stack admin-table-page users-page">
    <h1 class="sr-only">用户管理</h1>
    <div class="ops-toolbar">
      <div class="admin-search-field">
        <Search :size="14" aria-hidden="true" />
        <UiSearchInput v-model="search" maxlength="200" class="flex-1" aria-label="搜索用户"
                       placeholder="搜索用户昵称或邮箱…" :has-applied-query="!!query.q" />
      </div>
      <UiSelect v-model="loginFilter" label="登录方式" :options="loginOptions" />
      <UiSelect v-model="statusFilter" label="账号状态" :options="statusOptions" />
      <UiButton type="button" variant="ghost" size="sm" :disabled="!search && !query.q && query.enabled === undefined && !query.login"
                @click="clearFilters"><RotateCcw aria-hidden="true" /> 清空筛选</UiButton>
    </div>

    <section class="admin-list-panel ops-table" aria-label="用户列表" :aria-busy="status === 'pending' || !data && !error">
      <AdminEmptyState v-if="error" title="用户加载失败" role="alert">
        <UiButton type="button" variant="outline" size="sm" @click="refresh()">重试</UiButton>
      </AdminEmptyState>
      <AdminLoading v-else-if="!data" label="正在加载用户" :columns="6" />
      <UiTable v-else-if="data?.items.length" :class="autoPageSize && data.items.length === data.pageSize ? 'ops-fill' : ''" label="用户列表">
        <template #header>
          <tr>
            <th scope="col">用户</th>
            <th scope="col">登录方式</th>
            <th scope="col">收藏数</th>
            <th scope="col">状态</th>
            <th scope="col">注册时间</th>
            <th scope="col">操作</th>
          </tr>
        </template>
        <tr v-for="item in data.items" :key="item.id" @click="select(item)">
          <th scope="row" class="users-identity">
            <button type="button" class="user-profile" :disabled="busy || status === 'pending'" @click.stop="select(item)">
              <span class="user-initial" :data-tone="item.id % 4" aria-hidden="true">{{ userInitial(item) }}</span>
              <span class="user-copy">
                <span>{{ item.displayName || item.email }}</span>
                <small v-if="item.displayName">{{ item.email }}</small>
              </span>
            </button>
          </th>
          <td>
            <div class="flex flex-wrap gap-1.5">
              <span v-if="item.passwordLogin" class="admin-source-chip">邮箱密码</span>
              <span v-if="item.googleLogin" class="admin-source-chip">Google</span>
            </div>
          </td>
          <td class="font-mono tabular-nums text-muted-foreground">{{ item.favoriteCount }}</td>
          <td><span class="ops-chip" :data-status="item.enabled ? 'success' : undefined">{{ item.enabled ? '正常' : '已停用' }}</span></td>
          <td><time :datetime="item.createdAt" class="tabular-nums text-muted-foreground">{{ formatAdminTime(item.createdAt) }}</time></td>
          <td>
            <button type="button" class="ops-link" :disabled="busy || status === 'pending'" :aria-label="`查看 ${item.email}`" @click.stop="select(item)">查看</button>
          </td>
        </tr>
      </UiTable>
      <AdminEmptyState v-else :icon="UsersRound"
                       :title="query.q || query.enabled !== undefined || query.login ? '没有匹配的用户' : '暂无注册用户'" />
      <UiPagination v-if="data && !error" :page="data.page" :page-size="data.pageSize" :page-sizes="pageSizes"
                    :total="data.total" :busy="status === 'pending' || busy" :auto-fit="autoPageSize" fill-rows @page="query.page = $event"
                    @page-size="autoPageSize = false; query = { ...query, page: 1, pageSize: $event }"
                    @auto-size="autoPageSize = true; query = { ...query, page: 1, pageSize: $event }" />
    </section>
  </div>

  <AdminDrawer v-if="selection" v-model:open="drawerOpen" title="用户详情" :width="540">
    <div class="grid min-w-0 gap-5">
      <div class="user-profile">
        <span class="user-initial user-initial-lg" :data-tone="selection.id % 4" aria-hidden="true">{{ userInitial(selection) }}</span>
        <div class="grid min-w-0 gap-1">
          <strong class="wrap-anywhere font-semibold">{{ selection.displayName || selection.email }}</strong>
          <span v-if="selection.displayName" class="wrap-anywhere text-muted-foreground">{{ selection.email }}</span>
        </div>
      </div>
      <dl class="grid grid-cols-[auto_1fr] items-start gap-x-5 gap-y-3">
        <dt class="text-muted-foreground">账号状态</dt>
        <dd><span class="ops-chip" :data-status="selection.enabled ? 'success' : undefined">{{ selection.enabled ? '正常' : '已停用' }}</span></dd>
        <dt class="text-muted-foreground">登录方式</dt>
        <dd class="flex flex-wrap gap-1.5">
          <span v-if="selection.passwordLogin" class="admin-source-chip">邮箱密码</span>
          <span v-if="selection.googleLogin" class="admin-source-chip">Google</span>
        </dd>
        <dt class="text-muted-foreground">收藏数</dt>
        <dd class="font-mono tabular-nums">{{ selection.favoriteCount }}</dd>
        <dt class="text-muted-foreground">注册时间</dt>
        <dd><time :datetime="selection.createdAt" class="tabular-nums">{{ formatAdminTime(selection.createdAt) }}</time></dd>
      </dl>
      <p class="rounded-lg border border-border bg-muted px-3.5 py-3 text-muted-foreground">
        {{ selection.enabled ? '停用后，此账号的登录会话将失效，已保存的收藏会保留。' : '启用后，此账号将恢复登录权限。' }}
      </p>
      <p v-if="problem" class="text-destructive" role="alert">{{ problem }}</p>
    </div>
    <template #footer>
      <UiButton type="button" variant="outline" :disabled="busy" @click="drawerOpen = false">取消</UiButton>
      <UiButton type="button" :variant="selection.enabled ? 'destructive' : 'default'" :disabled="busy" @click="changeStatus">
        {{ busy ? '处理中…' : selection.enabled ? '确认停用' : '确认启用' }}
      </UiButton>
    </template>
  </AdminDrawer>
</template>

<style scoped>
.users-page :deep(thead th:first-child) { width: 32%; }
.users-identity { max-width: 0; }
.user-profile { display: flex; align-items: center; gap: .85em; min-width: 0; max-width: 100%; text-align: start; }
.user-profile:hover:not(:disabled) .user-copy > span { color: var(--primary); }
.user-initial {
  --tone: var(--primary);
  display: grid;
  flex: none;
  place-items: center;
  width: 2.65em;
  height: 2.65em;
  border-radius: 50%;
  background: color-mix(in srgb, var(--tone) 12%, var(--card));
  color: var(--tone);
  font-weight: 600;
}
.user-initial[data-tone="1"] { --tone: var(--admin-green-fg, #087554); }
.user-initial[data-tone="2"] { --tone: var(--admin-amber-fg, #92400e); }
.user-initial[data-tone="3"] { --tone: color-mix(in srgb, #9e53e7 70%, var(--foreground)); }
.user-initial-lg { font-size: 1.2em; }
.user-copy { display: grid; gap: .15em; min-width: 0; color: var(--foreground); font-weight: 550; }
.user-copy > * { overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.user-copy small { color: var(--muted-foreground); font-size: .86em; font-weight: 400; }
</style>

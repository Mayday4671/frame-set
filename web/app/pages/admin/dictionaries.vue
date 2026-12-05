<script setup lang="ts">
import { CirclePause, CirclePlay, Pencil, Plus } from '@lucide/vue'
import { useToastManager } from 'reka-ui'
import type { AdminOption } from '~/types/admin'

interface DictionaryOption extends AdminOption {
  sortOrder: number
  caseCount: number
  enabled: boolean
}

definePageMeta({ layout: 'admin', middleware: 'admin-auth' })
useSeoMeta({ title: '字典管理', robots: 'noindex' })

const tabs = [
  { value: 'categories', label: '分类' },
  { value: 'models', label: '模型' },
  { value: 'tags', label: '标签' },
  { value: 'sources', label: '来源' },
] as const
type Section = typeof tabs[number]['value']
const tab = ref('categories')
const selectedTab = computed(() => tabs.find(item => item.value === tab.value) ?? tabs[0])
const section = computed(() => selectedTab.value.value)
const label = computed(() => selectedTab.value.label)
const nameLimit = computed(() => section.value === 'sources' ? 180 : 100)
const { data, status, error, refresh } = useAdminRead<Record<Section, DictionaryOption[]>>('/api/admin/dictionaries')
const { mutate } = useAdminAuth()
const { add: notify } = useToastManager()

const options = computed(() => data.value?.[section.value] ?? [])
const page = ref(1)
const pageSize = ref(10)
const visible = computed(() => options.value.slice((page.value - 1) * pageSize.value, page.value * pageSize.value))
watch(section, () => { page.value = 1 })

const open = ref(false)
const busy = ref(false)
const problem = ref('')
const editingKey = ref('')
const editorId = useId()
const draft = reactive({ key: '', name: '', sortOrder: '0' })

function edit(option?: DictionaryOption) {
  const lastOrder = options.value.at(-1)?.sortOrder ?? 0
  editingKey.value = option?.key ?? ''
  draft.key = editingKey.value
  draft.name = option?.name ?? ''
  draft.sortOrder = String(option?.sortOrder ?? Math.min(lastOrder + 1, 9999))
  problem.value = ''
  open.value = true
}

async function save() {
  if (busy.value) return
  const path = '/api/admin/dictionaries/' + section.value
  const values = { name: draft.name.trim(), sortOrder: Number(draft.sortOrder) }
  if (!values.name) {
    problem.value = '请填写名称。'
    return
  }
  busy.value = true
  problem.value = ''
  try {
    if (editingKey.value) await mutate(path + '/' + encodeURIComponent(editingKey.value), 'PUT', values)
    else await mutate(path, 'POST', { ...values, key: draft.key.trim() })
    open.value = false
    notify({ status: 'success', title: label.value + '已保存' })
    await refresh()
  } catch (err) {
    problem.value = adminErrorMessage(err, '保存失败，请重试。')
  } finally {
    busy.value = false
  }
}

async function changeStatus(item: DictionaryOption) {
  if (busy.value) return
  const enabled = !item.enabled
  const action = enabled ? '启用' : '停用'
  const path = `/api/admin/dictionaries/${section.value}/${encodeURIComponent(item.key)}/status`
  busy.value = true
  try {
    await mutate(path, 'PUT', { enabled })
    notify({ status: 'success', title: `${item.name}已${action}` })
    await refresh()
  } catch (err) {
    notify({ status: 'error', title: adminErrorMessage(err, `${action}失败，请重试。`) })
  } finally {
    busy.value = false
  }
}
</script>

<template>
  <div class="admin-page-stack">
    <h1 class="sr-only">字典管理</h1>
    <div class="admin-filterbar justify-between">
      <UiSegmentedControl v-model="tab" label="字典类型" :options="[...tabs]" />
      <UiButton size="sm" :disabled="busy" @click="edit()"><Plus aria-hidden="true" /> 新增{{ label }}</UiButton>
    </div>

    <section class="admin-list-panel rounded-xl border border-border bg-card" :aria-label="label + '列表'"
             :aria-busy="status === 'pending' || busy">
      <AdminEmptyState v-if="error && !data" title="字典加载失败" role="alert">
        <UiButton variant="outline" size="sm" @click="refresh()">重试</UiButton>
      </AdminEmptyState>
      <AdminLoading v-else-if="!data" :label="'正在加载' + label" :columns="6" />
      <UiTable v-else-if="options.length" :label="label + '列表'">
        <template #header>
          <ShadcnTableRow>
            <ShadcnTableHead scope="col">名称</ShadcnTableHead>
            <ShadcnTableHead scope="col">编码</ShadcnTableHead>
            <ShadcnTableHead scope="col" class="w-24">排序</ShadcnTableHead>
            <ShadcnTableHead scope="col" class="w-24">作品数</ShadcnTableHead>
            <ShadcnTableHead scope="col" class="w-24">状态</ShadcnTableHead>
            <ShadcnTableHead scope="col" class="w-44">操作</ShadcnTableHead>
          </ShadcnTableRow>
        </template>
        <ShadcnTableRow v-for="item in visible" :key="item.key">
          <ShadcnTableCell class="font-medium">{{ item.name }}</ShadcnTableCell>
          <ShadcnTableCell class="text-muted-foreground">
            <span v-if="item.key.startsWith('legacy:')">历史来源</span>
            <code v-else>{{ item.key }}</code>
          </ShadcnTableCell>
          <ShadcnTableCell class="tabular-nums">{{ item.sortOrder }}</ShadcnTableCell>
          <ShadcnTableCell class="tabular-nums">{{ item.caseCount }}</ShadcnTableCell>
          <ShadcnTableCell>
            <UiBadge :variant="item.enabled ? 'success' : 'secondary'">{{ item.enabled ? '已启用' : '已停用' }}</UiBadge>
          </ShadcnTableCell>
          <ShadcnTableCell>
            <div class="flex items-center gap-2">
              <UiButton variant="outline" size="sm" :aria-label="'编辑' + item.name" :disabled="busy" @click="edit(item)">
                <Pencil aria-hidden="true" /> 编辑
              </UiButton>
              <UiButton :variant="item.enabled ? 'destructive-outline' : 'outline'" size="sm"
                        :aria-label="(item.enabled ? '停用' : '启用') + item.name" :disabled="busy" @click="changeStatus(item)">
                <CirclePause v-if="item.enabled" aria-hidden="true" />
                <CirclePlay v-else aria-hidden="true" />
                {{ item.enabled ? '停用' : '启用' }}
              </UiButton>
            </div>
          </ShadcnTableCell>
        </ShadcnTableRow>
      </UiTable>
      <AdminEmptyState v-else :title="'暂无' + label" />
      <UiPagination v-if="options.length > 10" :page="page" :page-size="pageSize" :total="options.length"
                    @page="page = $event" @page-size="pageSize = $event; page = 1" />
    </section>

    <AdminDrawer v-model:open="open" :title="(editingKey ? '编辑' : '新增') + label">
      <form :id="editorId" class="grid gap-4" @submit.prevent="save">
        <ShadcnLabel v-if="!editingKey || !editingKey.startsWith('legacy:')" class="admin-field grid">
          编码
          <UiInput v-model="draft.key" :readonly="Boolean(editingKey)" :disabled="busy" required
                   maxlength="80" pattern="[a-z0-9]+(-[a-z0-9]+)*" />
        </ShadcnLabel>
        <ShadcnLabel class="admin-field grid">
          名称 <UiInput v-model="draft.name" :maxlength="nameLimit" :disabled="busy" required />
        </ShadcnLabel>
        <ShadcnLabel class="admin-field grid">
          排序 <UiInput v-model="draft.sortOrder" type="number" min="0" max="9999" step="1" :disabled="busy" required />
        </ShadcnLabel>
        <p v-if="problem" class="text-sm text-destructive" role="alert">{{ problem }}</p>
      </form>
      <template #footer>
        <UiButton variant="outline" :disabled="busy" @click="open = false">取消</UiButton>
        <UiButton type="submit" :form="editorId" :disabled="busy">{{ busy ? '保存中…' : '保存' }}</UiButton>
      </template>
    </AdminDrawer>
  </div>
</template>

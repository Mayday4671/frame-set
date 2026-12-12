<script setup lang="ts">
import { RotateCcw, Save, SlidersHorizontal } from '@lucide/vue'
import { useDebounceFn } from '@vueuse/core'
import { useToastManager } from 'reka-ui'
import { AdminAiOptimizerCard, AdminSettingGroupCard } from '#components'
import '~/assets/css/admin-ops.css'
import type { SystemSettingGroup } from '~/types/settings'

/**
 * 后台全局系统配置管理页（/admin/settings）。
 * 通过独立可复用的 `AdminSettingGroupCard` 渲染各分组配置项，支持分组筛选、关键词检索、单组或全量保存及即时生效。
 */
definePageMeta({ layout: 'admin', middleware: 'admin-auth' })
useSeoMeta({ title: '全局配置', robots: 'noindex' })

const { data, status, error, refresh } = useAdminRead<SystemSettingGroup[]>('/api/admin/settings')
const { mutate } = useAdminAuth()
const { refresh: refreshPublicSettings } = usePublicSettings()
const { add: notify } = useToastManager()

const route = useRoute()
function routeGroup(group: unknown) {
  if (route.query.drive || route.query.openDrivePicker) return 'studio-drive'
  return typeof group === 'string' && group ? group : 'security'
}
const activeGroup = ref(routeGroup(route.query.group))
watch(() => route.query.group, group => {
  activeGroup.value = routeGroup(group)
  clearSearch()
})
const search = ref('')
const keyword = ref('')
function applySearch() {
  keyword.value = search.value.trim()
}
function clearSearch() {
  search.value = ''
  keyword.value = ''
}
watch(search, useDebounceFn(applySearch, 180))
const draftValues = reactive<Record<string, string>>({})
const savingGroup = ref<string | null>(null)
const problem = ref('')

const groups = computed(() => data.value ?? [])
const groupOptions = computed(() => [
  ...groups.value.map(group => ({ value: group.key, label: group.label })),
  { value: 'studio-images', label: '后台 AI 生图' },
  { value: 'studio-drive', label: 'Google 云盘同步' },
  { value: 'all', label: '全部分组' },
])

const skipNextWatchSync = ref(false)

/** 将服务端返回的最新配置值全量同步到表单草稿 */
function syncDraft(list: SystemSettingGroup[]) {
  for (const key of Object.keys(draftValues)) delete draftValues[key]
  for (const group of list) {
    for (const item of group.items) {
      draftValues[item.key] = item.value
    }
  }
}

watch(data, (list) => {
  if (!list) return
  if (!groupOptions.value.some(option => option.value === activeGroup.value)) activeGroup.value = list[0]?.key ?? 'all'
  if (skipNextWatchSync.value) {
    skipNextWatchSync.value = false
    return
  }
  syncDraft(list)
}, { immediate: true })

// 取消恢复到打开弹窗前的草稿，保留草稿则可以跨分组一次提交。
const editingGroup = ref('')
let originalDraft: Record<string, string> = {}
function beginEdit(key: string) {
  originalDraft = { ...draftValues }
  problem.value = ''
  editingGroup.value = key
}
function closeEditor(keep: boolean) {
  if (savingGroup.value) return
  if (!keep) Object.assign(draftValues, originalDraft)
  editingGroup.value = ''
  originalDraft = {}
  problem.value = ''
}

const visibleGroups = computed(() => {
  const term = keyword.value.trim().toLowerCase()
  return groups.value
    .filter(group => activeGroup.value === 'all' || group.key === activeGroup.value)
    .map((group) => {
      if (!term || group.key === editingGroup.value) return group
      const groupMatched = group.label.toLowerCase().includes(term) || group.description.toLowerCase().includes(term)
      const items = group.items.filter(item =>
        item.label.toLowerCase().includes(term)
        || item.key.toLowerCase().includes(term)
        || item.description.toLowerCase().includes(term))
      if (groupMatched || (group.key === 'ai' && items.length)) return group
      return { ...group, items }
    })
    .filter(group => group.items.length > 0)
})
const showStudioSettings = computed(() => {
  const term = keyword.value.trim().toLowerCase()
  return (activeGroup.value === 'all' || activeGroup.value === 'studio-images')
    && (!term || ['后台 ai 生图', '角色合成台', 'api key', '密钥', '服务商', '接口地址', '模型'].some(text => text.includes(term)))
})
const showDriveSettings = computed(() => {
  const term = keyword.value.trim().toLowerCase()
  return (activeGroup.value === 'all' || activeGroup.value === 'studio-drive')
    && (!term || ['google drive', 'google 云盘同步', '壁纸', '文件夹'].some(text => text.includes(term)))
})

const dirtyEntries = computed(() => {
  const changed: Record<string, string> = {}
  for (const group of groups.value) {
    for (const item of group.items) {
      const value = draftValues[item.key] ?? item.value
      if (value !== item.value) changed[item.key] = value
    }
  }
  return changed
})
const totalDirty = computed(() => Object.keys(dirtyEntries.value).length)
const busy = computed(() => savingGroup.value !== null || status.value === 'pending')

/** 更新单条配置草稿值 */
function updateValue(key: string, value: string) {
  draftValues[key] = value
}

/** 将指定分组下的全部配置项草稿恢复为内置默认值（需点击保存才写入后端） */
function resetGroupDefaults(groupKey: string) {
  const group = groups.value.find(item => item.key === groupKey)
  if (!group) return
  for (const item of group.items) {
    draftValues[item.key] = item.defaultValue
  }
}

/** 放弃所有未保存的草稿变更并还原到当前服务端值 */
function discardChanges() {
  syncDraft(groups.value)
  problem.value = ''
}

/** 提交单个分组或全部已修改配置项，保存后同步刷新前台公开配置开关 */
async function saveSettings(groupKey?: string) {
  if (busy.value) return
  const payload: Record<string, string> = {}
  for (const group of groups.value) {
    if (groupKey && group.key !== groupKey) continue
    for (const item of group.items) {
      const next = draftValues[item.key] ?? item.value
      if (next !== item.value) payload[item.key] = next
    }
  }
  const count = Object.keys(payload).length
  if (!count) return

  const prevServerValues: Record<string, string> = {}
  for (const group of groups.value) {
    for (const item of group.items) {
      prevServerValues[item.key] = item.value
    }
  }
  const savedKeys = new Set(Object.keys(payload))

  savingGroup.value = groupKey ?? '__all__'
  problem.value = ''
  try {
    const updated = await mutate<SystemSettingGroup[]>('/api/admin/settings', 'PUT', { values: payload })
    // 局部保存时仅刷新已提交键及未修改键，保留其他分组尚未提交的表单草稿，避免静默丢失编辑。
    skipNextWatchSync.value = true
    data.value = updated
    if (!groupKey) {
      syncDraft(updated)
    } else {
      for (const group of updated) {
        for (const item of group.items) {
          const prevServer = prevServerValues[item.key]
          const wasClean = draftValues[item.key] === undefined || draftValues[item.key] === prevServer
          if (savedKeys.has(item.key) || wasClean) {
            draftValues[item.key] = item.value
          }
        }
      }
    }
    editingGroup.value = ''
    originalDraft = {}
    void refreshPublicSettings()
    notify({ status: 'success', title: `已保存 ${count} 项全局配置` })
  } catch (err) {
    const message = adminErrorMessage(err, '保存全局配置失败，请检查参数后重试。')
    problem.value = message
    notify({ status: 'error', title: '保存全局配置失败', description: message, duration: 5500 })
  } finally {
    savingGroup.value = null
  }
}
</script>

<template>
  <div class="admin-page-stack">
    <h1 class="sr-only">全局配置</h1>
    <div class="ops-toolbar">
      <div class="ops-tabs" role="group" aria-label="配置分组">
        <UiButton unstyled v-for="item in groupOptions" :key="item.value" type="button" :aria-pressed="activeGroup === item.value"
                @click="activeGroup = item.value">{{ item.label }}</UiButton>
      </div>
      <InspiraHaloSearch v-model="search" appearance="toolbar" class="admin-search-field" label="搜索配置项"
                         :maxlength="100" placeholder="搜索配置名称、键名或说明" :has-applied-query="!!keyword"
                         @submit="applySearch" @clear="clearSearch" />
    </div>
    <div v-if="totalDirty" class="admin-actions justify-end">
      <span class="me-auto text-muted-foreground" role="status">有 {{ totalDirty }} 项修改尚未保存</span>
      <UiButton type="button" variant="outline" :disabled="busy" @click="discardChanges">
        <RotateCcw aria-hidden="true" /> 放弃修改
      </UiButton>
      <UiButton type="button" :disabled="busy" @click="saveSettings()">
        <Save aria-hidden="true" /> {{ savingGroup === '__all__' ? '正在保存…' : '保存全部修改' }}
      </UiButton>
    </div>
    <p v-if="problem && !editingGroup" class="admin-error" role="alert">{{ problem }}</p>

    <AdminEmptyState v-if="error && !data" title="全局配置加载失败" role="alert">
      <UiButton type="button" variant="outline" size="sm" @click="refresh()">重试</UiButton>
    </AdminEmptyState>
    <AdminLoading v-else-if="!data" label="正在加载全局配置" variant="table" :columns="3" />
    <AdminEmptyState v-else-if="!visibleGroups.length && !showStudioSettings && !showDriveSettings" :icon="SlidersHorizontal" title="没有匹配的配置项">
      <UiButton v-if="keyword || activeGroup !== 'all'" type="button" variant="outline" size="sm"
                @click="clearSearch(); activeGroup = 'all'">
        清空筛选
      </UiButton>
    </AdminEmptyState>
    <div v-else class="settings-groups">
      <component :is="group.key === 'ai' ? AdminAiOptimizerCard : AdminSettingGroupCard"
                 v-for="group in visibleGroups" :key="group.key"
                 :group="group" :values="draftValues" :busy="busy" :open="editingGroup === group.key"
                 :problem="problem" :saving="savingGroup === group.key || savingGroup === '__all__'"
                 @edit="beginEdit(group.key)" @close="closeEditor" @update:value="updateValue"
                 @save="saveSettings" @reset-defaults="resetGroupDefaults" />
      <AdminStudioImageSettingsCard v-if="showStudioSettings" />
      <AdminStudioDriveCard v-if="showDriveSettings" />
    </div>
  </div>
</template>

<style scoped>
.settings-groups { display: grid; min-width: 0; gap: var(--admin-gap); }
</style>

<script setup lang="ts">
import { Pencil, Plus, Search, Trash2, UploadCloud } from '@lucide/vue'
import { useToastManager } from 'reka-ui'
import type { AdminPage } from '~/types/admin'
import type { ReferenceImportResult, ReferenceInput, ReferenceItem, ReferenceLibrary } from '~/types/reference'

definePageMeta({ layout: 'admin', middleware: 'admin-auth' })
useSeoMeta({ title: '参考图库管理', robots: 'noindex' })
const endpoint = '/api/admin/references'
const library = ref('_all')
const publication = ref('_all')
const search = ref('')
const q = ref('')
const page = ref(1)
const pageSize = ref(15)
const { data, status, error: readError, refresh } = useAdminRead<AdminPage<ReferenceItem>>(endpoint, {
  q, page, pageSize, library: () => library.value === '_all' ? '' : library.value,
  published: () => publication.value === '_all' ? undefined : publication.value,
})
watch([library, publication, q, pageSize], () => { page.value = 1 })
const { mutate } = useAdminAuth()
const { add: notify } = useToastManager()
const draft = ref<ReferenceInput>()
const editingId = ref<number>()
const editError = ref('')
const deleteTarget = ref<ReferenceItem>()
const busy = ref(false)
const problem = ref('')
const importOpen = ref(false)
const importFile = useTemplateRef<HTMLInputElement>('import-file')
const fileName = ref('')
const manifest = ref<{ version: number; publish?: boolean; items: unknown[] }>()
const publishOnImport = ref(false)
const importError = ref('')

function create() {
  editingId.value = undefined
  editError.value = ''
  draft.value = {
    library: library.value === '_all' ? 'pose' : library.value as ReferenceLibrary,
    externalId: '', title: '', source: { key: '', name: '', url: '' }, sensitive: false, facets: [],
    images: [{ url: '', variant: library.value === '_all' || library.value === 'pose' ? 'mannequin' : 'reference' }],
  }
}

function edit(item: ReferenceItem) {
  editingId.value = item.id
  editError.value = ''
  const { id, published, ...input } = JSON.parse(JSON.stringify(item)) as ReferenceItem
  draft.value = input
}

async function save() {
  if (!draft.value || busy.value) return
  editError.value = ''
  busy.value = true
  try {
    await mutate(editingId.value ? endpoint + '/' + editingId.value : endpoint, editingId.value ? 'PUT' : 'POST', draft.value)
    draft.value = undefined
    notify({ status: 'success', title: '参考素材已保存' })
    await refresh()
  } catch (error) {
    editError.value = adminErrorMessage(error, '保存失败，请检查填写内容。')
  } finally {
    busy.value = false
  }
}

async function setPublication(item: ReferenceItem) {
  if (busy.value) return
  busy.value = true
  problem.value = ''
  try {
    await mutate(endpoint + '/' + item.id + '/publication', 'PATCH', { published: !item.published })
    notify({ status: 'success', title: item.published ? '素材已下架' : '素材已发布' })
    await refresh()
  } catch (error) {
    problem.value = adminErrorMessage(error)
  } finally {
    busy.value = false
  }
}

async function remove() {
  if (!deleteTarget.value || busy.value) return
  busy.value = true
  problem.value = ''
  try {
    await mutate(endpoint + '/' + deleteTarget.value.id, 'DELETE')
    deleteTarget.value = undefined
    notify({ status: 'success', title: '素材已删除' })
    await refresh()
  } catch (error) {
    problem.value = adminErrorMessage(error)
  } finally {
    busy.value = false
  }
}

function showImport() {
  fileName.value = ''
  manifest.value = undefined
  publishOnImport.value = false
  importError.value = ''
  importOpen.value = true
}

async function readFile(event: Event) {
  const control = event.target as HTMLInputElement
  const file = control.files?.[0]
  if (!file) return
  manifest.value = undefined
  importError.value = ''
  fileName.value = file.name
  try {
    if (file.size > 24 * 1024 * 1024) throw new Error('文件超过 24 MiB，请拆成多个批次。')
    const payload = JSON.parse((await file.text()).replace(/^\uFEFF/, ''))
    if (control.files?.[0] !== file) return
    if (payload?.version !== 1 || !Array.isArray(payload.items) || payload.items.length < 1 || payload.items.length > 200) {
      throw new Error('请选择 v1 格式的 JSON 文件，每批应包含 1–200 条素材。')
    }
    manifest.value = payload
    publishOnImport.value = payload.publish === true
  } catch (error) {
    if (control.files?.[0] === file) importError.value = error instanceof SyntaxError ? 'JSON 格式有误。' : (error as Error).message
  }
}

async function ingest() {
  if (!manifest.value || busy.value) return
  const payload = { ...manifest.value, publish: publishOnImport.value }
  busy.value = true
  importError.value = ''
  try {
    const result = await mutate<ReferenceImportResult>(endpoint + '/import', 'POST', payload)
    importOpen.value = false
    notify({ status: 'success', title: '已导入 ' + result.processed + ' 条参考素材' })
    await refresh()
  } catch (error) {
    importError.value = adminErrorMessage(error, '导入失败，请检查文件。')
  } finally {
    busy.value = false
  }
}
</script>

<template>
  <div class="admin-page-stack">
    <UiCard class="flex flex-wrap items-center justify-between gap-3 p-4">
      <form class="flex flex-wrap items-center gap-2" role="search" @submit.prevent="q = search.trim()">
        <UiSelect v-model="library" label="参考图库" :options="[{ value: '_all', label: '全部图库' }, ...referenceLibraryOptions]" />
        <UiSelect v-model="publication" label="发布状态" :options="[{ value: '_all', label: '全部状态' }, { value: 'true', label: '已发布' }, { value: 'false', label: '未发布' }]" />
        <UiInput v-model="search" type="search" maxlength="120" aria-label="搜索参考素材" placeholder="搜索标题、来源或编号" />
        <UiButton type="submit" variant="outline" size="sm"><Search aria-hidden="true" /> 搜索</UiButton>
      </form>
      <div class="admin-actions">
        <UiButton type="button" variant="outline" :disabled="busy" @click="showImport"><UploadCloud aria-hidden="true" /> 导入 JSON</UiButton>
        <UiButton type="button" :disabled="busy" @click="create"><Plus aria-hidden="true" /> 新增素材</UiButton>
      </div>
    </UiCard>
    <p v-if="problem" class="admin-error" role="alert">{{ problem }}</p>
    <UiCard>
      <AdminEmptyState v-if="readError" title="参考素材加载失败">
        <UiButton type="button" variant="outline" @click="refresh()">重试</UiButton>
      </AdminEmptyState>
      <AdminLoading v-else-if="!data" label="正在加载参考素材" variant="table" :columns="6" />
      <AdminEmptyState v-else-if="!data.items.length" title="暂无符合条件的参考素材" />
      <template v-else>
        <UiTable label="参考素材列表">
          <template #header>
            <ShadcnTableRow>
              <ShadcnTableHead>素材</ShadcnTableHead>
              <ShadcnTableHead>图库</ShadcnTableHead>
              <ShadcnTableHead>来源</ShadcnTableHead>
              <ShadcnTableHead>图片</ShadcnTableHead>
              <ShadcnTableHead>状态</ShadcnTableHead>
              <ShadcnTableHead class="text-right">操作</ShadcnTableHead>
            </ShadcnTableRow>
          </template>
          <ShadcnTableRow v-for="item in data.items" :key="item.id">
            <ShadcnTableCell>
              <button type="button" class="flex max-w-[24rem] items-center gap-2 text-left hover:text-primary" @click="edit(item)">
                <img v-if="item.images[0]" :src="item.images[0].thumbnailUrl || item.images[0].url" alt=""
                     class="size-9 shrink-0 rounded-md bg-muted object-cover" loading="lazy" referrerpolicy="no-referrer">
                <span class="min-w-0"><strong class="block truncate">{{ item.title }}</strong><small class="text-muted-foreground">{{ item.externalId }}</small></span>
              </button>
            </ShadcnTableCell>
            <ShadcnTableCell>{{ getReferenceLibrary(item.library).name }}</ShadcnTableCell>
            <ShadcnTableCell>{{ item.source.name }}</ShadcnTableCell>
            <ShadcnTableCell>{{ item.images.length }}</ShadcnTableCell>
            <ShadcnTableCell>
              <UiBadge :variant="item.published ? 'success' : 'outline'">{{ item.published ? '已发布' : '未发布' }}</UiBadge>
              <UiBadge v-if="item.sensitive" variant="warning" class="ml-1">敏感</UiBadge>
            </ShadcnTableCell>
            <ShadcnTableCell class="text-right">
              <div class="inline-flex items-center gap-1.5">
                <UiButton type="button" size="sm" variant="outline" :disabled="busy" @click="edit(item)"><Pencil aria-hidden="true" /> 编辑</UiButton>
                <UiButton type="button" size="sm" variant="outline" :disabled="busy" @click="setPublication(item)">{{ item.published ? '下架' : '发布' }}</UiButton>
                <UiButton type="button" size="icon" variant="destructive-outline" class="size-8" :disabled="busy" :aria-label="'删除 ' + item.title"
                          @click="deleteTarget = item; problem = ''"><Trash2 aria-hidden="true" /></UiButton>
              </div>
            </ShadcnTableCell>
          </ShadcnTableRow>
        </UiTable>
        <UiPagination :page="data.page" :page-size="data.pageSize" :total="data.total" :page-sizes="[15, 30, 48]"
                      :busy="status === 'pending'" @page="page = $event" @page-size="pageSize = $event" />
      </template>
    </UiCard>
    <AdminReferenceEditor v-if="draft" v-model="draft" :editing="Boolean(editingId)" :busy="busy" :error="editError"
                          @save="save" @close="draft = undefined" />
    <UiDialog :open="importOpen" title="导入参考素材" description="上传 v1 格式的 JSON，每批最多 200 条参考素材。"
              :close-on-outside="false" :close-on-esc="!busy" @update:open="value => { if (!busy) importOpen = value }">
      <div class="admin-stack mt-4">
        <input ref="import-file" type="file" accept=".json,application/json" class="sr-only" tabindex="-1" aria-label="参考素材 JSON 文件"
               :disabled="busy" @change="readFile">
        <UiButton type="button" variant="outline" :disabled="busy" @click="importFile?.click()"><UploadCloud aria-hidden="true" /> 选择 JSON 文件</UiButton>
        <p v-if="fileName" class="break-all text-sm text-muted-foreground">{{ fileName }}{{ manifest ? ' · ' + manifest.items.length + ' 条' : '' }}</p>
        <div class="admin-check">
          <ShadcnCheckbox id="reference-import-publish" :model-value="publishOnImport" :disabled="busy"
                          @update:model-value="publishOnImport = $event === true" />
          <ShadcnLabel for="reference-import-publish">导入后立即发布</ShadcnLabel>
        </div>
        <p v-if="importError" class="admin-error" role="alert">{{ importError }}</p>
      </div>
      <template #footer>
        <UiButton type="button" variant="outline" :disabled="busy" @click="importOpen = false">取消</UiButton>
        <UiButton type="button" :disabled="!manifest || busy" @click="ingest">{{ busy ? '正在导入…' : '开始导入' }}</UiButton>
      </template>
    </UiDialog>
    <UiDialog :open="Boolean(deleteTarget)" title="删除参考素材" :close-on-esc="!busy" :close-on-outside="false"
              @update:open="value => { if (!value && !busy) deleteTarget = undefined }">
      <p class="mt-4 text-sm">{{ deleteTarget?.title }}</p>
      <p v-if="problem" class="admin-error mt-2" role="alert">{{ problem }}</p>
      <template #footer>
        <UiButton type="button" variant="outline" :disabled="busy" @click="deleteTarget = undefined">取消</UiButton>
        <UiButton type="button" variant="destructive" :disabled="busy" @click="remove">确认删除</UiButton>
      </template>
    </UiDialog>
  </div>
</template>

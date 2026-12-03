<script setup lang="ts">
import { FileCheck2, History, UploadCloud } from '@lucide/vue'
import type { AdminImportBatch, AdminPage, CaseStatus } from '~/types/admin'

interface Preview {
  sourceName: string
  cases: {
    externalId: string
    title: string
    sourceUrl: string
    license: string | null
    evidenceUrl: string | null
    prompt: string
    cover: string | null
    coverUrl: string | null
    imageCount: number
    status: CaseStatus
    duplicate: boolean
  }[]
}

definePageMeta({ layout: 'admin', middleware: 'admin-auth' })
useSeoMeta({ title: '素材导入', robots: 'noindex' })

const { mutate } = useAdminAuth()
const options = ref({ page: 1, pageSize: 10 })
const { data: batches, error: listError, status: listStatus, refresh } = await useFetch<AdminPage<AdminImportBatch>>('/api/admin/imports', {
  query: options,
})
const manifests = shallowRef<File[]>([])
const manifest = computed(() => manifests.value[0])
const images = shallowRef<File[]>([])
const previews = shallowRef<Record<string, string>>({})
const result = shallowRef<Preview>()
const busy = ref(false)
const notice = ref('')
const problem = ref('')

function discardThumbnails() {
  for (const url of Object.values(previews.value)) URL.revokeObjectURL(url)
  previews.value = {}
}

watch([manifests, images], () => {
  discardThumbnails()
  result.value = undefined
  notice.value = ''
  problem.value = ''
})

onBeforeUnmount(discardThumbnails)

async function upload(commit: boolean) {
  if (!manifest.value || busy.value || (commit && !result.value)) return
  busy.value = true
  problem.value = ''
  notice.value = ''
  const form = new FormData()
  form.append('manifest', manifest.value)
  for (const image of images.value) form.append('images', image)
  try {
    if (commit) {
      const batch = await mutate<AdminImportBatch>('/api/admin/imports', 'POST', form)
      notice.value = `已导入 ${batch.importedCases} 条案例，跳过 ${batch.totalCases - batch.importedCases} 条重复记录。`
      result.value = undefined
      discardThumbnails()
      if (options.value.page === 1) await refresh()
      else options.value.page = 1
    } else {
      result.value = await mutate<Preview>('/api/admin/imports/preview', 'POST', form)
      discardThumbnails()
      const covers = new Set(result.value.cases.map(item => item.cover))
      previews.value = Object.fromEntries(images.value.filter(file => covers.has(file.name))
        .map(file => [file.name, URL.createObjectURL(file)]))
    }
  } catch (error) {
    problem.value = adminErrorMessage(error, '无法处理本批素材，请检查文件后重试。')
  } finally {
    busy.value = false
  }
}
</script>

<template>
  <h1 class="sr-only">素材导入</h1>
  <UiCard>
    <header class="admin-card-header"><h2><UploadCloud :size="18" aria-hidden="true" /> 上传新批次</h2></header>
    <div class="admin-form-grid p-4">
      <InspiraFileUpload id="import-manifest" v-model="manifests" title="选择或拖入清单"
                        description="manifest.json" accept=".json" :disabled="busy" @invalid="problem = $event" />
      <InspiraFileUpload id="import-images" v-model="images" title="选择或拖入本地图片"
                        description="JPG 或 PNG，远程图片可跳过" accept=".jpg,.jpeg,.png" multiple :disabled="busy" @invalid="problem = $event" />
    </div>
    <div class="admin-card-footer admin-actions">
      <UiButton type="button" :variant="result ? 'outline' : 'default'" :disabled="busy || !manifest" @click="upload(false)">
        <FileCheck2 aria-hidden="true" />
        {{ busy ? '正在处理…' : '校验并预览' }}
      </UiButton>
      <UiButton v-if="result" type="button" :disabled="busy" @click="upload(true)">确认导入</UiButton>
    </div>
    <p v-if="problem" class="admin-error px-4 pb-4" role="alert">{{ problem }}</p>
    <p v-if="notice" class="px-4 pb-4" role="status">{{ notice }} <NuxtLink class="text-primary underline" to="/admin/cases">查看案例</NuxtLink></p>
  </UiCard>

  <section v-if="result" class="admin-section">
    <h2>{{ result.sourceName }} · {{ result.cases.length }} 条案例</h2>
    <ul class="admin-stack">
      <UiCard v-for="item in result.cases" :key="item.externalId" as="li" class="import-preview p-4">
        <img v-if="item.coverUrl || (item.cover && previews[item.cover])"
             :src="item.coverUrl ?? (item.cover ? previews[item.cover] : undefined)"
             :alt="item.title" width="96" height="96" loading="lazy" referrerpolicy="no-referrer">
        <div>
          <h3>{{ item.title }} <UiBadge v-if="item.duplicate" variant="warning">重复</UiBadge>
            <AdminCaseStatus v-else :status="item.status" />
          </h3>
          <p class="admin-muted">{{ item.imageCount }} 张图 · {{ item.license ?? '待补授权' }}</p>
          <p class="import-prompt">{{ item.prompt }}</p>
          <div class="admin-actions">
            <a :href="item.sourceUrl" target="_blank" rel="noopener noreferrer">原始来源</a>
            <a v-if="item.evidenceUrl" :href="item.evidenceUrl" target="_blank" rel="noopener noreferrer">授权依据</a>
          </div>
        </div>
      </UiCard>
    </ul>
  </section>

  <UiCard class="admin-section" :aria-busy="listStatus === 'pending'">
    <header class="admin-card-header"><h2><History :size="18" aria-hidden="true" /> 导入记录</h2></header>
    <UiTable v-if="batches?.items.length && !listError" label="导入记录">
      <template #header><ShadcnTableRow><ShadcnTableHead scope="col">来源</ShadcnTableHead><ShadcnTableHead scope="col">导入</ShadcnTableHead><ShadcnTableHead scope="col">重复</ShadcnTableHead><ShadcnTableHead scope="col">操作人</ShadcnTableHead><ShadcnTableHead scope="col">时间</ShadcnTableHead></ShadcnTableRow></template>
      <ShadcnTableRow v-for="batch in batches.items" :key="batch.id">
        <ShadcnTableCell>{{ batch.sourceName }}</ShadcnTableCell><ShadcnTableCell>{{ batch.importedCases }}</ShadcnTableCell>
        <ShadcnTableCell>{{ batch.totalCases - batch.importedCases }}</ShadcnTableCell>
        <ShadcnTableCell>{{ batch.createdBy }}</ShadcnTableCell><ShadcnTableCell>{{ formatAdminTime(batch.createdAt) }}</ShadcnTableCell>
      </ShadcnTableRow>
    </UiTable>
    <AdminEmptyState v-else-if="listError" title="导入记录加载失败" role="alert">
      <UiButton type="button" variant="outline" size="sm" @click="refresh()">重试</UiButton>
    </AdminEmptyState>
    <AdminEmptyState v-else :icon="History" :title="listStatus === 'pending' ? '正在加载导入记录…' : '暂无导入记录'" />
    <UiPagination v-if="batches?.total && !listError" :page="batches.page" :page-size="batches.pageSize" :total="batches.total"
                  :busy="listStatus === 'pending'" @page="options.page = $event"
                  @page-size="options = { page: 1, pageSize: $event }" />
  </UiCard>
</template>

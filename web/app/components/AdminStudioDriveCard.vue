<script setup lang="ts">
/**
 * 后台「Google 云盘同步」配置卡片。
 * 负责 Google OAuth 授权发起、Picker 目标文件夹选择、断开连接以及壁纸异步上传队列进度与失败重试。
 */
import { useToastManager } from 'reka-ui'
import { Folder, FolderOpen, RefreshCw } from '@lucide/vue'
import { until, useIntervalFn } from '@vueuse/core'

type Upload = { caseId: number; fileName: string; state: 'pending' | 'synced' | 'failed'; folderId: string; driveFileId?: string; errorMessage?: string }
type DriveStatus = { configured: boolean; choosingFolder: boolean; folderId?: string; folderName?: string; uploads: Upload[] }
type PickerCredentials = { accessToken: string; apiKey: string; projectNumber: string }

interface PickerView {
  setIncludeFolders(value: boolean): PickerView
  setSelectFolderEnabled(value: boolean): PickerView
  setMimeTypes(types: string): PickerView
  setMode(mode: string): PickerView
}

interface PickerBuilder {
  addView(view: PickerView): PickerBuilder
  enableFeature(feature: string): PickerBuilder
  setAppId(id: string): PickerBuilder
  setDeveloperKey(key: string): PickerBuilder
  setOAuthToken(token: string): PickerBuilder
  setOrigin(origin: string): PickerBuilder
  setDocument(document: Document): PickerBuilder
  setLocale(locale: string): PickerBuilder
  setSize(width: number, height: number): PickerBuilder
  setCallback(callback: (data: { action: string; docs?: { id: string }[] }) => void): PickerBuilder
  build(): { setVisible(visible: boolean): void; dispose(): void }
}

type GooglePicker = {
  PickerBuilder: new () => PickerBuilder
  DocsView: new () => PickerView
  DocsViewMode: { LIST: string }
  Feature: { NAV_HIDDEN: string }
}
type PickerWindow = Window & {
  gapi?: { load(name: string, options: { callback: () => void; onerror: () => void; ontimeout: () => void; timeout: number }): void }
  google?: { picker?: GooglePicker }
}

const base = '/api/admin/settings/studio-drive'
const settingsPage = '/admin/settings'
const pickerFramePage = '/admin/google-drive-picker-frame'
const route = useRoute()
const router = useRouter()
const { mutate } = useAdminAuth()
// 授权 Cookie 作用域限定在 API 路径下，仅由浏览器发起的客户端请求携带，不会随设置页 SSR 请求发送。
const { data, error, refresh } = useFetch<DriveStatus>(base, { server: false, cache: 'no-store', retry: 0 })
const folderName = computed(() => data.value?.folderName ?? 'AI后台生成壁纸库')
const busy = ref(false)
const { add: notify } = useToastManager()
const problem = ref('')
const confirming = ref<'authorize' | 'disconnect'>()
const pickerOpen = ref(false)
const pickerHost = ref<HTMLIFrameElement>()
const pickerDocument = shallowRef<Document | null>(null)
let activePicker: ReturnType<PickerBuilder['build']> | undefined
const callbackErrors = new Map([
  ['cancelled', 'Google 云盘授权已取消。'],
  ['expired', '连接请求已过期，请重新授权。'],
  ['error', 'Google 云盘授权失败，请检查 Google Cloud 配置后重试。'],
])
const connectionStatus = computed(() => {
  if (error.value) return { label: '无法读取状态', variant: 'destructive' } as const
  if (!data.value) return { label: '正在读取状态', variant: 'secondary' } as const
  if (data.value.folderId) return { label: '已连接', variant: 'success' } as const
  if (data.value.choosingFolder) return { label: '已授权，待选择文件夹', variant: 'success' } as const
  return { label: data.value.configured ? '未连接' : '待配置', variant: 'outline' } as const
})
const notice = computed(() => {
  if (error.value) return 'Google 云盘同步配置加载失败。'
  if (!data.value) return ''
  if (route.query.drive === 'pick' && !data.value.choosingFolder && !data.value.folderId) {
    return '本次 Google 授权会话已失效，请重新连接。'
  }
  return callbackErrors.get(String(route.query.drive)) ?? ''
})
const statusNames = { pending: '待同步', synced: '已同步', failed: '同步失败' }
const { pause, resume } = useIntervalFn(() => void refresh().catch(() => {}), 4000, { immediate: false })
watch(() => !!data.value?.folderId && data.value.uploads.some(upload => upload.state === 'pending' && upload.folderId === data.value?.folderId), pending => {
  if (pending) resume()
  else pause()
}, { immediate: true })

function disposePicker() {
  activePicker?.dispose()
  activePicker = undefined
  pickerDocument.value = null
}
watch(pickerOpen, (open) => { if (!open) disposePicker() })
onBeforeUnmount(disposePicker)

function loadPicker(document: Document): Promise<GooglePicker> {
  const host = document.defaultView as PickerWindow | null
  return new Promise((resolve, reject) => {
    const fail = () => reject(new Error('无法加载 Google 文件夹选择器，请检查网络后重试。'))
    if (!host) return fail()
    if (host.google?.picker) return resolve(host.google.picker)
    const load = () => {
      if (!host.gapi) return fail()
      host.gapi.load('picker', {
        callback: () => host.google?.picker ? resolve(host.google.picker) : fail(),
        onerror: fail, ontimeout: fail, timeout: 12000,
      })
    }
    if (host.gapi) return load()
    const script = document.createElement('script')
    const timer = window.setTimeout(() => { script.remove(); fail() }, 12000)
    script.src = 'https://apis.google.com/js/api.js'
    script.async = true
    script.onload = () => { window.clearTimeout(timer); load() }
    script.onerror = () => { window.clearTimeout(timer); script.remove(); fail() }
    document.head.append(script)
  })
}

async function perform(action: () => Promise<void>) {
  if (busy.value) return
  busy.value = true
  problem.value = ''
  try {
    await action()
  } catch (err) {
    problem.value = adminRequestStatus(err) === undefined && err instanceof Error ? err.message
      : adminErrorMessage(err, 'Google 云盘操作失败，请稍后重试。')
    // 目录选择器保留带重试入口的错误页，其他操作只通知一次。
    if (!pickerOpen.value) notify({ status: 'error', title: '云盘操作失败', description: problem.value })
  } finally {
    busy.value = false
  }
}

function authorize() {
  return perform(async () => {
    const { url } = await mutate<{ url: string }>(`${base}/authorize`, 'POST')
    window.location.assign(url)
  })
}

function selectFolder() {
  const documentUrl = window.performance.getEntriesByType('navigation')[0]?.name
  // 客户端路由切换会沿用原文档的 CSP 策略，因此在打开 Google Picker 前先重新加载设置页文档。
  if (!documentUrl || new URL(documentUrl).pathname !== settingsPage) {
    const next = new URL(settingsPage, window.location.origin)
    if (typeof route.query.drive === 'string') next.searchParams.set('drive', route.query.drive)
    next.searchParams.set('group', 'studio-drive')
    next.searchParams.set('openDrivePicker', '1')
    window.location.assign(next.href)
    return
  }
  return openPicker()
}

onMounted(() => {
  if (route.query.openDrivePicker !== '1') return
  const query = { ...route.query }
  delete query.openDrivePicker
  void router.replace({ query })
  void openPicker()
})

function openPicker() {
  return perform(async () => {
    pickerDocument.value = null
    pickerOpen.value = true
    await nextTick()
    loadPickerDocument()
    const host = await until(pickerDocument).not.toBeNull({ timeout: 12000 })
    if (!pickerOpen.value) return
    if (!host) throw new Error('无法打开 Google 文件夹选择器。')
    // 在宿主窗口中运行 Google Picker，确保选中与取消回调能够准确回传到当前弹窗。
    const [credentials, picker] = await Promise.all([mutate<PickerCredentials>(`${base}/picker`, 'POST'), loadPicker(host)])
    if (!pickerOpen.value) return
    const layout = host.createElement('style')
    layout.textContent = `
      html, body { width: 100%; height: 100%; margin: 0; padding: 0; overflow: hidden; }
      .picker-dialog-bg { display: none !important; }
      .picker-dialog { width: 100% !important; height: 100% !important; inset: 0 !important; border: 0 !important; padding: 0 !important; outline: 0; box-shadow: none; }
      .picker-dialog-frame { display: block; width: 100% !important; height: 100% !important; border: 0 !important; }
    `
    host.head.append(layout)
    const view = new picker.DocsView().setIncludeFolders(true).setSelectFolderEnabled(true)
      .setMimeTypes('application/vnd.google-apps.folder').setMode(picker.DocsViewMode.LIST)
    activePicker = new picker.PickerBuilder().addView(view).enableFeature(picker.Feature.NAV_HIDDEN).setAppId(credentials.projectNumber)
      .setDeveloperKey(credentials.apiKey).setOAuthToken(credentials.accessToken).setOrigin(window.location.origin)
      .setDocument(host).setLocale('zh-CN').setSize(host.documentElement.clientWidth, host.documentElement.clientHeight)
      .setCallback(({ action, docs }) => {
        if (!pickerOpen.value || (action !== 'picked' && action !== 'cancel')) return
        pickerOpen.value = false
        const folderId = docs?.[0]?.id
        if (action === 'picked' && folderId) {
          void perform(async () => {
            await mutate(`${base}/connect`, 'POST', { folderId })
            await refresh()
            await navigateTo({ query: { group: 'studio-drive' } }, { replace: true })
          })
        }
      }).build()
    activePicker.setVisible(true)
  })
}

function loadPickerDocument() {
  const host = pickerHost.value?.contentDocument
  if (host?.location?.pathname === pickerFramePage) pickerDocument.value = host
}

function disconnect() {
  return perform(async () => {
    await mutate(base, 'DELETE')
    confirming.value = undefined
    await refresh()
  })
}

function retry(caseId: number) {
  return perform(async () => {
    await mutate(`${base}/uploads/${caseId}/retry`, 'POST')
    await refresh()
  })
}
</script>

<template>
  <section class="ops-panel">
    <header>
      <h2>同步文件夹</h2>
      <UiBadge :variant="connectionStatus.variant" role="status">{{ connectionStatus.label }}</UiBadge>
    </header>
    <div class="flex flex-wrap items-center justify-between gap-4">
      <div class="flex min-w-0 items-center gap-4">
        <span class="folder-icon"><Folder :size="26" aria-hidden="true" /></span>
        <div class="min-w-0">
          <a v-if="data?.folderId" :href="`https://drive.google.com/drive/folders/${data.folderId}`" target="_blank" rel="noopener noreferrer"
             class="wrap-anywhere font-semibold hover:underline">{{ folderName }}</a>
          <span v-else class="font-semibold">Google 云盘</span>
          <p class="mt-1 text-muted-foreground">保存合成案例时，将成图自动上传到所选文件夹。</p>
        </div>
      </div>
      <div v-if="data?.configured" class="admin-actions">
        <template v-if="data.folderId">
          <UiButton variant="outline" type="button" :disabled="busy" @click="selectFolder"><FolderOpen aria-hidden="true" /> 更换文件夹</UiButton>
          <UiButton variant="outline" type="button" :disabled="busy" @click="confirming = 'authorize'">重新授权</UiButton>
          <UiButton variant="destructive-outline" type="button" :disabled="busy" @click="confirming = 'disconnect'">断开连接</UiButton>
        </template>
        <UiButton v-else-if="data.choosingFolder" type="button" :disabled="busy" @click="selectFolder">选择云盘文件夹</UiButton>
        <UiButton v-else type="button" :disabled="busy" @click="authorize">连接 Google 云盘</UiButton>
      </div>
    </div>
    <div v-if="notice && !pickerOpen && !confirming" class="admin-actions mt-4" role="alert">
      <span class="admin-error">{{ notice }}</span>
      <UiButton v-if="error" variant="outline" type="button" :disabled="busy" @click="refresh()">重试</UiButton>
    </div>
    <p v-if="data?.choosingFolder && !data.folderId" class="mt-4 text-muted-foreground">请选择壁纸同步文件夹以开启自动上传。</p>
    <p v-else-if="data?.choosingFolder && route.query.drive === 'pick'" class="mt-4 text-muted-foreground">Google 授权已完成，请选择同步文件夹以保存此次授权。</p>
    <p v-if="data && !data.configured" class="mt-4 text-muted-foreground">请先在服务器配置 Google OAuth 客户端、回调地址和 Picker API Key。</p>
  </section>

  <section v-if="data" class="ops-panel">
    <header>
      <h2>最近同步任务</h2>
      <NuxtLink class="ops-link" to="/admin/studio">前往合成台</NuxtLink>
    </header>
    <ul v-if="data.uploads.length" class="divide-y divide-border" aria-label="最近的壁纸同步任务">
      <li v-for="upload in data.uploads" :key="upload.caseId" class="drive-upload">
        <div class="flex min-w-0 items-center gap-3">
          <img :src="`/api/admin/cases/${upload.caseId}/media/1`" alt="" width="56" height="42" loading="lazy"
               class="aspect-4/3 rounded-md bg-muted object-cover" />
          <div class="min-w-0">
            <NuxtLink :to="`/admin/cases/${upload.caseId}`" class="block truncate hover:underline">{{ upload.fileName }}</NuxtLink>
            <p v-if="upload.errorMessage" class="wrap-anywhere text-sm text-muted-foreground">{{ upload.errorMessage }}</p>
          </div>
        </div>
        <div>
          <UiBadge :variant="upload.state === 'pending' ? 'warning' : upload.state === 'synced' ? 'success' : 'destructive'">
            {{ upload.state === 'pending' && upload.folderId !== data.folderId ? '等待连接目标文件夹' : statusNames[upload.state] }}
          </UiBadge>
        </div>
        <div class="text-end">
          <a v-if="upload.state === 'synced' && upload.driveFileId" :href="`https://drive.google.com/open?id=${upload.driveFileId}`"
             target="_blank" rel="noopener noreferrer" class="ops-link">云盘文件</a>
          <UiButton v-else-if="upload.state === 'failed' && upload.folderId === data.folderId" variant="outline"
                    type="button" :disabled="busy" @click="retry(upload.caseId)">
            <RefreshCw aria-hidden="true" /> 重试
          </UiButton>
        </div>
      </li>
    </ul>
    <p v-else class="py-6 text-center text-muted-foreground">暂无同步任务</p>
  </section>

  <AdminDrawer :open="!!confirming" :title="confirming === 'disconnect' ? '断开 Google 云盘连接' : '重新授权 Google 云盘'"
               :width="490" @update:open="!$event && !busy && (confirming = undefined)">
    <p>{{ confirming === 'disconnect' ? '断开后，新的成图将停止同步，已上传的文件将保留在云盘中。' : '即将前往 Google 授权页面，请先保存当前的配置修改。' }}</p>
    <template #footer>
      <UiButton type="button" variant="outline" :disabled="busy" @click="confirming = undefined">取消</UiButton>
      <UiButton v-if="confirming === 'disconnect'" type="button" variant="destructive" :disabled="busy" @click="disconnect">断开连接</UiButton>
      <UiButton v-else type="button" :disabled="busy" @click="authorize">重新授权</UiButton>
    </template>
  </AdminDrawer>

  <UiDialog v-model:open="pickerOpen" title="选择壁纸同步文件夹"
            panel-class="max-w-[960px]" :close-on-outside="false">
    <div class="mb-5 mt-3 overflow-hidden rounded-lg border border-border">
      <div v-if="problem" class="space-y-3 p-4">
        <p class="admin-error" role="alert">{{ problem }}</p>
        <UiButton size="sm" variant="outline" type="button" @click="openPicker">重试</UiButton>
      </div>
      <div v-else class="relative">
        <iframe ref="pickerHost" :src="pickerFramePage" title="Google 云盘文件夹列表"
                class="block h-[clamp(350px,62dvh,620px)] w-full border-0" @load="loadPickerDocument" />
        <AdminLoading v-if="busy" class="absolute inset-0 bg-card" variant="list" :rows="5" label="正在加载云盘文件夹" />
      </div>
    </div>
  </UiDialog>
</template>

<style scoped>
.folder-icon {
  display: grid;
  place-items: center;
  flex: none;
  width: 3.4em;
  height: 3.4em;
  border-radius: 12px;
  color: var(--primary);
  background: color-mix(in srgb, currentColor 10%, transparent);
}
.drive-upload {
  display: grid;
  grid-template-columns: minmax(0, 1fr) minmax(max-content, 18%) minmax(max-content, 12%);
  align-items: center;
  gap: 1em;
  min-height: var(--admin-row-height);
  padding-block: .7em;
}
@media (max-width: 680px) {
  .drive-upload { grid-template-columns: 1fr auto; }
  .drive-upload > :first-child { grid-column: 1 / -1; }
}
</style>

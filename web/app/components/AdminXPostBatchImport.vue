<script setup lang="ts">
import { FileJson, Link2, LoaderCircle, Pause } from '@lucide/vue'
import { useEventListener } from '@vueuse/core'
import { onBeforeRouteLeave } from 'vue-router'

interface ImportItem {
  url: string
  state: 'pending' | 'running' | 'published' | 'failed' | 'invalid'
  error?: string
  result?: { id: number; title: string; promptOnly: boolean }
}

const open = defineModel<boolean>('open', { required: true })
const emit = defineEmits<{ published: [] }>()
const { loadDefaults, publish } = useAdminXPostImport()
const formId = useId()
const input = ref('')
const files = shallowRef<File[]>([])
const items = ref<ImportItem[]>([])
const duplicates = ref(0)
const errorMessage = ref('')
const reading = ref(false)
const running = ref(false)
const paused = ref(false)
const runTotal = ref(0)
const runProcessed = ref(0)
const progressPanel = ref<HTMLElement>()
const resultHeading = ref<HTMLElement>()
const published = computed(() => items.value.filter(item => item.state === 'published').length)
const failed = computed(() => items.value.filter(item => item.state === 'failed' || item.state === 'invalid').length)
const pending = computed(() => items.value.filter(item => item.state === 'pending').length)
const hasRemaining = computed(() => items.value.some(item => item.state === 'pending' || item.state === 'failed'))
const resultStatus = computed(() => errorMessage.value ? '导入未完成'
  : pending.value ? (paused.value ? '导入已暂停' : '导入未完成') : '本批处理完成')
const itemStatus: Record<ImportItem['state'], string> = {
  pending: '待处理', running: '抓取中…', published: '已上架', failed: '失败', invalid: '失败',
}
const hosts = new Set(['x.com', 'www.x.com', 'twitter.com', 'www.twitter.com', 'mobile.twitter.com'])
const template = 'data:application/json;charset=utf-8,' + encodeURIComponent(JSON.stringify({
  urls: ['https://x.com/example/status/1234567890123456789'],
}, null, 2))

onBeforeUnmount(() => { paused.value = true })
onBeforeRouteLeave(() => !running.value)
watch(running, value => (value ? progressPanel.value : resultHeading.value)?.focus(), { flush: 'post' })

if (import.meta.client) {
  const activeWindow = computed(() => running.value ? window : undefined)
  useEventListener(activeWindow, 'beforeunload', event => {
    event.preventDefault()
    event.returnValue = true
  })
  useEventListener(activeWindow, 'keydown', event => {
    if (event instanceof KeyboardEvent && (event.ctrlKey || event.metaKey) && event.key.toLowerCase() === 'k') {
      event.preventDefault()
    }
  }, { capture: true })
}

function close(value: boolean) {
  if (!running.value) open.value = value
}

function parseInput(text: string): string[] {
  const value = text.trim()
  if (!value.startsWith('{') && !value.startsWith('[')) return value.split(/\r?\n/)

  let document: unknown
  try {
    document = JSON.parse(value)
  } catch {
    throw new Error('JSON 格式有误，请检查引号、逗号和括号。')
  }
  if (!document || typeof document !== 'object' || !('urls' in document)
      || !Array.isArray(document.urls) || !document.urls.every(url => typeof url === 'string')) {
    throw new Error('JSON 需要包含 urls 数组，数组中每项为一个 X 帖子链接。')
  }
  return document.urls
}

function postId(value: string) {
  if (value.length > 2048 || !URL.canParse(value)) return
  const url = new URL(value)
  if (!hosts.has(url.hostname) || !['https:', 'http:'].includes(url.protocol) || url.username || url.password || url.port) return
  return /^\/(?:[a-z0-9_]{1,15}\/status|i\/web\/status)\/([0-9]{1,20})(?:\/photo\/[1-4])?\/?$/i.exec(url.pathname)?.[1]
}

async function loadFile(selected: File[]) {
  const file = selected[0]
  if (!file || reading.value || running.value) return
  reading.value = true
  errorMessage.value = ''
  try {
    const text = await file.text()
    parseInput(text)
    files.value = [file]
    input.value = text
  } catch (error) {
    errorMessage.value = error instanceof Error ? error.message : '无法读取 JSON 文件。'
  } finally {
    reading.value = false
  }
}

function editLinks() {
  items.value = []
  duplicates.value = 0
  errorMessage.value = ''
}

async function start() {
  if (running.value || reading.value) return
  errorMessage.value = ''
  try {
    const urls = parseInput(input.value).map(line => line.trim()).filter(Boolean)
    if (!urls.length) throw new Error('请至少提供一个帖子链接。')
    const seen = new Set<string>()
    duplicates.value = 0
    items.value = urls.flatMap((url): ImportItem[] => {
      const id = postId(url)
      if (!id) return [{ url, state: 'invalid', error: '请输入 X 或 Twitter 的帖子链接。' }]
      if (seen.has(id)) {
        duplicates.value++
        return []
      }
      seen.add(id)
      return [{ url, state: 'pending' }]
    })
  } catch (error) {
    errorMessage.value = error instanceof Error ? error.message : '无法读取帖子链接。'
    return
  }
  await run()
}

async function run() {
  if (running.value) return
  const queue = items.value.filter(item => item.state === 'pending' || item.state === 'failed')
  if (!queue.length) return
  runTotal.value = queue.length
  runProcessed.value = 0
  running.value = true
  paused.value = false
  errorMessage.value = ''
  let changed = false
  try {
    const defaults = await loadDefaults()
    for (const item of queue) {
      if (paused.value) break
      item.state = 'running'
      item.error = undefined
      try {
        item.result = await publish(item.url, Promise.resolve(defaults))
        item.state = 'published'
        changed = true
      } catch (error) {
        item.state = 'failed'
        item.error = xPostImportError(error)
        const status = adminRequestStatus(error)
        if (status === 429 || status === 401 || status === 403) {
          errorMessage.value = item.error
          break
        }
      } finally {
        runProcessed.value++
      }
    }
  } catch (error) {
    errorMessage.value = xPostImportError(error)
  } finally {
    running.value = false
    if (changed) emit('published')
  }
}
</script>

<template>
  <UiDialog :open="open" title="批量导入 X 帖子"
            :panel-class="running ? 'min-h-[min(300px,90dvh)] max-w-[760px]' : 'max-w-[760px]'"
            :close-on-outside="false" :close-on-esc="!running" :show-close="!running" @update:open="close">
    <template #decoration>
      <div v-if="running" class="absolute inset-0 z-20 flex justify-center overflow-y-auto bg-card/90 p-4">
        <div ref="progressPanel" tabindex="-1" class="my-auto w-full max-w-sm space-y-3 rounded-xl border border-border bg-card p-5 shadow-lg outline-none">
          <p class="flex items-center gap-2 text-sm font-semibold">
            <LoaderCircle class="size-4 text-primary motion-safe:animate-spin" aria-hidden="true" />
            正在导入 X 帖子
          </p>
          <div class="space-y-2">
            <p class="text-xs tabular-nums text-muted-foreground" role="status">本轮已处理 {{ runProcessed }} / {{ runTotal }} 条</p>
            <div class="h-2 overflow-hidden rounded-full bg-muted" role="progressbar" aria-label="X 帖子导入进度"
                 :aria-valuemin="0" :aria-valuemax="runTotal" :aria-valuenow="runProcessed">
              <div class="h-full rounded-full bg-primary motion-safe:transition-[width]"
                   :style="{ width: `${100 * runProcessed / runTotal}%` }" />
            </div>
            <p class="text-xs tabular-nums text-muted-foreground">已上架 {{ published }} 条 · 失败 {{ failed }} 条</p>
          </div>
          <div class="flex flex-wrap items-center justify-between gap-2">
            <p class="text-xs text-muted-foreground">请保持此页面打开。</p>
            <UiButton type="button" variant="outline" size="sm" :disabled="paused" @click="paused = true">
              <Pause aria-hidden="true" /> {{ paused ? '当前条目完成后暂停' : '暂停' }}
            </UiButton>
          </div>
        </div>
      </div>
    </template>
    <form v-if="!items.length" :id="formId" class="space-y-3 pb-1" @submit.prevent="start">
      <div class="flex flex-wrap items-center justify-between gap-2">
        <ShadcnLabel :for="`${formId}-link`">帖子链接或 JSON</ShadcnLabel>
        <a :href="template" download="x-post-links.json" class="text-xs text-primary hover:underline">下载 JSON 模板</a>
      </div>
      <UiTextarea :id="`${formId}-link`" v-model="input" rows="6" placeholder="每行一个帖子链接，或粘贴含 urls 数组的 JSON"
                  :disabled="reading" required @input="files = []" />
      <InspiraFileUpload :id="`${formId}-upload`" :model-value="files" :icon="FileJson" accept=".json"
                         title="上传帖子链接 JSON" description="只需要 urls 数组"
                         :disabled="reading" @update:model-value="loadFile" @invalid="errorMessage = $event" />
      <p class="text-xs text-muted-foreground">抓取后直接上架，默认使用人像摄影分类和 ChatGPT 模型。</p>
    </form>

    <div v-else class="space-y-3 pb-1" :inert="running">
      <p v-if="!running" ref="resultHeading" tabindex="-1" class="text-sm font-semibold outline-none">{{ resultStatus }}</p>
      <p class="text-sm tabular-nums" role="status">
        已上架 {{ published }} / {{ items.length }} 条 · 失败 {{ failed }} 条
        <span v-if="duplicates"> · 重复链接 {{ duplicates }} 条</span>
      </p>
      <ul class="max-h-[48dvh] divide-y divide-border overflow-auto rounded-md border border-border px-3" aria-label="帖子导入结果">
        <li v-for="(item, index) in items" :key="index" class="flex items-start gap-2 py-2">
          <div class="min-w-0 flex-1">
            <p class="break-all text-sm">{{ item.result?.title ?? item.url }}</p>
            <p v-if="item.error" class="text-xs text-destructive">{{ item.error }}</p>
          </div>
          <UiButton v-if="item.result && !running && !pending && !errorMessage" variant="ghost" size="sm"
                    :to="`${item.result.promptOnly ? '/admin/prompts' : '/admin/cases'}/${item.result.id}`">查看</UiButton>
          <span v-else class="mt-0.5 shrink-0 text-xs text-muted-foreground">
            {{ itemStatus[item.state] }}
          </span>
        </li>
      </ul>
    </div>
    <p v-if="errorMessage && !running" class="admin-error pb-1" role="alert">{{ errorMessage }}</p>

    <template #footer>
      <template v-if="!running">
        <UiButton type="button" variant="outline" @click="close(false)">{{ items.length ? '关闭' : '取消' }}</UiButton>
        <UiButton v-if="!items.length" type="submit" :form="formId" :disabled="reading || !input.trim()">
          <Link2 aria-hidden="true" /> 抓取并上架
        </UiButton>
        <template v-else>
          <UiButton type="button" variant="outline" @click="editLinks">调整链接</UiButton>
          <UiButton v-if="hasRemaining" type="button" @click="run">继续未完成的链接</UiButton>
        </template>
      </template>
    </template>
  </UiDialog>
</template>

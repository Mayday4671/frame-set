<script setup lang="ts">
/** 在合成台编辑当前生图服务商、模型及浏览器密钥设置。 */
import {
  Check,
  ChevronDown,
  ExternalLink,
  Eye,
  EyeOff,
  KeyRound,
  LoaderCircle,
  RotateCcw,
  ShieldCheck,
  Wifi,
} from '@lucide/vue'
import { SwitchRoot, SwitchThumb, useToastManager } from 'reka-ui'
import {
  imageProviderDefault,
  imageProviderModelOptions,
  imageProviders,
  type ImageApiProfile,
  type ImageProvider,
  type ImageTransfer,
} from '#shared/utils/imageProviders'

/**
 * AI 角色合成台内嵌「API 与密钥配置」弹窗。
 * 让用户在合成台原地完成 6 家生图服务商端点、API Key、默认模型 / ComfyUI 工作流与传输代理配置及连通性测试，
 * 无需跳转离开页面打断创作流程；密钥仍仅保存在当前标签页会话内存（sessionStorage）中。
 */
const open = defineModel<boolean>('open', { default: false })
const props = defineProps<{ initialProvider?: ImageProvider }>()
const emit = defineEmits<{
  saved: [provider: ImageProvider, model: string]
}>()

type Draft = ImageApiProfile & { key: string }

const { provider, transfer, proxy, keyPersistence, profiles, profileFor, keyFor, save: storeSettings } = useImageApiConfig()
const { add: notify } = useToastManager()
const providers = Object.keys(imageProviders) as ImageProvider[]

const formId = useId()
const endpointInputId = useId()
const keyInputId = useId()
const workflowInputId = useId()
const proxySwitchId = useId()

const active = ref<ImageProvider>(props.initialProvider ?? 'gemini')
const draft = ref<Draft>({ ...imageProviderDefault('gemini'), key: '' })
const drafts: Partial<Record<ImageProvider, Draft>> = {}
const imageTransfer = ref<ImageTransfer>('url')
const serverProxy = ref(false)
const showKey = ref(false)
const showAdvanced = ref(false)
const testing = ref(false)
const testedComfy = ref(false)
let request: AbortController | undefined

const details = computed(() => imageProviders[active.value])
const modelOptions = computed(() => imageProviderModelOptions(active.value))
const modelChoice = computed(() => modelOptions.value.find(option => option.value === draft.value.model.trim())?.value ?? '')
const advancedSummary = computed(() => `${imageTransfer.value === 'file' ? '上传图片内容' : '图片链接'} · ${serverProxy.value ? '服务端代理' : '浏览器直连'}`)

/** 切换当前编辑的生图服务商并加载已保存配置或弹窗内未提交草稿 */
function setProvider(next: ImageProvider) {
  const saved = profileFor(next)
  draft.value = drafts[next] ?? { ...saved, key: keyFor(next, saved.endpoint) }
  drafts[next] = draft.value
  active.value = next
  showKey.value = false
}

/** 获取指定服务商卡片的状态展示文案及就绪标记 */
function providerStatus(type: ImageProvider) {
  if (type === 'comfy' && testedComfy.value) return { label: '已连接', ready: true }
  if (!profiles.value[type]) return { label: '未配置', ready: false }
  if (type === 'comfy') return { label: profiles.value[type]?.workflow ? '工作流已载入' : '已保存', ready: Boolean(profiles.value[type]?.workflow) }
  if (keyFor(type, profiles.value[type]?.endpoint ?? '')) return { label: '密钥已就绪', ready: true }
  return { label: '未填密钥', ready: false }
}

/** 弹窗打开时同步最新已存配置并按需聚焦密钥输入框；关闭时中止未完成的探活请求 */
watch(open, async (isOpen) => {
  if (isOpen) {
    for (const key of Object.keys(drafts) as ImageProvider[]) delete drafts[key]
    imageTransfer.value = transfer.value
    serverProxy.value = proxy.value
    setProvider(props.initialProvider ?? provider.value)
    if (import.meta.client && active.value !== 'comfy' && !draft.value.key.trim()) {
      await nextTick()
      document.getElementById(keyInputId)?.focus({ preventScroll: true })
    }
  } else {
    request?.abort()
    request = undefined
    testing.value = false
    showKey.value = false
  }
})

onBeforeUnmount(() => request?.abort())

/** 响应安全面板「一键清除全部密钥」事件，同步清空表单草稿中的密钥输入 */
function handleKeysCleared() {
  draft.value.key = ''
  for (const item of Object.values(drafts)) {
    if (item) item.key = ''
  }
}

/** 将当前服务商表单恢复为默认端点和预设模型并清空密钥 */
function reset() {
  drafts[active.value] = { ...imageProviderDefault(active.value), key: '' }
  setProvider(active.value)
  if (active.value === 'comfy') testedComfy.value = false
}

/** 更新接口地址；当规范化后的端点变化时自动清空旧密钥以防错发到其他主机 */
function updateEndpoint(value: string) {
  if (normalizeImageApiEndpoint(value) !== normalizeImageApiEndpoint(draft.value.endpoint)) draft.value.key = ''
  draft.value.endpoint = value
  if (active.value === 'comfy') testedComfy.value = false
}

/** 校验并规范化当前输入的接口地址，无效时弹出错误提示 */
function resolveEndpoint() {
  const address = normalizeImageApiEndpoint(draft.value.endpoint)
  if (!address) notify({ status: 'error', title: '请输入 HTTPS 接口地址或本机 HTTP 地址（无需查询参数）' })
  return address
}

/** 校验表单并保存当前服务商配置、密钥及传输策略，同时通知合成台同步切换 */
function save() {
  const endpoint = resolveEndpoint()
  if (!endpoint) return
  const model = active.value === 'comfy' ? draft.value.model.trim() : modelChoice.value
  if (active.value !== 'comfy' && !model) {
    notify({ status: 'error', title: '请选择预设模型' })
    return
  }
  if (active.value === 'comfy' && !draft.value.workflow) {
    notify({ status: 'error', title: '请导入 ComfyUI API 格式工作流' })
    return
  }
  draft.value.endpoint = endpoint
  draft.value.model = model
  storeSettings(active.value, { endpoint, model, workflow: draft.value.workflow }, draft.value.key.trim(), imageTransfer.value, serverProxy.value, keyPersistence.value)
  notify({ status: 'success', title: `${details.value.label} 配置已保存` })
  emit('saved', active.value, model)
  open.value = false
}

/** 读取并校验用户导入的 ComfyUI API 格式工作流 JSON（限 256 KB） */
async function loadWorkflow(event: Event) {
  const input = event.target as HTMLInputElement
  const file = input.files?.[0]
  if (!file) return
  try {
    if (file.size > 256 * 1024) throw new Error('工作流大小需小于 256 KB。')
    const workflow = await file.text()
    parseComfyWorkflow(workflow)
    draft.value.workflow = workflow
    notify({ status: 'success', title: '工作流已载入，可点击保存使用' })
  } catch (error) {
    notify({ status: 'error', title: error instanceof Error ? error.message : '读取工作流失败' })
  } finally {
    input.value = ''
  }
}

/** 按服务商类型请求轻量的探活/模型列表接口以验证连通性与鉴权状态 */
async function testConnection() {
  if (testing.value) return
  const endpoint = resolveEndpoint()
  if (!endpoint) return
  const controller = new AbortController()
  const signal = AbortSignal.any([controller.signal, AbortSignal.timeout(10_000)])
  request = controller
  testing.value = true
  const model = encodeURIComponent(draft.value.model.trim())
  const type = active.value
  try {
    const config = {
      provider: type,
      key: draft.value.key.trim(),
      proxy: serverProxy.value,
      signal,
    }
    const address = type === 'comfy' ? endpoint + '/system_stats'
      : type === 'pixai' ? endpoint + '/generation-model/' + model + '/size-config'
        : type === 'qwen' ? endpoint.replace(/\/api\/v1$/, '/compatible-mode/v1') + '/models'
          : endpoint + '/models'
    const result = await requestImageApi<{ data?: unknown[]; models?: unknown[]; system?: object }>(config, address)
    if (type === 'comfy') {
      if (!result.system) throw new Error('接口未返回 ComfyUI 系统信息。')
      testedComfy.value = true
    } else if (type !== 'pixai' && !Array.isArray(result.data) && !Array.isArray(result.models)) {
      throw new Error('接口没有返回模型列表。')
    }
    notify({ status: 'success', title: type === 'pixai' ? '模型可访问，密钥将在生成时验证' : '接口连接成功' })
  } catch (error) {
    if (!controller.signal.aborted) {
      const message = signal.aborted
        ? '连接测试超时，请检查接口地址与网络'
        : error instanceof TypeError
          ? '连接失败，请检查地址和服务商的跨域设置'
          : error instanceof Error ? error.message : '连接失败'
      notify({ status: 'error', title: message })
    }
  } finally {
    if (request === controller) {
      request = undefined
      testing.value = false
    }
  }
}
</script>

<template>
  <UiDialog v-model:open="open" title="生图 API 与密钥配置"
            description="在此直接配置生图服务商接口地址、API Key 与默认模型，保存后即可在合成台立即使用"
            wide panel-class="studio-api-dialog">
    <template #decoration>
      <InspiraBorderBeam :size="240" :duration="14" :border-width="1.5"
                         color-from="#5551b7" color-to="#a855f7" class="opacity-65" />
    </template>

    <div class="studio-api-shell">
      <!-- 顶部固定标题区 -->
      <header class="studio-api-header">
        <div class="pr-10">
          <div class="flex items-center gap-2">
            <span class="grid size-7 place-items-center rounded-lg bg-accent text-primary">
              <KeyRound class="size-4" aria-hidden="true" />
            </span>
            <h2 class="text-base font-semibold tracking-tight text-foreground sm:text-lg">生图 API 与密钥配置</h2>
          </div>
          <p class="mt-1 flex items-center gap-1.5 text-xs text-muted-foreground">
            <ShieldCheck class="size-3.5 shrink-0 text-emerald-600 dark:text-emerald-400" aria-hidden="true" />
            <span>{{ keyPersistence === 'memory'
              ? '当前为纯内存高敏模式：密钥不落盘、不入库，刷新页面立即销毁。'
              : '密钥绝不入库、默认浏览器直连官方，关闭标签页自动清除，保存后立即可生成。' }}</span>
          </p>
        </div>
      </header>

      <!-- 中部独立滚动配置区 -->
      <div class="studio-api-body">
        <!-- 6 家服务商快速切换网格 -->
        <div class="grid grid-cols-2 gap-2 sm:grid-cols-3" role="group" aria-label="选择生图服务商">
          <button v-for="type in providers" :key="type" type="button"
                  class="studio-api-provider-card"
                  :data-active="active === type"
                  :aria-pressed="active === type"
                  :disabled="testing"
                  @click="setProvider(type)">
            <InspiraGlowBorder class="studio-api-provider-glow" :border-radius="10" :border-width="1.5" :duration="3.2" randomize />
            <span class="truncate text-xs font-semibold text-foreground sm:text-[13px]">{{ imageProviders[type].label }}</span>
            <span class="studio-api-provider-status" :data-ready="providerStatus(type).ready">
              <span class="studio-api-status-dot" :data-ready="providerStatus(type).ready" aria-hidden="true" />
              {{ providerStatus(type).label }}
            </span>
          </button>
        </div>

        <!-- 服务商连接表单 -->
        <form :id="formId" class="grid gap-3.5" autocomplete="off" @submit.prevent="save">
          <div class="rounded-xl border border-border bg-card p-4">
            <div class="mb-3 flex flex-wrap items-center justify-between gap-2">
              <h3 class="text-sm font-semibold text-foreground">{{ details.label }} 连接设置</h3>
              <div class="flex items-center gap-1">
                <UiButton :to="details.docs" external target="_blank" rel="noopener noreferrer" variant="ghost" size="sm"
                          class="h-7 gap-1 px-2 text-xs text-muted-foreground hover:text-foreground">
                  <ExternalLink class="size-3.5" aria-hidden="true" /> 官方文档
                </UiButton>
                <UiButton type="button" variant="ghost" size="sm" class="h-7 gap-1 px-2 text-xs text-muted-foreground hover:text-foreground"
                          :disabled="testing" @click="reset">
                  <RotateCcw class="size-3.5" aria-hidden="true" /> 重置默认
                </UiButton>
              </div>
            </div>

            <fieldset :disabled="testing" class="grid min-w-0 items-start gap-3.5 sm:grid-cols-2">
              <div v-if="active !== 'comfy'" class="grid min-w-0 gap-1.5 sm:col-span-2">
                <ShadcnLabel :for="keyInputId" class="text-xs font-medium">API Key</ShadcnLabel>
                <div class="relative">
                  <UiInput :id="keyInputId" v-model="draft.key" :type="showKey ? 'text' : 'password'" class="pr-10"
                           maxlength="4096" autocomplete="off" placeholder="粘贴该服务商的 API Key" />
                  <UiButton type="button" variant="ghost" size="icon" class="absolute right-1 top-1 size-7 [&_svg]:size-3.5"
                            :aria-label="showKey ? '隐藏密钥' : '显示密钥'" @click="showKey = !showKey">
                    <EyeOff v-if="showKey" aria-hidden="true" /><Eye v-else aria-hidden="true" />
                  </UiButton>
                </div>
              </div>

              <div class="grid min-w-0 gap-1.5">
                <ShadcnLabel :for="endpointInputId" class="text-xs font-medium">接口地址</ShadcnLabel>
                <UiInput :id="endpointInputId" :model-value="draft.endpoint" type="url" required maxlength="2048"
                         :placeholder="details.endpoint" spellcheck="false" @update:model-value="updateEndpoint" />
                <p v-if="active === 'qwen'" class="text-[11px] text-muted-foreground">按百炼控制台填写 DashScope 地址，以 /api/v1 结尾。</p>
              </div>

              <div v-if="active !== 'comfy'" class="grid min-w-0 gap-1.5">
                <ShadcnLabel class="text-xs font-medium">默认模型 ID</ShadcnLabel>
                <UiSelect :model-value="modelChoice" :options="modelOptions" label="默认模型 ID" placeholder="选择预设模型"
                          appearance="filter" portal-to=".studio-api-dialog" class="w-full" @update:model-value="draft.model = $event" />
                <p v-if="!modelChoice" class="text-[11px] text-amber-600 dark:text-amber-400">请选择一个预设模型后保存。</p>
              </div>

              <div v-else class="grid min-w-0 gap-1.5">
                <ShadcnLabel :for="workflowInputId" class="text-xs font-medium">工作流 JSON</ShadcnLabel>
                <input :id="workflowInputId" type="file" accept=".json,application/json"
                       class="w-full min-w-0 rounded-md border border-input bg-background p-1 text-xs file:mr-2 file:rounded-sm file:border-0 file:bg-muted file:px-2 file:py-1"
                       @change="loadWorkflow">
                <p class="text-[11px] text-muted-foreground">{{ draft.workflow ? '已载入 API 格式工作流' : '选择 ComfyUI 导出的 API 格式工作流' }}</p>
                <p v-pre class="text-[11px] text-muted-foreground">提示词用 {{prompt}}，参考图用 {{pose_image}}、{{costume_image}}、{{portrait_image}}，尺寸可用 {{width}} 和 {{height}}。</p>
              </div>
            </fieldset>
          </div>

          <!-- 密钥安全承诺 + 暂存策略切换 + 一键清除全部密钥 -->
          <ApiKeySecurityNotice :proxy-enabled="serverProxy" compact @cleared="handleKeysCleared" />

          <!-- 可折叠高级传输选项，保持弹窗主视觉聚焦 -->
          <div class="overflow-hidden rounded-xl border border-border bg-card">
            <button type="button" class="flex w-full items-center justify-between gap-2 px-4 py-2.5 text-left transition-colors hover:bg-muted/50"
                    :aria-expanded="showAdvanced" @click="showAdvanced = !showAdvanced">
              <div class="flex min-w-0 items-center gap-2">
                <span class="text-xs font-semibold text-foreground">高级传输选项</span>
                <span class="truncate text-[11px] text-muted-foreground">{{ advancedSummary }}</span>
              </div>
              <ChevronDown class="size-4 shrink-0 text-muted-foreground transition-transform duration-200"
                           :class="{ 'rotate-180': showAdvanced }" aria-hidden="true" />
            </button>

            <fieldset v-if="showAdvanced" :disabled="testing" class="grid min-w-0 gap-3.5 border-t border-border p-4 sm:grid-cols-2">
              <div class="grid min-w-0 gap-1.5">
                <ShadcnLabel class="text-xs font-medium">参考图传参方式</ShadcnLabel>
                <UiSelect :model-value="imageTransfer" class="w-full" label="参考图传参方式" appearance="filter"
                          portal-to=".studio-api-dialog"
                          :options="[{ value: 'url', label: '图片链接' }, { value: 'file', label: '上传图片内容' }]"
                          @update:model-value="imageTransfer = $event === 'file' ? 'file' : 'url'" />
                <p class="text-[11px] text-muted-foreground">Gemini、PixAI 和 ComfyUI 使用图片内容。</p>
              </div>
              <div class="grid min-w-0 gap-1.5">
                <ShadcnLabel :for="proxySwitchId" class="text-xs font-medium">服务端 CORS 代理</ShadcnLabel>
                <label class="flex min-h-9 items-center justify-between gap-2 rounded-md bg-muted px-3 text-xs">
                  <span>{{ serverProxy ? '已开启代理转发' : '浏览器直连' }}</span>
                  <SwitchRoot :id="proxySwitchId" v-model="serverProxy" aria-label="服务端 CORS 代理"
                              class="relative inline-flex h-5 w-9 shrink-0 items-center rounded-full bg-muted-foreground/40 outline-none transition-colors data-[state=checked]:bg-primary focus-visible:ring-2 focus-visible:ring-ring">
                    <SwitchThumb class="pointer-events-none ml-0.5 block size-4 rounded-full bg-card shadow-sm transition-transform data-[state=checked]:translate-x-4" />
                  </SwitchRoot>
                </label>
                <p class="text-[11px] text-muted-foreground">代理支持官方云服务地址；自定义网关与本地 ComfyUI 使用直连。</p>
              </div>
            </fieldset>
          </div>
        </form>
      </div>

      <!-- 底部固定操作栏 -->
      <footer class="studio-api-footer">
        <UiButton :to="{ path: '/api-settings', query: { provider: active } }" variant="ghost" size="sm"
                  class="h-8 gap-1 px-2 text-xs text-muted-foreground" @click="open = false">
          <ExternalLink class="size-3.5" aria-hidden="true" />
          <span class="hidden sm:inline">打开完整配置页</span>
          <span class="sm:hidden">完整页</span>
        </UiButton>

        <div class="flex shrink-0 items-center gap-2">
          <UiButton type="button" variant="outline" size="sm" class="h-8 gap-1.5 px-3 text-xs"
                    :disabled="testing || !draft.endpoint.trim() || (active === 'pixai' && !modelChoice)"
                    @click="testConnection">
            <LoaderCircle v-if="testing" class="size-3.5 animate-spin" aria-hidden="true" />
            <Wifi v-else class="size-3.5" aria-hidden="true" />
            {{ testing ? '测试中…' : '测试连接' }}
          </UiButton>
          <UiButton type="submit" :form="formId" size="sm" class="h-8 gap-1.5 px-4 text-xs font-semibold"
                    :disabled="testing || (active !== 'comfy' && !modelChoice)">
            <Check class="size-3.5" aria-hidden="true" /> 保存并使用
          </UiButton>
        </div>
      </footer>
    </div>
  </UiDialog>
</template>

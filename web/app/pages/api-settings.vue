<script setup lang="ts">
import { Check, ExternalLink, Eye, EyeOff, RotateCcw } from '@lucide/vue'
import { SwitchRoot, SwitchThumb, useToastManager } from 'reka-ui'
import { imageProviderDefault, imageProviderModelOptions, imageProviders, isImageProvider, type ImageApiProfile, type ImageProvider, type ImageTransfer } from '#shared/utils/imageProviders'

/**
 * 前台 AI 生图 API 接口配置页面（/api-settings）。
 * 支持 6 家生图服务商端点/模型/ComfyUI 工作流配置、参考图传输方式与服务端代理开关及实时连通性测试；
 * API 密钥仅保存在当前标签页会话内存中，不写入 localStorage。
 */
useSeoMeta({ title: 'API 接口配置' })
const route = useRoute()
const { provider, transfer, proxy, keyPersistence, profiles, profileFor, keyFor, save: storeSettings } = useImageApiConfig()
const providers = Object.keys(imageProviders) as ImageProvider[]
type Draft = ImageApiProfile & { key: string }
const active = ref<ImageProvider>('gemini')
const draft = ref<Draft>({ ...imageProviderDefault('gemini'), key: '' })
const drafts: Partial<Record<ImageProvider, Draft>> = {}
const imageTransfer = ref<ImageTransfer>('url')
const serverProxy = ref(false)
const showKey = ref(false)
const testing = ref(false)
const testedComfy = ref(false)
let request: AbortController | undefined
const { add: notify } = useToastManager()
const details = computed(() => imageProviders[active.value])
const modelOptions = computed(() => imageProviderModelOptions(active.value))
const modelChoice = computed(() => modelOptions.value.find(option => option.value === draft.value.model.trim())?.value ?? '')

/** 切换当前编辑的生图服务商并加载对应的已保存配置或临时草稿 */
function setProvider(next: ImageProvider) {
  const saved = profileFor(next)
  draft.value = drafts[next] ?? { ...saved, key: keyFor(next, saved.endpoint) }
  drafts[next] = draft.value
  active.value = next
  showKey.value = false
}

onMounted(() => {
  imageTransfer.value = transfer.value
  serverProxy.value = proxy.value
  const requested = route.query.provider
  setProvider(typeof requested === 'string' && isImageProvider(requested) ? requested : provider.value)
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

/** 校验表单并保存当前服务商配置、密钥及传输策略 */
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
  notify({ status: 'success', title: '接口配置已保存' })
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
    notify({ status: 'success', title: '工作流已载入，可保存配置' })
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
    const config = { provider: type, key: draft.value.key.trim(), proxy: serverProxy.value, signal }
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
  <section class="api-settings-page grid min-w-0 grid-rows-[auto_1fr] gap-4 sm:gap-5">
    <h1 class="sr-only">API 接口配置</h1>
    <div class="grid grid-cols-2 gap-2 sm:grid-cols-3 xl:grid-cols-6" role="group" aria-label="选择服务商">
      <UiCard v-for="type in providers" :key="type" as="div" class="flex">
        <UiButton type="button" variant="ghost" :aria-pressed="active === type"
                  class="h-auto min-h-16 w-full min-w-0 flex-col items-start justify-center gap-1 whitespace-normal rounded-[inherit] px-3 py-2 text-left focus-visible:ring-inset aria-pressed:bg-accent aria-pressed:text-primary"
                  :disabled="testing" @click="setProvider(type)">
          <span class="font-semibold leading-tight">{{ imageProviders[type].label }}</span>
          <span class="text-xs font-normal text-muted-foreground">
            {{ type === 'comfy' && testedComfy ? '已连接' : !profiles[type] ? '未配置' : keyFor(type, profiles[type]?.endpoint ?? '') ? '密钥已就绪' : '已保存' }}
          </span>
        </UiButton>
      </UiCard>
    </div>

    <form class="flex min-w-0 flex-col gap-4 sm:gap-5" autocomplete="off" @submit.prevent="save">
      <UiCard class="grid gap-4 p-4 sm:p-5">
        <div class="flex flex-wrap items-center justify-between gap-2">
          <h2 class="font-semibold">{{ details.label }}连接配置</h2>
          <div class="flex gap-1">
            <UiButton :to="details.docs" external target="_blank" rel="noopener noreferrer" variant="ghost" size="sm"><ExternalLink aria-hidden="true" /> 文档</UiButton>
            <UiButton type="button" variant="ghost" size="sm" :disabled="testing" @click="reset"><RotateCcw aria-hidden="true" /> 重置</UiButton>
          </div>
        </div>
        <fieldset :disabled="testing" class="grid min-w-0 items-start gap-4 md:grid-cols-2">
          <div class="grid min-w-0 gap-1.5">
            <ShadcnLabel for="api-endpoint">接口地址</ShadcnLabel>
            <UiInput id="api-endpoint" :model-value="draft.endpoint" type="url" required maxlength="2048"
                     :placeholder="details.endpoint" spellcheck="false" @update:model-value="updateEndpoint" />
            <p v-if="active === 'qwen'" class="text-xs text-muted-foreground">按百炼控制台填写业务空间的 DashScope 地址，以 /api/v1 结尾。</p>
          </div>
          <div v-if="active !== 'comfy'" class="grid min-w-0 gap-1.5">
            <ShadcnLabel for="api-key">API Key</ShadcnLabel>
            <div class="relative">
              <UiInput id="api-key" v-model="draft.key" :type="showKey ? 'text' : 'password'" class="pr-10"
                       maxlength="4096" autocomplete="off" placeholder="输入服务商密钥" />
              <UiButton type="button" variant="ghost" size="icon" class="absolute right-1 top-1 size-8"
                        :aria-label="showKey ? '隐藏密钥' : '显示密钥'" @click="showKey = !showKey">
                <EyeOff v-if="showKey" aria-hidden="true" /><Eye v-else aria-hidden="true" />
              </UiButton>
            </div>
            <p class="text-xs text-muted-foreground">
              {{ keyPersistence === 'memory'
                ? '纯内存高敏模式：密钥不写入任何浏览器存储，刷新或关页即销毁。'
                : '本标签页会话模式：密钥不入库、不写 localStorage，关闭标签页自动销毁。' }}
            </p>
          </div>
          <div v-if="active !== 'comfy'" class="grid min-w-0 gap-1.5">
            <ShadcnLabel>默认模型 ID</ShadcnLabel>
            <UiSelect :model-value="modelChoice" :options="modelOptions" label="默认模型 ID" placeholder="选择预设模型"
                      appearance="filter" class="w-full" @update:model-value="draft.model = $event" />
            <p v-if="!modelChoice" class="text-xs text-muted-foreground">请选择一个预设模型后保存。</p>
          </div>
          <div v-else class="grid min-w-0 gap-1.5">
            <ShadcnLabel for="comfy-workflow">工作流 JSON</ShadcnLabel>
            <input id="comfy-workflow" type="file" accept=".json,application/json"
                   class="w-full min-w-0 rounded-md border border-input bg-background p-1 text-sm file:mr-2 file:rounded-sm file:border-0 file:bg-muted file:px-2 file:py-1"
                   @change="loadWorkflow">
            <p class="text-xs text-muted-foreground">{{ draft.workflow ? '已载入 API 格式工作流' : '选择 ComfyUI 导出的 API 格式工作流' }}</p>
            <p v-pre class="text-xs text-muted-foreground">提示词用 {{prompt}}，参考图用 {{pose_image}}、{{costume_image}}、{{portrait_image}}，尺寸可用 {{width}} 和 {{height}}。</p>
          </div>
        </fieldset>
      </UiCard>

      <ApiKeySecurityNotice :proxy-enabled="serverProxy" @cleared="handleKeysCleared" />

      <UiCard class="grid gap-4 p-4 sm:p-5">
        <h2 class="font-semibold">全局请求选项</h2>
        <fieldset :disabled="testing" class="grid min-w-0 gap-4 md:grid-cols-2">
          <div class="grid min-w-0 gap-1.5">
            <ShadcnLabel>参考图传参方式</ShadcnLabel>
            <UiSelect :model-value="imageTransfer" class="w-full" label="参考图传参方式" appearance="filter"
                      :options="[{ value: 'url', label: '图片链接' }, { value: 'file', label: '上传图片内容' }]"
                      @update:model-value="imageTransfer = $event === 'file' ? 'file' : 'url'" />
            <p class="text-xs text-muted-foreground">Gemini、PixAI 和 ComfyUI 使用图片内容。</p>
          </div>
          <div class="grid min-w-0 gap-1.5">
            <ShadcnLabel for="api-proxy">服务端 CORS 代理</ShadcnLabel>
            <label class="flex min-h-9 items-center justify-between gap-2 rounded-md bg-muted px-3 text-sm">
              {{ serverProxy ? '已开启' : '浏览器直连' }}
              <SwitchRoot id="api-proxy" v-model="serverProxy" aria-label="服务端 CORS 代理"
                          class="relative inline-flex h-5 w-9 shrink-0 items-center rounded-full bg-muted-foreground/40 outline-none transition-colors data-[state=checked]:bg-primary focus-visible:ring-2 focus-visible:ring-ring">
                <SwitchThumb class="pointer-events-none ml-0.5 block size-4 rounded-full bg-card shadow-sm transition-transform data-[state=checked]:translate-x-4" />
              </SwitchRoot>
            </label>
            <p class="text-xs text-muted-foreground">代理支持官方云服务地址。自定义网关与本地 ComfyUI 使用浏览器直连。</p>
          </div>
        </fieldset>
      </UiCard>
      <UiCard as="footer" class="mt-auto flex flex-wrap justify-end gap-2 px-4 py-3 sm:px-5">
        <UiButton type="button" variant="outline" :disabled="testing || !draft.endpoint.trim() || (active === 'pixai' && !modelChoice)"
                  @click="testConnection">
          {{ testing ? '连接中…' : '测试连接' }}
        </UiButton>
        <UiButton type="submit" :disabled="testing || (active !== 'comfy' && !modelChoice)"><Check aria-hidden="true" /> 保存配置</UiButton>
      </UiCard>
    </form>
  </section>
</template>

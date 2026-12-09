<script setup lang="ts">
import {
  CheckCircle2,
  Eye,
  EyeOff,
  KeyRound,
  LoaderCircle,
  PlugZap,
  RotateCcw,
  Save,
  ShieldCheck,
  Sparkles,
} from '@lucide/vue'
import { SwitchRoot, SwitchThumb, useToastManager } from 'reka-ui'
import type { SystemSettingGroup, SystemSettingItem } from '~/types/settings'

/**
 * 后台全局配置「AI 提示词优化」专属结构化配置卡片。
 * 将厂家预设、接口地址、模型名称、脱敏 API Key、总开关与「测试连接」收拢为一体式表单，
 * 避免平铺键值对导致的输入区过窄与信息噪音。
 */
const props = defineProps<{
  group: SystemSettingGroup
  values: Record<string, string>
  busy?: boolean
  saving?: boolean
}>()

const emit = defineEmits<{
  'update:value': [key: string, value: string]
  'save': [groupKey: string]
  'reset-defaults': [groupKey: string]
}>()

const KEY_ENABLED = 'ai.prompt_optimize_enabled'
const KEY_PROVIDER = 'ai.prompt_optimize_provider'
const KEY_PROTOCOL = 'ai.prompt_optimize_protocol'
const KEY_ENDPOINT = 'ai.prompt_optimize_endpoint'
const KEY_MODEL = 'ai.prompt_optimize_model'
const KEY_API_KEY = 'ai.prompt_optimize_api_key'

interface ProviderPreset {
  id: string
  label: string
  hint: string
  defaultProtocol: string
  defaultEndpoint: string
  requiresEndpoint?: boolean
  models: string[]
}

const protocolOptions = [
  { value: 'openai_chat', label: 'OpenAI Chat Completions', pathHint: '/chat/completions' },
  { value: 'openai_responses', label: 'OpenAI Responses API', pathHint: '/responses' },
  { value: 'anthropic_messages', label: 'Anthropic Messages', pathHint: '/messages' },
  { value: 'gemini_generate', label: 'Google Gemini (generateContent)', pathHint: '/models/{model}:generateContent' },
]

const providerPresets: ProviderPreset[] = [
  {
    id: 'openai',
    label: 'OpenAI',
    hint: '官方 API',
    defaultProtocol: 'openai_chat',
    defaultEndpoint: 'https://api.openai.com/v1',
    models: ['gpt-4o-mini', 'gpt-4o', 'gpt-4.1-mini'],
  },
  {
    id: 'openrouter',
    label: 'OpenRouter',
    hint: '多模型聚合',
    defaultProtocol: 'openai_chat',
    defaultEndpoint: 'https://openrouter.ai/api/v1',
    models: ['google/gemini-2.5-flash', 'openai/gpt-4o-mini', 'meta/muse-ember-1.1:free'],
  },
  {
    id: 'gemini',
    label: 'Google Gemini',
    hint: '原生多模态',
    defaultProtocol: 'gemini_generate',
    defaultEndpoint: 'https://generativelanguage.googleapis.com/v1beta',
    models: ['gemini-2.5-flash', 'gemini-2.5-pro'],
  },
  {
    id: 'qwen',
    label: '阿里云百炼',
    hint: 'Qwen 视觉',
    defaultProtocol: 'openai_chat',
    defaultEndpoint: 'https://dashscope.aliyuncs.com/compatible-mode/v1',
    models: ['qwen-vl-max', 'qwen-vl-plus', 'qwen-plus'],
  },
  {
    id: 'doubao',
    label: '火山方舟',
    hint: 'Doubao 视觉',
    defaultProtocol: 'openai_chat',
    defaultEndpoint: 'https://ark.cn-beijing.volces.com/api/v3',
    models: ['doubao-1-5-vision-pro-32k-250115', 'doubao-seed-1-6-250615'],
  },
  {
    id: 'anthropic',
    label: 'Anthropic Claude',
    hint: 'Messages API',
    defaultProtocol: 'anthropic_messages',
    defaultEndpoint: 'https://api.anthropic.com/v1',
    models: ['claude-sonnet-4-5', 'claude-3-5-haiku-latest'],
  },
  {
    id: 'custom',
    label: '自定义兼容',
    hint: '中转 / 自建网关',
    defaultProtocol: 'openai_chat',
    defaultEndpoint: '',
    requiresEndpoint: true,
    models: ['gpt-4o-mini', 'deepseek-chat'],
  },
]

const { mutate } = useAdminAuth()
const { add: notify } = useToastManager()

const itemMap = computed(() => {
  const map: Record<string, SystemSettingItem> = {}
  for (const item of props.group.items) map[item.key] = item
  return map
})

function currentValue(key: string) {
  const item = itemMap.value[key]
  return props.values[key] ?? item?.value ?? ''
}

function isDirty(item: SystemSettingItem) {
  return currentValue(item.key) !== item.value
}

const enabled = computed(() => currentValue(KEY_ENABLED) === 'true')
const providerId = computed(() => currentValue(KEY_PROVIDER) || 'openai')
const protocol = computed(() => currentValue(KEY_PROTOCOL) || 'openai_chat')
const endpoint = computed(() => currentValue(KEY_ENDPOINT))
const model = computed(() => currentValue(KEY_MODEL))
const apiKey = computed(() => currentValue(KEY_API_KEY))
const apiKeyServerValue = computed(() => itemMap.value[KEY_API_KEY]?.value ?? '')

const activeProtocol = computed(() =>
  protocolOptions.find(opt => opt.value === protocol.value) ?? protocolOptions[0]!,
)

const endpointModel = computed({
  get: () => endpoint.value,
  set: (value: string) => emit('update:value', KEY_ENDPOINT, value),
})
const modelIdModel = computed({
  get: () => model.value,
  set: (value: string) => emit('update:value', KEY_MODEL, value),
})
const apiKeyModel = computed({
  get: () => apiKey.value,
  set: (value: string) => emit('update:value', KEY_API_KEY, value),
})

const activePreset = computed(() =>
  providerPresets.find(p => p.id === providerId.value) ?? providerPresets[0]!,
)

const dirtyCount = computed(() => props.group.items.filter(isDirty).length)
const hasNonDefault = computed(() => props.group.items.some(item => currentValue(item.key) !== item.defaultValue))

const hasConfiguredKey = computed(() => Boolean(apiKey.value.trim() || (apiKeyServerValue.value && !editingSecret.value)))
const statusBadge = computed(() => {
  if (!enabled.value) return { label: '未启用', variant: 'outline' as const }
  if (!model.value.trim() || !hasConfiguredKey.value) return { label: '待完善参数', variant: 'warning' as const }
  if (activePreset.value.requiresEndpoint && !endpoint.value.trim()) return { label: '待填接口地址', variant: 'warning' as const }
  return { label: '已就绪', variant: 'secondary' as const }
})

const lastUpdated = computed(() => {
  let latest: { at: string; by: string | null } | null = null
  for (const item of props.group.items) {
    if (!item.updatedAt) continue
    if (!latest || item.updatedAt > latest.at) {
      latest = { at: item.updatedAt, by: item.updatedBy }
    }
  }
  return latest
})

const editingSecret = ref(false)
const revealSecret = ref(false)
const testing = ref(false)

const isSecretLocked = computed(() =>
  Boolean(apiKeyServerValue.value)
  && apiKey.value === apiKeyServerValue.value
  && !editingSecret.value,
)

watch(apiKeyServerValue, (next) => {
  if (apiKey.value === next) {
    editingSecret.value = false
    revealSecret.value = false
  }
})

/** 切换 AI 厂家预设：仅当模型为其他厂家的默认首选项时顺滑切换推荐模型，绝不覆盖用户手动输入 */
function selectProvider(nextId: string) {
  if (props.busy || testing.value || nextId === providerId.value) return
  const prevPreset = activePreset.value
  const nextPreset = providerPresets.find(p => p.id === nextId)
  if (!nextPreset) return

  emit('update:value', KEY_PROVIDER, nextId)
  emit('update:value', KEY_PROTOCOL, nextPreset.defaultProtocol)

  const trimmedEndpoint = endpoint.value.trim()
  if (trimmedEndpoint && prevPreset.defaultEndpoint && trimmedEndpoint === prevPreset.defaultEndpoint) {
    emit('update:value', KEY_ENDPOINT, '')
  }

  const trimmedModel = model.value.trim()
  const isKnownDefaultModel = !trimmedModel || providerPresets.some(p => p.models[0] === trimmedModel)
  if (isKnownDefaultModel && nextPreset.models[0]) {
    emit('update:value', KEY_MODEL, nextPreset.models[0])
  }
}

function beginReplaceSecret() {
  editingSecret.value = true
  revealSecret.value = false
  emit('update:value', KEY_API_KEY, '')
}

function cancelReplaceSecret() {
  editingSecret.value = false
  revealSecret.value = false
  emit('update:value', KEY_API_KEY, apiKeyServerValue.value)
}

function clearSecret() {
  editingSecret.value = true
  revealSecret.value = false
  emit('update:value', KEY_API_KEY, '')
}

/** 使用当前表单草稿（或已保存密钥）向后端发起连通性测试 */
async function testConnection() {
  if (props.busy || testing.value) return
  if (!model.value.trim()) {
    notify({ status: 'error', title: '请先填写模型名称' })
    return
  }
  if (!apiKey.value.trim() && !apiKeyServerValue.value) {
    notify({ status: 'error', title: '请先填写 API Key' })
    return
  }
  if (activePreset.value.requiresEndpoint && !endpoint.value.trim()) {
    notify({ status: 'error', title: '自定义兼容模式需填写接口地址' })
    return
  }

  testing.value = true
  try {
    const res = await mutate<{ ok: boolean; latencyMs: number; provider: string; model: string; preview: string }>(
      '/api/admin/settings/ai-prompt-optimize/test',
      'POST',
      {
        provider: providerId.value,
        protocol: protocol.value,
        endpoint: endpoint.value.trim(),
        model: model.value.trim(),
        apiKey: apiKey.value.trim(),
      },
    )
    notify({
      status: 'success',
      title: `连接成功（${res.latencyMs}ms）`,
      description: `模型 ${res.model} 响应正常${res.preview ? `：${res.preview}` : ''}`,
      duration: 5000,
    })
  } catch (err) {
    notify({
      status: 'error',
      title: '连接测试失败',
      description: adminErrorMessage(err, '无法连接到所选 AI 服务，请检查接口地址、模型名称与 API Key。'),
      duration: 6000,
    })
  } finally {
    testing.value = false
  }
}
</script>

<template>
  <UiCard class="overflow-hidden">
    <!-- 顶部标题 + 启用开关 -->
    <header class="flex flex-wrap items-center justify-between gap-4 border-b border-border px-5 py-4">
      <div class="flex min-w-0 items-start gap-3">
        <span class="mt-0.5 grid size-8 shrink-0 place-items-center rounded-lg bg-primary/10 text-primary">
          <Sparkles class="size-4" aria-hidden="true" />
        </span>
        <div class="min-w-0 space-y-1">
          <div class="flex flex-wrap items-center gap-2">
            <h2 class="text-base font-semibold tracking-tight">{{ group.label }}</h2>
            <UiBadge :variant="statusBadge.variant" class="px-2 py-0 text-[11px]">
              {{ statusBadge.label }}
            </UiBadge>
            <UiBadge v-if="dirtyCount" variant="warning" class="px-2 py-0 text-[11px]">
              未保存 {{ dirtyCount }} 项
            </UiBadge>
          </div>
          <p class="text-xs leading-relaxed text-muted-foreground">
            为前台「AI 角色合成台」提供多模态提示词一键润色能力；所有密钥仅在服务端调用，绝不暴露给浏览器。
          </p>
        </div>
      </div>

      <div class="flex shrink-0 items-center gap-3 rounded-lg border border-border bg-muted/35 px-3 py-2">
        <span class="text-xs font-medium" :class="enabled ? 'text-primary' : 'text-muted-foreground'">
          {{ enabled ? '功能已开启' : '功能已关闭' }}
        </span>
        <SwitchRoot :id="`setting-${KEY_ENABLED}`"
                    :model-value="enabled"
                    :disabled="busy || testing"
                    aria-label="启用 AI 提示词优化"
                    class="relative inline-flex h-6 w-11 shrink-0 cursor-pointer items-center rounded-full border border-transparent bg-input transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring disabled:cursor-not-allowed disabled:opacity-50 data-[state=checked]:bg-primary"
                    @update:model-value="emit('update:value', KEY_ENABLED, $event ? 'true' : 'false')">
          <SwitchThumb class="pointer-events-none block size-5 translate-x-0.5 rounded-full bg-background shadow-sm transition-transform data-[state=checked]:translate-x-5" />
        </SwitchRoot>
      </div>
    </header>

    <div class="space-y-5 p-5">
      <!-- 1. 厂家预设快选 -->
      <section class="space-y-2">
        <div class="flex items-center justify-between">
          <span class="text-xs font-medium text-foreground">AI 厂家 / 服务商</span>
          <span class="text-[11px] text-muted-foreground">切换厂家会自动更新默认端点提示与常用模型推荐</span>
        </div>
        <div class="grid grid-cols-2 gap-2 sm:grid-cols-4 lg:grid-cols-7" role="radiogroup" aria-label="选择 AI 厂家">
          <button v-for="preset in providerPresets"
                  :key="preset.id"
                  type="button"
                  role="radio"
                  :aria-checked="providerId === preset.id"
                  :disabled="busy || testing"
                  class="flex flex-col items-start rounded-lg border px-3 py-2 text-left transition-all disabled:cursor-not-allowed disabled:opacity-55"
                  :class="providerId === preset.id
                    ? 'border-primary bg-primary/8 text-foreground shadow-xs ring-1 ring-primary/25'
                    : 'border-border bg-background text-muted-foreground hover:border-primary/40 hover:text-foreground'"
                  @click="selectProvider(preset.id)">
            <span class="flex w-full items-center justify-between gap-1 text-xs font-semibold text-foreground">
              <span class="truncate">{{ preset.label }}</span>
              <CheckCircle2 v-if="providerId === preset.id" class="size-3.5 shrink-0 text-primary" aria-hidden="true" />
            </span>
            <span class="mt-0.5 truncate text-[11px] text-muted-foreground">{{ preset.hint }}</span>
          </button>
        </div>
      </section>

      <!-- 2. 接口地址 & API 协议 -->
      <section class="grid gap-4 md:grid-cols-12">
        <div class="space-y-1.5 md:col-span-7">
          <div class="flex items-center justify-between gap-2">
            <label :for="`setting-${KEY_ENDPOINT}`" class="text-xs font-medium text-foreground">
              接口地址 (Base URL)
              <span class="font-normal text-muted-foreground">
                {{ activePreset.requiresEndpoint ? '（必填）' : '（可选，留空用官方默认）' }}
              </span>
            </label>
          </div>
          <UiInput :id="`setting-${KEY_ENDPOINT}`"
                   v-model="endpointModel"
                   :disabled="busy || testing"
                   maxlength="2000"
                   spellcheck="false"
                   autocomplete="off"
                   class="w-full font-mono text-xs"
                   :placeholder="activePreset.defaultEndpoint
                     ? `留空默认：${activePreset.defaultEndpoint}`
                     : '例如 https://api.example.com/v1'" />
          <p class="text-[11px] leading-relaxed text-muted-foreground">
            <template v-if="activePreset.defaultEndpoint">
              默认地址：<code class="rounded bg-muted px-1 py-0.5 font-mono text-[10px]">{{ activePreset.defaultEndpoint }}</code>，填中转地址需以 <code class="font-mono text-[10px]">https://</code> 开头。
            </template>
            <template v-else>
              填写 <code class="font-mono text-[10px]">https://</code> 接口前缀，系统将按右侧所选协议自动拼接路径。
            </template>
          </p>
        </div>

        <div class="space-y-1.5 md:col-span-5">
          <label :for="`setting-${KEY_PROTOCOL}`" class="text-xs font-medium text-foreground">
            API 协议
          </label>
          <UiSelect :id="`setting-${KEY_PROTOCOL}`"
                    :model-value="protocol"
                    :options="protocolOptions"
                    label="API 协议"
                    :disabled="busy || testing"
                    class="w-full"
                    @update:model-value="emit('update:value', KEY_PROTOCOL, String($event))" />
          <p class="text-[11px] leading-relaxed text-muted-foreground">
            自动拼接路径：<code class="rounded bg-muted px-1 py-0.5 font-mono text-[10px]">{{ activeProtocol.pathHint }}</code>
          </p>
        </div>
      </section>

      <!-- 3. 模型名称 -->
      <section class="space-y-1.5">
        <label :for="`setting-${KEY_MODEL}`" class="text-xs font-medium text-foreground">
          模型名称 (Model ID)
        </label>
        <UiInput :id="`setting-${KEY_MODEL}`"
                 v-model="modelIdModel"
                 :disabled="busy || testing"
                 maxlength="200"
                 spellcheck="false"
                 autocomplete="off"
                 class="w-full font-mono text-xs"
                 :placeholder="activePreset.models[0] || '输入模型 ID'" />
        <div class="flex flex-wrap items-center gap-1.5 pt-0.5">
          <span class="text-[11px] text-muted-foreground">常用推荐：</span>
          <button v-for="suggestedModel in activePreset.models"
                  :key="suggestedModel"
                  type="button"
                  :disabled="busy || testing"
                  class="rounded-md border px-1.5 py-0.5 font-mono text-[11px] transition-colors disabled:opacity-50"
                  :class="model.trim() === suggestedModel
                    ? 'border-primary/40 bg-primary/10 text-primary'
                    : 'border-border bg-muted/40 text-muted-foreground hover:border-primary/35 hover:text-foreground'"
                  @click="emit('update:value', KEY_MODEL, suggestedModel)">
            {{ suggestedModel }}
          </button>
        </div>
      </section>

      <!-- 3. API Key（通栏脱敏/密码控件） -->
      <section class="space-y-1.5">
        <label :for="`setting-${KEY_API_KEY}`" class="text-xs font-medium text-foreground">
          API Key 密钥
        </label>

        <div v-if="isSecretLocked"
             class="flex flex-wrap items-center justify-between gap-3 rounded-lg border border-border bg-muted/35 px-3.5 py-2.5">
          <div class="flex items-center gap-2 text-xs">
            <KeyRound class="size-4 text-primary" aria-hidden="true" />
            <span class="font-medium text-foreground">已安全保存密钥</span>
            <code class="rounded bg-background px-2 py-0.5 font-mono text-xs text-muted-foreground">{{ apiKeyServerValue }}</code>
          </div>
          <div class="flex items-center gap-2">
            <UiButton type="button" variant="outline" size="sm" :disabled="busy || testing" @click="beginReplaceSecret">
              更换密钥
            </UiButton>
            <UiButton type="button" variant="ghost" size="sm" :disabled="busy || testing"
                      class="text-muted-foreground hover:text-destructive" @click="clearSecret">
              清空
            </UiButton>
          </div>
        </div>

        <div v-else class="flex flex-wrap items-center gap-2">
          <div class="relative min-w-0 flex-1">
            <UiInput :id="`setting-${KEY_API_KEY}`"
                     v-model="apiKeyModel"
                     :type="revealSecret ? 'text' : 'password'"
                     :disabled="busy || testing"
                     maxlength="512"
                     spellcheck="false"
                     autocomplete="new-password"
                     class="w-full pr-10 font-mono text-xs"
                     :placeholder="apiKeyServerValue ? '输入新的 API Key（留空保存将清空已有密钥）' : `粘贴 ${activePreset.label} 的 API Key…`" />
            <button type="button"
                    class="absolute right-2 top-1/2 inline-flex size-7 -translate-y-1/2 items-center justify-center rounded text-muted-foreground hover:text-foreground"
                    :aria-label="revealSecret ? '隐藏密钥' : '显示密钥'"
                    :disabled="busy || testing"
                    @click="revealSecret = !revealSecret">
              <EyeOff v-if="revealSecret" class="size-3.5" aria-hidden="true" />
              <Eye v-else class="size-3.5" aria-hidden="true" />
            </button>
          </div>
          <UiButton v-if="apiKeyServerValue" type="button" variant="ghost" size="sm" :disabled="busy || testing"
                    @click="cancelReplaceSecret">
            取消更换
          </UiButton>
        </div>

        <p class="flex items-center gap-1.5 text-[11px] text-muted-foreground">
          <ShieldCheck class="size-3.5 shrink-0 text-emerald-600 dark:text-emerald-400" aria-hidden="true" />
          <span>支持多模态视觉模型（可结合参考图姿势线稿润色）；若使用纯文本模型，服务端会自动无感降级为文本优化。</span>
        </p>
      </section>
    </div>

    <!-- 底部审计与操作栏 -->
    <footer class="flex flex-wrap items-center justify-between gap-3 border-t border-border bg-muted/20 px-5 py-3">
      <div class="flex flex-wrap items-center gap-3 text-[11px] text-muted-foreground">
        <span v-if="lastUpdated" class="tabular-nums">
          最近更新：{{ formatAdminTime(lastUpdated.at) }}{{ lastUpdated.by ? ` · ${lastUpdated.by}` : '' }}
        </span>
        <span v-else>尚未保存自定义配置</span>
        <button v-if="hasNonDefault" type="button"
                class="inline-flex items-center gap-1 text-primary underline-offset-2 hover:underline disabled:opacity-50"
                :disabled="busy || testing"
                @click="emit('reset-defaults', group.key)">
          <RotateCcw class="size-3" aria-hidden="true" /> 恢复默认
        </button>
      </div>

      <div class="flex flex-wrap items-center gap-2">
        <UiButton type="button" variant="outline" size="sm" :disabled="busy || testing" @click="testConnection">
          <LoaderCircle v-if="testing" class="size-3.5 animate-spin" aria-hidden="true" />
          <PlugZap v-else class="size-3.5" aria-hidden="true" />
          {{ testing ? '测试连接中…' : '测试连接' }}
        </UiButton>
        <UiButton type="button" size="sm" :disabled="busy || testing || !dirtyCount" @click="emit('save', group.key)">
          <Save class="size-3.5" aria-hidden="true" />
          {{ saving ? '正在保存…' : '保存 AI 配置' }}
        </UiButton>
      </div>
    </footer>
  </UiCard>
</template>

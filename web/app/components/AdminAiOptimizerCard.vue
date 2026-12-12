<script setup lang="ts">
import {
  Eye,
  EyeOff,
  KeyRound,
  LoaderCircle,
  PlugZap,
  RotateCcw,
  Pencil,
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
  open: boolean
  problem?: string
}>()

const emit = defineEmits<{
  'edit': []
  'close': [keep: boolean]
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

const providerOptions = providerPresets.map(preset => ({ value: preset.id, label: preset.label }))
const formId = useId()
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
  return { label: '已就绪', variant: 'success' as const }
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
const keyOnly = ref(false)
const secretChanged = computed(() => apiKey.value !== apiKeyServerValue.value)

watch(() => props.open, open => {
  if (open) return
  editingSecret.value = false
  revealSecret.value = false
  keyOnly.value = false
})
function editKey() {
  emit('edit')
  keyOnly.value = true
  if (!secretChanged.value) beginReplaceSecret()
}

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
  <section class="ops-panel">
    <header>
      <h2>提示词服务</h2>
      <div class="admin-actions">
        <UiBadge :variant="statusBadge.variant">{{ statusBadge.label }}</UiBadge>
        <UiBadge v-if="dirtyCount" variant="warning">未保存 {{ dirtyCount }} 项</UiBadge>
        <UiButton type="button" :disabled="busy || testing" @click="emit('edit')"><Pencil aria-hidden="true" /> 编辑配置</UiButton>
      </div>
    </header>
    <dl class="ops-values">
      <div><dt>服务商</dt><dd>{{ activePreset.label }}</dd></div>
      <div><dt>模型 ID</dt><dd>{{ model || '未填写' }}</dd></div>
      <div><dt>接口地址</dt><dd>{{ endpoint || activePreset.defaultEndpoint || '未填写' }}</dd></div>
      <div><dt>API 协议</dt><dd>{{ activeProtocol.label }}</dd></div>
      <div>
        <dt>API Key</dt>
        <dd><KeyRound :size="16" aria-hidden="true" /> {{ secretChanged ? '待保存' : apiKeyServerValue ? '已保存' : '未配置' }}</dd>
        <dd>
          <UiButton unstyled class="ops-link" type="button" :disabled="busy || testing" @click="editKey">
            {{ apiKeyServerValue ? '更换密钥' : '配置密钥' }}
          </UiButton>
        </dd>
      </div>
    </dl>
    <footer>
      <span v-if="lastUpdated">上次保存于 {{ formatAdminTime(lastUpdated.at) }}{{ lastUpdated.by ? ` · ${lastUpdated.by}` : '' }}</span>
      <span v-else>尚未保存自定义配置</span>
      <UiButton type="button" variant="outline" :disabled="busy || testing" @click="testConnection">
        <LoaderCircle v-if="testing" class="animate-spin" aria-hidden="true" />
        <PlugZap v-else aria-hidden="true" /> {{ testing ? '测试连接中…' : '测试连接' }}
      </UiButton>
    </footer>
  </section>
  <AdminDrawer :open="open" :title="keyOnly ? '设置密钥 · ' + activePreset.label : '编辑 AI 提示词优化'"
               :width="keyOnly ? 530 : 710" @update:open="!$event && emit('close', false)">
    <form :id="formId" class="ops-form" @submit.prevent="dirtyCount && !testing && emit('save', group.key)">
      <template v-if="!keyOnly">
        <div class="flex items-center justify-between gap-3">
          <label :for="formId + '-enabled'" class="font-semibold">启用 AI 提示词优化</label>
          <SwitchRoot :id="formId + '-enabled'" :model-value="enabled" :disabled="busy || testing"
                      aria-label="启用 AI 提示词优化"
                      class="relative inline-flex h-6 w-11 shrink-0 cursor-pointer items-center rounded-full border border-transparent bg-input transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring disabled:opacity-50 data-[state=checked]:bg-primary"
                      @update:model-value="emit('update:value', KEY_ENABLED, $event ? 'true' : 'false')">
            <SwitchThumb class="pointer-events-none block size-5 translate-x-0.5 rounded-full bg-background shadow-sm transition-transform data-[state=checked]:translate-x-5" />
          </SwitchRoot>
        </div>
        <div class="grid gap-4 sm:grid-cols-2">
          <div class="admin-field">
            <label :for="formId + '-provider'">服务商</label>
            <UiSelect :id="formId + '-provider'" :model-value="providerId" :options="providerOptions" label="服务商"
                      :disabled="busy || testing" @update:model-value="selectProvider" />
            <p class="ops-hint">{{ activePreset.hint }}</p>
          </div>
          <div class="admin-field">
            <label :for="formId + '-protocol'">API 协议</label>
            <UiSelect :id="formId + '-protocol'" :model-value="protocol" :options="protocolOptions" label="API 协议"
                      :disabled="busy || testing" @update:model-value="emit('update:value', KEY_PROTOCOL, $event)" />
            <p class="ops-hint">自动拼接 {{ activeProtocol.pathHint }}</p>
          </div>
        </div>
        <div class="admin-field">
          <label :for="formId + '-endpoint'">接口地址{{ activePreset.requiresEndpoint ? '（必填）' : '（可选）' }}</label>
          <UiInput :id="formId + '-endpoint'" v-model="endpointModel" :disabled="busy || testing"
                   maxlength="2000" spellcheck="false" autocomplete="off" type="url" :required="!!activePreset.requiresEndpoint"
                   :placeholder="activePreset.defaultEndpoint || 'https://api.example.com/v1'" />
          <p class="ops-hint">{{ activePreset.defaultEndpoint ? '留空使用官方地址。' : '' }}自定义地址请以 https:// 开头。</p>
        </div>
        <div class="admin-field">
          <label :for="formId + '-model'">模型 ID</label>
          <UiInput :id="formId + '-model'" v-model="modelIdModel" :disabled="busy || testing" maxlength="200"
                   spellcheck="false" autocomplete="off" :placeholder="activePreset.models[0] || '输入模型 ID'" />
          <div class="flex flex-wrap items-center gap-2">
            <UiButton unstyled v-for="suggestion in activePreset.models" :key="suggestion" type="button" class="model-suggestion"
                    :disabled="busy || testing" :aria-pressed="model.trim() === suggestion"
                    @click="emit('update:value', KEY_MODEL, suggestion)">{{ suggestion }}</UiButton>
          </div>
          <p class="ops-hint">视觉模型可结合参考图优化提示词。纯文本模型仅处理文字。</p>
        </div>
      </template>
      <div class="admin-field">
        <template v-if="isSecretLocked">
          <span class="font-medium">API Key</span>
          <div class="flex flex-wrap items-center justify-between gap-3 rounded-lg border border-border p-3">
            <div class="flex min-w-0 items-center gap-2">
              <KeyRound class="size-4 text-primary" aria-hidden="true" />
              <code class="wrap-anywhere text-muted-foreground">{{ apiKeyServerValue }}</code>
            </div>
            <div class="flex items-center gap-2">
              <UiButton type="button" variant="outline" size="sm" :disabled="busy || testing" @click="beginReplaceSecret">更换密钥</UiButton>
              <UiButton type="button" variant="destructive-outline" size="sm" :disabled="busy || testing" @click="clearSecret">清空</UiButton>
            </div>
          </div>
        </template>
        <template v-else>
          <label :for="formId + '-secret'">API Key</label>
          <div class="flex items-center gap-2">
            <div class="relative min-w-0 flex-1">
              <UiInput :id="formId + '-secret'" v-model="apiKeyModel" :type="revealSecret ? 'text' : 'password'"
                       :disabled="busy || testing" maxlength="512" spellcheck="false" autocomplete="new-password"
                       :required="keyOnly" class="pr-10" :placeholder="'输入 ' + activePreset.label + ' 的 API Key'" />
              <UiButton variant="ghost" size="icon" type="button" class="absolute right-2 top-1/2 inline-flex size-7 -translate-y-1/2 items-center justify-center rounded text-muted-foreground"
                      :aria-label="revealSecret ? '隐藏密钥' : '显示密钥'" :disabled="busy || testing"
                      @click="revealSecret = !revealSecret">
                <EyeOff v-if="revealSecret" :size="16" aria-hidden="true" /><Eye v-else :size="16" aria-hidden="true" />
              </UiButton>
            </div>
            <UiButton v-if="apiKeyServerValue && !keyOnly" type="button" variant="outline" :disabled="busy || testing" @click="cancelReplaceSecret">取消更换</UiButton>
          </div>
          <p v-if="apiKeyServerValue && !keyOnly" class="ops-hint">留空并保存将清空已有密钥。</p>
          <p v-else-if="keyOnly && dirtyCount > Number(secretChanged)" class="ops-hint">保存时也会一并提交本组保留的草稿。</p>
        </template>
      </div>
      <p v-if="problem" class="admin-error" role="alert">{{ problem }}</p>
    </form>
    <template #footer>
      <UiButton v-if="!keyOnly" type="button" variant="outline" class="me-auto" :disabled="busy || testing || !hasNonDefault"
                @click="emit('reset-defaults', group.key)"><RotateCcw aria-hidden="true" /> 恢复默认</UiButton>
      <UiButton type="button" variant="outline" :disabled="busy || testing" @click="emit('close', false)">取消</UiButton>
      <UiButton v-if="!keyOnly && dirtyCount" type="button" variant="outline" :disabled="busy || testing" @click="emit('close', true)">保留草稿</UiButton>
      <UiButton v-if="!keyOnly" type="button" variant="outline" :disabled="busy || testing" @click="testConnection">
        {{ testing ? '测试连接中…' : '测试连接' }}
      </UiButton>
      <UiButton type="submit" :form="formId" :disabled="busy || testing || !dirtyCount || (keyOnly && !apiKey.trim())">
        {{ saving ? '正在保存…' : keyOnly ? '保存密钥' : '保存 AI 配置' }}
      </UiButton>
    </template>
  </AdminDrawer>
</template>

<style scoped>
.model-suggestion {
  min-height: 28px;
  padding: .2em .7em;
  border: 1px solid var(--border);
  border-radius: 6px;
  color: var(--muted-foreground);
  font-size: .86em;
  overflow-wrap: anywhere;
}
.model-suggestion:is(:hover, [aria-pressed="true"]) { color: var(--primary); border-color: currentColor; }
</style>

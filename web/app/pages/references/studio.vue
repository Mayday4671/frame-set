<script setup lang="ts">
import { Check, Copy, Download, ExternalLink, LoaderCircle, Plus, Sparkles, Square, X } from '@lucide/vue'
import { useToastManager } from 'reka-ui'
import { imageProviderModelOptions, imageProviders, isImageProvider, type ImageProvider } from '#shared/utils/imageProviders'
import type { ReferenceItem, ReferenceLibrary } from '~/types/reference'
import type { CharacterStyle } from '~/utils/characterPrompt'

/**
 * AI 角色合成台页面（/references/studio）。
 * 将三大参考图库（人像/服装/姿势）配方自动编排为角色提示词，并支持按用户自备 API 密钥调用 6 家生图服务商生成与历史对比。
 */
type GeneratedEntry = NonNullable<ReturnType<typeof imageEditResult>> & {
  id: number
  createdAt: string
  providerLabel: string
}

useSeoMeta({ title: referenceStudioLink.label })
const { slots, safe, remove, randomizing, randomize } = useReferenceRecipe()
const studioLibraries = characterReferenceOrder.map(getReferenceLibrary)
const { provider: savedProvider, profiles, profileFor, transfer, proxy, keyFor } = useImageApiConfig()
const providerOverride = useState<ImageProvider | null>('reference-studio-provider', () => null)
const modelOverrides = useState<Partial<Record<ImageProvider, string>>>('reference-studio-models', () => ({}))
const activeProvider = computed(() => providerOverride.value ?? savedProvider.value)
const providerOptions = (Object.keys(imageProviders) as ImageProvider[])
  .map(value => ({ value, label: imageProviders[value].label }))
const activeProfile = computed(() => profileFor(activeProvider.value))
const modelOptions = computed(() => {
  const options: { value: string; label: string }[] = imageProviderModelOptions(activeProvider.value)
  const savedModel = activeProfile.value.model.trim()
  if (savedModel && !options.some(option => option.value === savedModel)) options.push({ value: savedModel, label: savedModel })
  return options
})
const apiSettings = computed(() => ({
  ...activeProfile.value,
  provider: activeProvider.value,
  configured: Boolean(profiles.value[activeProvider.value]),
  model: modelOverrides.value[activeProvider.value] ?? activeProfile.value.model,
  transfer: transfer.value,
  proxy: proxy.value,
}))
const { add: notify } = useToastManager()
const generating = useState('reference-studio-generating', () => false)
const generationError = ref('')
const history = ref<GeneratedEntry[]>([])
const activeHistoryId = ref<number | null>(null)
const generated = computed(() => history.value.find(item => item.id === activeHistoryId.value) ?? history.value[0])
const elapsedSeconds = ref(0)
let elapsedTimer: ReturnType<typeof setInterval> | undefined
let generationRequest: AbortController | undefined

function stopElapsedTimer() {
  if (elapsedTimer) clearInterval(elapsedTimer)
  elapsedTimer = undefined
}

onBeforeUnmount(() => {
  generationRequest?.abort()
  stopElapsedTimer()
})
const { data: picked, status } = useLazyAsyncData('reference-studio-selection', async (_app, { signal }) => {
  const entries = await Promise.allSettled(studioLibraries.map(async library => {
    const slot = slots.value[library.key]
    return slot ? await $fetch<ReferenceItem>('/api/v1/references/' + slot.id, { query: { safe: safe.value }, signal }) : null
  }))
  return entries.map(entry => entry.status === 'fulfilled' ? entry.value : null)
}, { watch: [slots, safe] })
const sections = computed(() => studioLibraries.map((library, index) => {
  const slot = slots.value[library.key]
  const item = picked.value?.[index]
  if (!slot || !item || item.id !== slot.id || (safe.value && item.sensitive)) return { ...library, item: null, image: null }
  return { ...library, item, image: item.images.find(image => image.url === slot.imageUrl) ?? item.images[0] }
}))
const selected = computed(() => sections.value.flatMap(({ item, image }) => item && image ? [{ item, image }] : []))
const styleOptions = [...characterStylePresets]
const styleKey = useState<CharacterStyle['value']>('reference-studio-style', () => characterStylePresets[0].value)
const style = computed(() => styleOptions.find(option => option.value === styleKey.value) ?? characterStylePresets[0])
const suggested = computed(() => buildCharacterPrompt(selected.value, style.value))
const selectionKey = computed(() => JSON.stringify(studioLibraries.map(library => slots.value[library.key])))
const custom = ref<{ text: string; selection: string }>()
const customNeedsReview = computed(() => custom.value && custom.value.selection !== selectionKey.value)
const prompt = computed({
  get: () => custom.value?.text ?? suggested.value,
  set: text => { custom.value = { text, selection: selectionKey.value } },
})
const apiEndpoint = computed(() => normalizeImageApiEndpoint(apiSettings.value.endpoint))
const apiModel = computed(() => apiSettings.value.model.trim())
const apiReady = computed(() => apiSettings.value.configured && !!apiEndpoint.value
  && (apiSettings.value.provider === 'comfy' ? !!apiSettings.value.workflow : !!apiModel.value))
const canCopyPrompt = computed(() => !!prompt.value.trim() && status.value !== 'pending' && !randomizing.value)
const canGenerate = computed(() => apiReady.value && selected.value.length > 0 && canCopyPrompt.value
  && status.value === 'success' && !generating.value)

function selectProvider(value: string) {
  if (!generating.value && isImageProvider(value)) providerOverride.value = value
}

function selectModel(value: string) {
  if (!generating.value && modelOptions.value.some(option => option.value === value)) {
    modelOverrides.value[activeProvider.value] = value
  }
}

/** 切换画风预设时仅原地替换提示词的风格段落，尽量保留用户的手工编辑 */
function selectStyle(value: string) {
  const next = styleOptions.find(option => option.value === value)
  if (!next || next.value === styleKey.value || generating.value) return
  if (custom.value?.text.trim()) {
    custom.value = { ...custom.value, text: restyleCharacterPrompt(custom.value.text, style.value, next) }
  }
  styleKey.value = next.value
}

async function replaceReference(library: ReferenceLibrary) {
  if (randomizing.value || generating.value) return
  if (!await randomize(library)) notify({ status: 'error', title: '暂时没有可选参考素材' })
}

async function copy(value: string) {
  try {
    await navigator.clipboard.writeText(value)
    notify({ status: 'success', title: '已复制' })
  } catch {
    notify({ status: 'error', title: '复制失败，请手动选择文字' })
  }
}

function copyRecipe() {
  const references = selected.value.map(({ item, image }, index) =>
    `参考图 ${index + 1} · ${getReferenceLibrary(item.library).short} · ${item.title}\n${image.url}`)
  return copy([prompt.value.trim(), '按以下顺序添加参考图', ...references].join('\n\n'))
}

function cancelGeneration() {
  if (!generationRequest) return
  generationRequest.abort()
  generationRequest = undefined
  generating.value = false
  stopElapsedTimer()
  notify({ status: 'default', title: '已取消本次生成' })
}

/**
 * 发起多参考图角色合成请求（单次总超时 180 秒，支持手动取消），成功后保留最近 8 条会话内生成历史。
 */
async function generate() {
  if (!canGenerate.value) return
  const endpoint = apiEndpoint.value
  const model = apiModel.value
  const config = apiSettings.value
  const key = keyFor(config.provider, endpoint)
  const references = selected.value
  const requestPrompt = prompt.value.trim()
  if (requestPrompt.length > (config.provider === 'pixai' ? 10_000 : 32_000)) {
    generationError.value = '提示词过长，请缩短后重试。'
    return
  }

  const controller = new AbortController()
  const signal = AbortSignal.any([controller.signal, AbortSignal.timeout(180_000)])
  const label = imageProviders[config.provider].label + (model ? ' · ' + model : '')
  generationRequest = controller
  generating.value = true
  generationError.value = ''
  elapsedSeconds.value = 0
  stopElapsedTimer()
  elapsedTimer = setInterval(() => { elapsedSeconds.value += 1 }, 1000)
  try {
    const result = await generateProviderImage({ ...config, endpoint, model, key, signal }, requestPrompt,
      references.map(({ item, image }) => ({ library: item.library, url: image.url })))
    if (result) {
      const entry: GeneratedEntry = {
        ...result,
        id: Date.now(),
        createdAt: new Date().toLocaleTimeString('zh-CN', { hour: '2-digit', minute: '2-digit', second: '2-digit' }),
        providerLabel: label,
      }
      history.value = [entry, ...history.value].slice(0, 8)
      activeHistoryId.value = entry.id
    }
  } catch (error) {
    if (controller.signal.aborted) return
    if (signal.aborted) generationError.value = '等待生成超时，请先查看服务商的任务状态。'
    else if (error instanceof SyntaxError) generationError.value = '生成接口返回的格式有误。'
    else if (error instanceof TypeError) generationError.value = '无法连接生成接口，请检查地址和服务商的跨域设置。'
    else generationError.value = error instanceof Error ? error.message : '生成失败，请稍后重试。'
  } finally {
    if (generationRequest === controller) {
      generationRequest = undefined
      generating.value = false
      stopElapsedTimer()
    }
  }
}

function downloadGenerated() {
  if (!generated.value?.download) return
  const link = document.createElement('a')
  link.href = generated.value.src
  link.download = generated.value.download
  link.click()
}
</script>

<template>
  <section class="reference-workspace">
    <h1 class="sr-only">{{ referenceStudioLink.label }}</h1>
    <UiCard class="reference-studio-nav">
      <ReferenceNavigation />
    </UiCard>
    <div class="reference-studio-layout">
      <div class="reference-studio-grid" :aria-busy="status === 'pending'">
        <UiCard v-for="section in sections" :key="section.key" class="reference-studio-slot">
          <div class="reference-studio-label">
            <h2>{{ section.short }}</h2>
            <UiButton v-if="slots[section.key]" type="button" variant="ghost" size="icon" :disabled="generating"
                      :aria-label="'移除' + section.short" @click="remove(section.key)">
              <X aria-hidden="true" />
            </UiButton>
          </div>
          <img v-if="section.image" :src="section.image.thumbnailUrl || section.image.url"
               :alt="section.image.alt || section.item?.title || section.short" referrerpolicy="no-referrer">
          <div v-else class="reference-studio-empty"><UiButton :to="'/references/' + section.key" variant="outline"><Plus aria-hidden="true" /> 选{{ section.short }}</UiButton></div>
          <div v-if="section.item" class="reference-studio-slot-footer">
            <strong>{{ section.item.title }}</strong>
            <UiButton type="button" variant="ghost" size="sm" :disabled="randomizing || generating" @click="replaceReference(section.key)">换一张</UiButton>
          </div>
        </UiCard>
      </div>
      <UiCard class="reference-studio-parameters">
        <div class="reference-studio-parameters-header">
          <h2>模型与参数</h2>
          <UiButton :to="{ path: '/api-settings', query: { provider: activeProvider } }" size="sm" variant="ghost">API 接口配置</UiButton>
        </div>
        <div class="grid gap-3 min-[550px]:grid-cols-3">
          <div class="grid min-w-0 gap-1.5">
            <span class="text-xs text-muted-foreground">服务商</span>
            <UiSelect :model-value="activeProvider" :options="providerOptions" label="服务商" class="w-full"
                      :disabled="generating" @update:model-value="selectProvider" />
          </div>
          <div v-if="activeProvider !== 'comfy'" class="grid min-w-0 gap-1.5">
            <span class="text-xs text-muted-foreground">模型 ID</span>
            <UiSelect :model-value="apiModel" :options="modelOptions" label="模型 ID" class="w-full"
                      :disabled="generating" @update:model-value="selectModel" />
          </div>
          <div v-else class="grid min-w-0 gap-1.5">
            <span class="text-xs text-muted-foreground">工作流</span>
            <div class="flex h-9 items-center rounded-md border border-border bg-background px-3 text-sm">
              {{ apiSettings.workflow ? '已载入' : '未配置' }}
            </div>
          </div>
          <div class="grid min-w-0 gap-1.5">
            <span class="text-xs text-muted-foreground">画风预设</span>
            <UiSelect :model-value="styleKey" :options="styleOptions" label="画风预设" class="w-full"
                      :disabled="generating" @update:model-value="selectStyle" />
          </div>
        </div>
        <p v-if="!apiReady" class="text-xs text-muted-foreground" role="status">请先在 API 接口配置保存此服务商的连接设置。</p>
      </UiCard>
      <UiCard class="reference-studio-prompt">
        <h2>配方提示词</h2>
        <UiTextarea v-model="prompt" rows="12" class="reference-studio-editor" aria-label="配方提示词" :disabled="generating"
                    placeholder="选择素材后自动整理提示词，也可以直接编辑。" />
        <p v-if="customNeedsReview" class="text-xs text-muted-foreground" role="status">参考图已变更。你可以核对手动编辑的内容，或恢复自动提示词。</p>
        <div class="reference-nav-actions">
          <UiButton type="button" size="sm" variant="outline" :disabled="!canCopyPrompt" @click="copy(prompt.trim())"><Copy aria-hidden="true" /> 复制提示词</UiButton>
          <UiButton type="button" size="sm" variant="outline" :disabled="!canCopyPrompt || !selected.length" @click="copyRecipe">复制配方与图链接</UiButton>
          <UiButton v-if="custom" type="button" size="sm" variant="ghost" :disabled="generating" @click="custom = undefined">恢复自动提示词</UiButton>
        </div>
        <section class="grid min-w-0 gap-2.5 border-t border-border pt-3" aria-label="生成角色图" :aria-busy="generating">
          <div class="reference-nav-actions">
            <UiButton type="button" size="sm" :disabled="!canGenerate" @click="generate">
              <LoaderCircle v-if="generating" class="animate-spin" aria-hidden="true" />
              <Sparkles v-else aria-hidden="true" />
              {{ generating ? `生成中 (${elapsedSeconds}s)` : '生成角色图' }}
            </UiButton>
            <UiButton v-if="generating" type="button" size="sm" variant="outline" @click="cancelGeneration">
              <Square class="size-3" aria-hidden="true" /> 取消生成
            </UiButton>
          </div>
          <p v-if="generationError" role="alert" class="text-sm text-destructive">{{ generationError }}</p>
        </section>
      </UiCard>
      <UiCard v-if="generating || generated" class="reference-studio-results" :aria-busy="generating">
        <div class="flex items-center justify-between gap-2">
          <h2>生成结果</h2>
          <span v-if="generated" class="text-[11px] tabular-nums text-muted-foreground">{{ generated.createdAt }}</span>
        </div>
        <div v-if="generating" class="grid place-items-center gap-2 rounded-lg border border-dashed border-border bg-muted/60 px-4 py-10 text-center" role="status">
          <LoaderCircle class="size-6 animate-spin text-primary" aria-hidden="true" />
          <p class="text-sm font-medium text-foreground">正在合成角色图…</p>
          <p class="text-xs tabular-nums text-muted-foreground">已等待 {{ elapsedSeconds }} 秒，部分模型可能需要 20–90 秒</p>
        </div>
        <div v-if="generated" class="grid gap-2">
          <img :src="generated.src" class="max-h-[65dvh] w-full rounded-lg bg-muted object-contain" alt="生成的角色图"
               referrerpolicy="no-referrer" @error="generationError = '接口已返回结果，图片加载失败。'">
          <div v-if="history.length > 1" class="flex items-center gap-1.5 overflow-x-auto py-1" role="group" aria-label="本次生成历史">
            <UiButton v-for="(entry, index) in history" :key="entry.id" type="button" variant="outline" size="icon"
                    class="relative size-12 overflow-hidden p-0.5"
                    :aria-pressed="entry.id === generated.id"
                    :aria-label="`查看第 ${history.length - index} 张生成结果（${entry.createdAt}）`"
                    @click="activeHistoryId = entry.id">
              <img :src="entry.src" alt="" class="size-full rounded-sm object-cover" referrerpolicy="no-referrer">
              <span v-if="entry.id === generated.id" class="image-picker-check" aria-hidden="true"><Check /></span>
            </UiButton>
          </div>
          <div class="flex flex-wrap items-center gap-2">
            <UiButton v-if="generated.download" type="button" size="sm" variant="outline" @click="downloadGenerated">
              <Download aria-hidden="true" /> 下载角色图
            </UiButton>
            <UiButton v-else :to="generated.src" external target="_blank" rel="noopener noreferrer" size="sm" variant="outline">
              <ExternalLink aria-hidden="true" /> 打开角色图
            </UiButton>
          </div>
        </div>
      </UiCard>
    </div>
  </section>
</template>

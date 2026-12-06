<script setup lang="ts">
import { Copy, Download, ExternalLink, Plus, Sparkles, X } from '@lucide/vue'
import { useToastManager } from 'reka-ui'
import { imageProviders } from '#shared/utils/imageProviders'
import type { ReferenceItem, ReferenceLibrary } from '~/types/reference'

useSeoMeta({ title: referenceStudioLink.label })
const { slots, safe, remove, randomizing, randomize } = useReferenceRecipe()
const { saved: apiSettings, keyFor } = useImageApiConfig()
const { add: notify } = useToastManager()
const generating = useState('reference-studio-generating', () => false)
const generationError = ref('')
const generated = ref<ReturnType<typeof imageEditResult>>()
let generationRequest: AbortController | undefined
onBeforeUnmount(() => generationRequest?.abort())
const { data: picked, status } = useLazyAsyncData('reference-recipe-selection', async () => {
  const entries = await Promise.allSettled(referenceLibraries.map(async library => {
    const key = slots.value[library.key]
    if (!key) return { ...library, item: null, image: null }
    const item = await $fetch<ReferenceItem>('/api/v1/references/' + key.id, { query: { safe: safe.value } })
    return { ...library, item, image: item.images.find(image => image.url === key.imageUrl) ?? item.images[0] }
  }))
  return entries.map((entry, index) => entry.status === 'fulfilled' ? entry.value : {
    ...referenceLibraries[index]!, item: null, image: null,
  })
}, { watch: [slots, safe] })
const sections = computed(() => (picked.value ?? referenceLibraries.map(library => ({ ...library, item: null, image: null })))
  .map(section => safe.value && section.item?.sensitive ? { ...section, item: null, image: null } : section))
const selected = computed(() => sections.value.filter(section => section.item && section.image))
const suggested = computed(() => selected.value.map(section =>
  section.short + '：' + (section.item?.prompt || section.item?.description || section.item?.title)).join('\n\n'))
const custom = ref<string | null>(null)
const prompt = computed({ get: () => custom.value ?? suggested.value, set: value => { custom.value = value } })
const apiEndpoint = computed(() => normalizeImageApiEndpoint(apiSettings.value.endpoint))
const apiModel = computed(() => apiSettings.value.model.trim())
const apiReady = computed(() => apiSettings.value.configured && !!apiEndpoint.value
  && (apiSettings.value.provider === 'comfy' ? !!apiSettings.value.workflow : !!apiModel.value))
const apiLabel = computed(() => apiSettings.value.provider === 'comfy'
  ? imageProviders.comfy.label : imageProviders[apiSettings.value.provider].label + ' · ' + apiModel.value)
const canGenerate = computed(() => apiReady.value && selected.value.length > 0 && !!prompt.value.trim()
  && status.value === 'success' && !randomizing.value && !generating.value)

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
  return copy(JSON.stringify({
    prompt: prompt.value,
    references: selected.value.map(section => ({ library: section.key, title: section.item!.title, url: section.image!.url })),
  }, null, 2))
}

async function generate() {
  if (!canGenerate.value) return
  const endpoint = apiEndpoint.value
  const model = apiModel.value
  const config = apiSettings.value
  const key = keyFor(config.provider, endpoint)
  const references = selected.value
  const instructions = references.map((section, index) => `参考图 ${index + 1}：${section.short}`).join('\n')
  const requestPrompt = `根据参考图生成一张角色图。\n${instructions}\n\n${prompt.value.trim()}`
  if (requestPrompt.length > (config.provider === 'pixai' ? 10_000 : 32_000)) {
    generationError.value = '提示词过长，请缩短后重试。'
    return
  }

  const controller = new AbortController()
  const signal = AbortSignal.any([controller.signal, AbortSignal.timeout(180_000)])
  generationRequest = controller
  generating.value = true
  generationError.value = ''
  try {
    generated.value = await generateProviderImage({ ...config, endpoint, model, key, signal }, requestPrompt,
      references.map(section => ({ library: section.key, url: section.image!.url })))
  } catch (error) {
    if (controller.signal.aborted) return
    if (signal.aborted) generationError.value = '等待生成超时，请先查看服务商的任务状态。'
    else if (error instanceof SyntaxError) generationError.value = '生成接口返回的格式有误。'
    else if (error instanceof TypeError) generationError.value = '无法连接生成接口，请检查地址和服务商的跨域设置。'
    else generationError.value = error instanceof Error ? error.message : '生成失败，请稍后重试。'
  } finally {
    generationRequest = undefined
    generating.value = false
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
      <UiCard class="reference-studio-prompt">
        <h2>配方提示词</h2>
        <UiTextarea v-model="prompt" rows="12" aria-label="配方提示词" :disabled="generating"
                    placeholder="选择素材后自动整理提示词，也可以直接编辑。" />
        <div class="reference-nav-actions">
          <UiButton type="button" size="sm" variant="outline" :disabled="!prompt" @click="copy(prompt)"><Copy aria-hidden="true" /> 复制提示词</UiButton>
          <UiButton type="button" size="sm" variant="outline" :disabled="!selected.length" @click="copyRecipe">复制整份配方</UiButton>
          <UiButton v-if="custom !== null" type="button" size="sm" variant="ghost" :disabled="generating" @click="custom = null">重置</UiButton>
        </div>
        <section class="grid min-w-0 gap-2.5 border-t border-border pt-3" aria-label="生成角色图" :aria-busy="generating">
          <div class="reference-nav-actions">
            <UiButton type="button" size="sm" :disabled="!canGenerate" @click="generate">
              <Sparkles aria-hidden="true" /> {{ generating ? '生成中…' : '生成角色图' }}
            </UiButton>
            <UiButton to="/api-settings" size="sm" variant="ghost">API 接口配置</UiButton>
          </div>
          <p v-if="!apiReady" class="text-xs text-muted-foreground">先在 API 接口配置里保存服务商和模型或工作流。</p>
          <p v-else class="break-all text-xs text-muted-foreground">{{ apiLabel }} · {{ selected.length }} 张参考图</p>
          <p v-if="generationError" role="alert" class="text-sm text-destructive">{{ generationError }}</p>
          <div v-if="generated" class="grid gap-2">
            <h2>生成结果</h2>
            <img :src="generated.src" class="max-h-[65dvh] w-full rounded-lg bg-muted object-contain" alt="生成的角色图"
                 referrerpolicy="no-referrer" @error="generationError = '接口已返回结果，图片加载失败。'">
            <div>
              <UiButton v-if="generated.download" type="button" size="sm" variant="outline" @click="downloadGenerated">
                <Download aria-hidden="true" /> 下载角色图
              </UiButton>
              <UiButton v-else :to="generated.src" external target="_blank" rel="noopener noreferrer" size="sm" variant="outline">
                <ExternalLink aria-hidden="true" /> 打开角色图
              </UiButton>
            </div>
          </div>
        </section>
      </UiCard>
    </div>
  </section>
</template>

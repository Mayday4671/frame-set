<script setup lang="ts">
import {
  AlertCircle,
  Bookmark,
  BookmarkPlus,
  Check,
  Copy,
  Download,
  ExternalLink,
  KeyRound,
  Layers3,
  LoaderCircle,
  Maximize2,
  Plus,
  RefreshCw,
  ShieldCheck,
  Shuffle,
  Sparkles,
  Square,
  Trash2,
  X,
} from '@lucide/vue'
import type { ComponentPublicInstance } from 'vue'
import { useToastManager } from 'reka-ui'
import { imageProviderModelOptions, imageProviders, isImageProvider, type ImageProvider } from '#shared/utils/imageProviders'
import type { StudioFavoritesTab } from '~/components/StudioFavoritesDialog.vue'
import type { ReferenceItem, ReferenceLibrary, SavedCharacterRecipe } from '~/types/reference'
import type { CharacterStyle } from '~/utils/characterPrompt'

/**
 * AI 角色合成台页面（/references/studio）。
 * 桌面端采用「50:50 左配方控制栏 + 右首屏成图主舞台」双栏工作台布局：
 * - 左侧集成三槽参考配方（支持统一悬浮操作浮层、连续收藏挑选、随机搭配与清空）、模型参数配置、配方提示词与吸底生成按钮；
 * - 右侧为成图主舞台，支持流光生成态、交互式空态引导、会话历史对比与高清缩放预览。
 */
/** 合成台单次生成结果的历史记录条目 */
type GeneratedEntry = NonNullable<ReturnType<typeof imageEditResult>> & {
  /** 生成记录唯一时间戳 ID */
  id: number
  /** 生成完成时间（HH:mm:ss） */
  createdAt: string
  /** 本次使用的服务商与模型展示名 */
  providerLabel: string
  /** 本次使用的画风预设名称 */
  styleLabel: string
}

useSeoMeta({ title: referenceStudioLink.label })
const { slots, safe, pendingCustomPrompt, add: pickSlot, remove, clear: clearSlots, applySavedRecipe, randomizing, randomize } = useReferenceRecipe()
const {
  items: refFavorites,
  recipes: savedRecipes,
  ready: favReady,
  busy: favBusy,
  problem: favProblem,
  isFavorited,
  itemsByLibrary,
  toggleReference,
  saveRecipe,
} = useReferenceFavorites()
const studioLibraries = characterReferenceOrder.map(getReferenceLibrary)
const { provider: savedProvider, profiles, profileFor, transfer, proxy, keyPersistence, keyFor } = useImageApiConfig()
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
const history = useState<GeneratedEntry[]>('reference-studio-history', () => [])
const activeHistoryId = useState<number | null>('reference-studio-active-history', () => null)
const generated = computed(() => history.value.find(item => item.id === activeHistoryId.value) ?? history.value[0])
const activeHistoryIndex = computed(() => generated.value ? history.value.findIndex(item => item.id === generated.value!.id) : -1)
const previewOpen = ref(false)
const lightboxRatio = ref(0.75)
const stageRef = useTemplateRef<ComponentPublicInstance | HTMLElement>('stageRef')

/** 按成图自然宽高比更新灯箱容器比例（钳制在 0.4–2.4 之间避免极端长图撑爆视口） */
function setLightboxRatio(width: number, height: number) {
  if (width > 0 && height > 0) {
    lightboxRatio.value = Math.min(2.4, Math.max(0.4, width / height))
  }
}

/** 舞台成图加载完成后同步自然宽高比 */
function handleStageImageLoad(event: Event) {
  const img = event.currentTarget as HTMLImageElement
  setLightboxRatio(img.naturalWidth, img.naturalHeight)
}
const elapsedSeconds = ref(0)
let elapsedTimer: ReturnType<typeof setInterval> | undefined
let generationRequest: AbortController | undefined

/** 停止生成耗时秒表 */
function stopElapsedTimer() {
  if (elapsedTimer) clearInterval(elapsedTimer)
  elapsedTimer = undefined
}

onBeforeUnmount(() => {
  generationRequest?.abort()
  generationRequest = undefined
  generating.value = false
  stopElapsedTimer()
})
const { data: picked, status } = useLazyAsyncData('reference-studio-selection', async (_app, { signal }) => {
  const entries = await Promise.allSettled(studioLibraries.map(async library => {
    const slot = slots.value[library.key]
    return slot ? await $fetch<ReferenceItem>('/api/v1/references/' + slot.id, { query: { safe: safe.value }, signal }) : null
  }))
  return entries.map(entry => entry.status === 'fulfilled' ? entry.value : null)
}, { watch: [slots, safe] })

// 同步后端真实 sensitive 标记回配方槽位，避免套用已存组合后切回安全模式时底部配方栏仍残留 18+ 缩略图。
watch(picked, (items) => {
  if (!items) return
  let changed = false
  const next = { ...slots.value }
  studioLibraries.forEach((library, index) => {
    const item = items[index]
    const slot = next[library.key]
    if (item && slot && slot.id === item.id && slot.sensitive !== item.sensitive) {
      if (safe.value && item.sensitive) {
        delete next[library.key]
      } else {
        next[library.key] = { ...slot, sensitive: item.sensitive }
      }
      changed = true
    }
  })
  if (changed) slots.value = next
})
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
const customNeedsReview = computed(() => Boolean(custom.value && custom.value.selection !== selectionKey.value))
watch(customNeedsReview, (needs, previous) => {
  if (needs && !previous) {
    notify({
      status: 'default',
      title: '参考图已变更',
      description: '当前使用手动提示词，可核对内容或点击「同步新配方」。',
      duration: 4500,
    })
  }
})
watch(pendingCustomPrompt, (value) => {
  if (value !== null) {
    custom.value = { text: value, selection: selectionKey.value }
    pendingCustomPrompt.value = null
  }
}, { immediate: true })
const favoritesOpen = ref(false)
const favoritesTab = ref<StudioFavoritesTab>('recipes')
const apiConfigOpen = ref(false)
const saveRecipeOpen = ref(false)
const saveRecipeFormId = useId()
const recipeName = ref('')
const savedCount = computed(() => savedRecipes.value.length + refFavorites.value.length)
const favCountFor = (library: ReferenceLibrary) => itemsByLibrary(library).length

/** 智能推导打开「我的收藏」弹窗时的默认标签页（有组合优先进组合，否则进首个有收藏的图库） */
function defaultFavoritesTab(): StudioFavoritesTab {
  if (savedRecipes.value.length) return 'recipes'
  const firstLibraryWithFav = characterReferenceOrder.find(lib => favCountFor(lib) > 0)
  return firstLibraryWithFav ?? 'recipes'
}

/** 打开「我的收藏」弹窗并切到指定标签页 */
function openFavorites(tab?: StudioFavoritesTab) {
  favoritesTab.value = tab ?? defaultFavoritesTab()
  favoritesOpen.value = true
}

/** 在当前页面直接打开「生图 API 与密钥配置」弹窗 */
function openApiConfig() {
  apiConfigOpen.value = true
}

/** 弹窗保存 API 配置后同步更新合成台当前选用的服务商与模型 */
function handleApiConfigSaved(nextProvider: ImageProvider, nextModel: string) {
  providerOverride.value = nextProvider
  if (nextModel) modelOverrides.value[nextProvider] = nextModel
}

/** 点击右侧空舞台槽位胶囊时，有收藏则直达收藏挑选，否则跳转对应参考图库 */
function handleStageSlotClick(library: ReferenceLibrary) {
  if (favCountFor(library) > 0) {
    openFavorites(library)
  } else {
    void navigateTo('/references/' + library)
  }
}

/** 按当前已选参考图标题自动拼出默认组合名称（最多 60 字符） */
function defaultRecipeName() {
  const parts = sections.value
    .map(section => section.item?.title.split(/[·・]/)[0]?.trim())
    .filter((value): value is string => Boolean(value))
  return (parts.join(' · ') || '我的角色组合').slice(0, 60)
}

/** 打开「保存当前组合」弹窗并预填建议名称 */
function openSaveRecipe() {
  if (!selected.value.length) return
  recipeName.value = defaultRecipeName()
  saveRecipeOpen.value = true
}

/** 提交保存当前三槽配方、画风与手动提示词为角色组合 */
async function confirmSaveRecipe() {
  const name = recipeName.value.trim()
  if (!name || !selected.value.length) return
  const portrait = sections.value.find(section => section.key === 'portrait')
  const costume = sections.value.find(section => section.key === 'costume')
  const pose = sections.value.find(section => section.key === 'pose')
  const created = await saveRecipe({
    name,
    portraitItemId: portrait?.item?.id ?? null,
    portraitImageUrl: portrait?.image?.url ?? null,
    costumeItemId: costume?.item?.id ?? null,
    costumeImageUrl: costume?.image?.url ?? null,
    poseItemId: pose?.item?.id ?? null,
    poseImageUrl: pose?.image?.url ?? null,
    styleKey: styleKey.value,
    customPrompt: custom.value?.text?.trim() || null,
  })
  if (created) {
    saveRecipeOpen.value = false
    notify({ status: 'success', title: `已收藏组合「${created.name}」` })
  } else {
    notify({ status: 'error', title: '保存角色组合失败，请重试' })
  }
}

/** 收藏或取消收藏当前槽位中的参考素材 */
async function toggleSlotFavorite(item: ReferenceItem, imageUrl: string) {
  const result = await toggleReference(item, imageUrl)
  if (result === 'added') notify({ status: 'success', title: '已加入收藏' })
  else if (result === 'removed') notify({ status: 'default', title: '已取消收藏' })
  else notify({ status: 'error', title: favProblem.value || '收藏操作失败，请重试' })
}

/** 从收藏弹窗选中单条参考素材并填入对应槽位 */
function handlePickFromFavorites(item: ReferenceItem, imageUrl: string) {
  pickSlot(item, imageUrl)
  notify({ status: 'success', title: `已选用收藏${getReferenceLibrary(item.library).short}` })
}

/** 从收藏弹窗一键套用已保存的角色组合 */
function handleApplyRecipe(recipe: SavedCharacterRecipe) {
  custom.value = undefined
  applySavedRecipe(recipe)
  notify({ status: 'success', title: `已载入组合「${recipe.name}」` })
}

/** 为全部三个参考槽位一键随机搭配素材 */
async function randomizeAll() {
  if (randomizing.value || generating.value) return
  const count = await randomize()
  if (count > 0) notify({ status: 'success', title: '已随机搭配一套角色参考' })
  else notify({ status: 'error', title: '暂时没有可选参考素材' })
}

/** 一键清空当前全部已选参考槽位 */
function handleClearAll() {
  if (generating.value || !selected.value.length) return
  clearSlots()
  notify({ status: 'default', title: '已清空当前配方槽位' })
}

const prompt = computed({
  get: () => custom.value?.text ?? suggested.value,
  set: text => { custom.value = { text, selection: selectionKey.value } },
})
const apiEndpoint = computed(() => normalizeImageApiEndpoint(apiSettings.value.endpoint))
const apiModel = computed(() => apiSettings.value.model.trim())
const apiReady = computed(() => apiSettings.value.configured && !!apiEndpoint.value
  && (apiSettings.value.provider === 'comfy' ? !!apiSettings.value.workflow : !!apiModel.value))
const missingKey = computed(() => apiReady.value && apiSettings.value.provider !== 'comfy'
  && !keyFor(apiSettings.value.provider, apiEndpoint.value))
const canCopyPrompt = computed(() => !!prompt.value.trim() && status.value !== 'pending' && !randomizing.value)
const generationBusy = computed(() => generating.value || status.value === 'pending' || randomizing.value)

/** 弹出统一格式的生图失败 Toast 提示 */
function notifyGenerationError(description: string, title = '生成失败') {
  notify({ status: 'error', title, description, duration: 6000 })
}

/** 切换合成台临时选用的生图服务商，并在未配置或缺少密钥时给出即时提醒 */
function selectProvider(value: string) {
  if (generating.value || !isImageProvider(value)) return
  providerOverride.value = value
  if (!apiReady.value) {
    notify({
      status: 'default',
      title: '当前服务商尚未配置',
      description: '点击「API / 密钥配置」即可弹窗完成连接与密钥设置。',
      duration: 4500,
    })
  } else if (missingKey.value) {
    notify({
      status: 'default',
      title: '未检测到 API Key',
      description: '若该服务商需要鉴权，点击「API / 密钥配置」即可原地补填密钥。',
      duration: 5000,
    })
  }
}

/** 切换当前服务商下临时选用的模型 ID */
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

/** 为单个参考槽位随机抽取替换一张新素材 */
async function replaceReference(library: ReferenceLibrary) {
  if (randomizing.value || generating.value) return
  if (!await randomize(library)) notify({ status: 'error', title: '暂时没有可选参考素材' })
}

/** 复制指定文本到剪贴板并给出反馈 */
async function copy(value: string) {
  try {
    await navigator.clipboard.writeText(value)
    notify({ status: 'success', title: '已复制' })
  } catch {
    notify({ status: 'error', title: '复制失败，请手动选择文字' })
  }
}

/** 一键复制当前配方提示词及按顺序排列的参考图 URL 列表 */
function copyRecipe() {
  const references = selected.value.map(({ item, image }, index) =>
    `参考图 ${index + 1} · ${getReferenceLibrary(item.library).short} · ${item.title}\n${image.url}`)
  return copy([prompt.value.trim(), '按以下顺序添加参考图', ...references].join('\n\n'))
}

/** 手动中止正在进行的生图请求并复位计时器 */
function cancelGeneration() {
  if (!generationRequest) return
  generationRequest.abort()
  generationRequest = undefined
  generating.value = false
  stopElapsedTimer()
  notify({ status: 'default', title: '已取消本次生成' })
}

/** 在本次会话生成历史中向前/向后切换查看成图 */
function stepHistory(direction: -1 | 1) {
  const next = history.value[activeHistoryIndex.value + direction]
  if (next) activeHistoryId.value = next.id
}

/**
 * 发起多参考图角色合成请求（单次总超时 180 秒，支持手动取消），成功后保留最近 8 条会话内生成历史。
 */
async function generate() {
  if (generationBusy.value) return
  if (!selected.value.length) {
    notify({
      status: 'default',
      title: '请先选择参考素材',
      description: '至少选择人像、服装或姿势中的一项，或点击「随机搭配」一键组合。',
      duration: 4500,
    })
    return
  }
  if (!apiReady.value) {
    notify({
      status: 'default',
      title: '请先配置生图接口与密钥',
      description: '已为你打开接口配置弹窗，保存后即可直接生成角色图。',
      duration: 4500,
    })
    openApiConfig()
    return
  }
  const requestPrompt = prompt.value.trim()
  if (!requestPrompt) {
    notify({
      status: 'default',
      title: '提示词不能为空',
      description: '请输入或恢复默认配方提示词后再试。',
      duration: 4000,
    })
    return
  }
  const endpoint = apiEndpoint.value
  const model = apiModel.value
  const config = apiSettings.value
  const key = keyFor(config.provider, endpoint)
  const references = selected.value
  if (requestPrompt.length > (config.provider === 'pixai' ? 10_000 : 32_000)) {
    notifyGenerationError('提示词过长，请缩短后重试。', '提示词超出长度限制')
    return
  }

  const controller = new AbortController()
  const signal = AbortSignal.any([controller.signal, AbortSignal.timeout(180_000)])
  const label = imageProviders[config.provider].label + (model ? ' · ' + model : '')
  const currentStyleLabel = style.value.label
  generationRequest = controller
  generating.value = true
  elapsedSeconds.value = 0
  stopElapsedTimer()
  elapsedTimer = setInterval(() => { elapsedSeconds.value += 1 }, 1000)
  if (window.innerWidth < 1024) {
    void nextTick(() => {
      const stageEl = stageRef.value instanceof HTMLElement
        ? stageRef.value
        : (stageRef.value?.$el instanceof HTMLElement ? stageRef.value.$el : null)
      stageEl?.scrollIntoView({ behavior: 'smooth', block: 'nearest' })
    })
  }
  try {
    const result = await generateProviderImage({ ...config, endpoint, model, key, signal }, requestPrompt,
      references.map(({ item, image }) => ({ library: item.library, url: image.url })))
    if (result) {
      const entry: GeneratedEntry = {
        ...result,
        id: Date.now(),
        createdAt: new Date().toLocaleTimeString('zh-CN', { hour: '2-digit', minute: '2-digit', second: '2-digit' }),
        providerLabel: label,
        styleLabel: currentStyleLabel,
      }
      history.value = [entry, ...history.value].slice(0, 8)
      activeHistoryId.value = entry.id
      notify({ status: 'success', title: '角色图已生成' })
    }
  } catch (error) {
    if (controller.signal.aborted) return
    if (signal.aborted) {
      notifyGenerationError('等待生成超时，请先查看服务商的任务状态。', '生成超时')
    } else if (error instanceof SyntaxError) {
      notifyGenerationError('生成接口返回的格式有误。')
    } else if (error instanceof TypeError) {
      notifyGenerationError('无法连接生成接口，请检查地址和服务商的跨域设置。', '连接失败')
    } else {
      const message = error instanceof Error ? error.message : '生成失败，请稍后重试。'
      const title = message.includes('安全审核拦截') ? '触发安全审核'
        : message.includes('鉴权失败') ? '接口鉴权失败' : '生成失败'
      notifyGenerationError(message, title)
    }
  } finally {
    if (generationRequest === controller) {
      generationRequest = undefined
      generating.value = false
      stopElapsedTimer()
    }
  }
}

/** 触发浏览器下载当前预览的生成结果图 */
function downloadGenerated() {
  if (!generated.value?.download) return
  const link = document.createElement('a')
  link.href = generated.value.src
  link.download = generated.value.download
  link.click()
}
</script>

<template>
  <section class="reference-workspace studio-workspace">
    <h1 class="sr-only">{{ referenceStudioLink.label }}</h1>
    <UiCard class="reference-studio-nav">
      <ReferenceNavigation />
    </UiCard>

    <div class="studio-shell">
      <!-- 左栏：配方控制区（参考图 + 参数 + 提示词 + 吸底生成操作栏） -->
      <div class="studio-controls">
        <UiCard class="studio-section">
          <div class="studio-section-header flex-wrap">
            <div class="flex items-center gap-2">
              <h2>参考配方</h2>
              <UiBadge variant="secondary" class="h-5 px-2 text-[11px] font-semibold tabular-nums text-primary">
                {{ selected.length }} / 3
              </UiBadge>
            </div>
            <div class="flex flex-wrap items-center gap-1.5">
              <UiButton type="button" size="sm" variant="ghost" class="h-7 gap-1 px-2 text-xs text-muted-foreground hover:text-foreground"
                        :disabled="randomizing || generating" title="一键随机搭配人像、服装与姿势" @click="randomizeAll">
                <Shuffle class="size-3.5" :class="{ 'animate-spin': randomizing }" aria-hidden="true" /> 随机搭配
              </UiButton>
              <UiButton type="button" size="sm" variant="secondary"
                        class="h-7 gap-1 bg-accent px-2.5 text-xs font-medium text-primary hover:bg-accent/80"
                        @click="openFavorites()">
                <Bookmark class="size-3.5" :fill="savedCount > 0 ? 'currentColor' : 'none'" aria-hidden="true" />
                我的收藏
                <span v-if="savedCount" class="tabular-nums opacity-80">({{ savedCount }})</span>
              </UiButton>
              <UiButton type="button" size="sm" variant="outline" class="h-7 gap-1 px-2 text-xs"
                        :disabled="!selected.length || !favReady || favBusy" @click="openSaveRecipe">
                <BookmarkPlus class="size-3.5" aria-hidden="true" /> 收藏组合
              </UiButton>
              <UiButton v-if="selected.length" type="button" size="sm" variant="ghost"
                        class="h-7 gap-1 px-1.5 text-xs text-muted-foreground hover:text-destructive"
                        :disabled="generating" title="清空当前全部参考槽位" @click="handleClearAll">
                <Trash2 class="size-3.5" aria-hidden="true" />
                <span class="hidden sm:inline">清空</span>
              </UiButton>
            </div>
          </div>

          <div class="studio-slots-grid" :aria-busy="status === 'pending'">
            <div v-for="section in sections" :key="section.key" class="studio-slot-card"
                 :data-filled="Boolean(section.image)">
              <InspiraGlowBorder v-if="section.image" class="studio-slot-glow" :border-radius="10" :border-width="1.5"
                                 :duration="3.2" randomize />

              <!-- 槽位顶栏：状态点 + 槽位名 + 唯一收藏书签按钮（与全站收藏图标完全一致） -->
              <div class="studio-slot-head">
                <div class="flex min-w-0 items-center gap-1.5">
                  <span class="studio-slot-dot" :data-filled="Boolean(section.image)" aria-hidden="true" />
                  <span class="studio-slot-name">{{ section.short }}</span>
                </div>
                <UiButton v-if="section.item && section.image" type="button" variant="ghost" size="icon"
                          class="size-6 rounded-full [&_svg]:size-3.5"
                          :class="isFavorited(section.item.id) ? 'text-primary hover:bg-accent hover:text-primary' : 'text-muted-foreground hover:text-primary'"
                          :disabled="!favReady || favBusy" :aria-pressed="isFavorited(section.item.id)"
                          :aria-label="(isFavorited(section.item.id) ? '取消收藏' : '收藏') + section.short"
                          :title="isFavorited(section.item.id) ? '已收藏（点击取消）' : '加入收藏'"
                          @click="toggleSlotFavorite(section.item, section.image.url)">
                  <Bookmark :fill="isFavorited(section.item.id) ? 'currentColor' : 'none'" aria-hidden="true" />
                </UiButton>
              </div>

              <!-- 槽位主体预览区 + 统一悬浮操作浮层 -->
              <div class="studio-slot-media" :data-kind="section.key" :data-filled="Boolean(section.image)">
                <template v-if="section.image && section.item">
                  <img :src="section.image.thumbnailUrl || section.image.url"
                       :alt="section.image.alt || section.item.title || section.short"
                       :class="section.key === 'portrait' ? 'object-cover object-top' : 'object-contain p-1.5'"
                       referrerpolicy="no-referrer">

                  <!-- 桌面端悬浮 / 聚焦统一操作浮层：收藏选 / 随机换 / 逛图库 / 移除 -->
                  <div class="studio-slot-overlay" role="group" :aria-label="`${section.short}槽位快捷操作`">
                    <button type="button" class="studio-slot-action" :disabled="generating"
                            @click="openFavorites(section.key)">
                      <Bookmark class="size-3" :fill="favCountFor(section.key) > 0 ? 'currentColor' : 'none'" aria-hidden="true" />
                      从收藏选
                    </button>
                    <button type="button" class="studio-slot-action" :disabled="randomizing || generating"
                            @click="replaceReference(section.key)">
                      <RefreshCw class="size-3" :class="{ 'animate-spin': randomizing }" aria-hidden="true" />
                      随机换
                    </button>
                    <NuxtLink :to="'/references/' + section.key" class="studio-slot-action">
                      <Layers3 class="size-3" aria-hidden="true" />
                      逛图库
                    </NuxtLink>
                    <button type="button" class="studio-slot-action studio-slot-action-danger" :disabled="generating"
                            @click="remove(section.key)">
                      <X class="size-3" aria-hidden="true" />
                      移除
                    </button>
                  </div>
                </template>

                <!-- 空槽位引导状态 -->
                <div v-else class="studio-slot-empty">
                  <div class="grid w-full justify-items-center gap-1.5 px-1.5">
                    <UiButton v-if="favCountFor(section.key)" type="button" variant="secondary" size="sm"
                              class="h-7 w-full max-w-[132px] gap-1 bg-accent px-2 text-xs font-medium text-primary hover:bg-accent/80 [&_svg]:size-3"
                              @click="openFavorites(section.key)">
                      <Bookmark fill="currentColor" aria-hidden="true" />
                      收藏选 ({{ favCountFor(section.key) }})
                    </UiButton>
                    <UiButton :to="'/references/' + section.key" variant="outline" size="sm"
                              class="h-7 w-full max-w-[132px] gap-1 px-2 text-xs [&_svg]:size-3">
                      <Plus aria-hidden="true" /> 逛{{ section.short }}库
                    </UiButton>
                    <UiButton type="button" variant="ghost" size="sm"
                              class="h-6 gap-1 px-2 text-[11px] text-muted-foreground hover:text-foreground [&_svg]:size-3"
                              :disabled="randomizing || generating" @click="replaceReference(section.key)">
                      <Shuffle aria-hidden="true" /> 随机一张
                    </UiButton>
                  </div>
                </div>
              </div>

              <!-- 槽位底栏：清爽完整标题（触屏设备自动显示紧凑操作行） -->
              <div v-if="section.item" class="studio-slot-foot">
                <span class="studio-slot-title" :title="section.item.title">{{ section.item.title }}</span>
                <div class="studio-slot-touch-actions" role="group" :aria-label="`${section.short}快捷操作`">
                  <UiButton type="button" variant="ghost" size="icon" class="size-6 text-muted-foreground [&_svg]:size-3"
                            :disabled="generating" :aria-label="`从收藏选${section.short}`" @click="openFavorites(section.key)">
                    <Bookmark :fill="favCountFor(section.key) > 0 ? 'currentColor' : 'none'" aria-hidden="true" />
                  </UiButton>
                  <UiButton type="button" variant="ghost" size="icon" class="size-6 text-muted-foreground [&_svg]:size-3"
                            :disabled="randomizing || generating" :aria-label="`随机换${section.short}`" @click="replaceReference(section.key)">
                    <RefreshCw :class="{ 'animate-spin': randomizing }" aria-hidden="true" />
                  </UiButton>
                  <UiButton :to="'/references/' + section.key" variant="ghost" size="icon"
                            class="size-6 text-muted-foreground [&_svg]:size-3" :aria-label="`逛${section.short}图库`">
                    <Layers3 aria-hidden="true" />
                  </UiButton>
                  <UiButton type="button" variant="ghost" size="icon" class="size-6 text-muted-foreground hover:text-destructive [&_svg]:size-3"
                            :disabled="generating" :aria-label="`移除${section.short}`" @click="remove(section.key)">
                    <X aria-hidden="true" />
                  </UiButton>
                </div>
              </div>
            </div>
          </div>
        </UiCard>

        <UiCard class="studio-section">
          <div class="studio-section-header">
            <div class="flex flex-wrap items-center gap-2">
              <h2>模型与参数</h2>
              <UiBadge v-if="!apiReady" variant="outline" class="h-5 px-1.5 text-[11px] font-normal text-muted-foreground">未配置</UiBadge>
              <UiBadge v-else-if="missingKey" variant="outline" class="h-5 border-amber-500/40 px-1.5 text-[11px] font-normal text-amber-600 dark:text-amber-400">未填密钥</UiBadge>
              <button v-else-if="activeProvider !== 'comfy'" type="button"
                      class="studio-security-pill"
                      :title="proxy ? '通过官方域名无日志代理转发，密钥绝不入库（点击管理密钥）' : '浏览器直连服务商官方接口，站点服务器不接触密钥（点击管理密钥）'"
                      @click="openApiConfig">
                <ShieldCheck class="size-3" aria-hidden="true" />
                {{ keyPersistence === 'memory' ? '纯内存暂存' : (proxy ? '无日志代理 · 不入库' : '直连官方 · 仅存本地') }}
              </button>
            </div>
            <UiButton type="button" size="sm"
                      :variant="!apiReady || missingKey ? 'secondary' : 'ghost'"
                      class="h-7 gap-1 px-2.5 text-xs"
                      :class="{ 'bg-accent font-medium text-primary hover:bg-accent/80': !apiReady || missingKey }"
                      :disabled="generating"
                      @click="openApiConfig">
              <KeyRound class="size-3.5" aria-hidden="true" />
              {{ !apiReady || missingKey ? '配置 API / 密钥' : 'API / 密钥配置' }}
            </UiButton>
          </div>
          <div class="studio-params-grid">
            <div class="studio-param-provider grid min-w-0 gap-1">
              <span class="text-xs text-muted-foreground">服务商</span>
              <UiSelect :model-value="activeProvider" :options="providerOptions" label="服务商" class="w-full"
                        :disabled="generating" @update:model-value="selectProvider" />
            </div>
            <div v-if="activeProvider !== 'comfy'" class="studio-param-model grid min-w-0 gap-1">
              <span class="text-xs text-muted-foreground">模型 ID</span>
              <UiSelect :model-value="apiModel" :options="modelOptions" label="模型 ID" class="w-full"
                        :disabled="generating" @update:model-value="selectModel" />
            </div>
            <div v-else class="studio-param-model grid min-w-0 gap-1">
              <span class="text-xs text-muted-foreground">工作流</span>
              <div class="flex h-9 items-center rounded-md border border-border bg-background px-3 text-sm">
                {{ apiSettings.workflow ? '已载入' : '未配置' }}
              </div>
            </div>
            <div class="studio-param-style grid min-w-0 gap-1">
              <span class="text-xs text-muted-foreground">画风预设</span>
              <UiSelect :model-value="styleKey" :options="styleOptions" label="画风预设" class="w-full"
                        :disabled="generating" @update:model-value="selectStyle" />
            </div>
          </div>

          <button v-if="!apiReady || missingKey" type="button"
                  class="studio-inline-alert w-full cursor-pointer text-left"
                  :disabled="generating"
                  @click="openApiConfig">
            <AlertCircle class="size-4 shrink-0 text-amber-600 dark:text-amber-400" aria-hidden="true" />
            <span class="min-w-0 flex-1 text-xs">
              {{ !apiReady ? `当前「${imageProviders[activeProvider].label}」尚未完成接口配置` : `当前「${imageProviders[activeProvider].label}」尚未填写 API Key` }}
            </span>
            <span class="shrink-0 text-xs font-semibold text-primary">立即配置 →</span>
          </button>
        </UiCard>

        <UiCard class="studio-section studio-prompt-card">
          <div class="studio-section-header">
            <div class="flex items-center gap-2">
              <h2>配方提示词</h2>
              <UiBadge v-if="custom && !customNeedsReview" variant="secondary" class="h-5 px-1.5 text-[10px] font-normal">已手动微调</UiBadge>
            </div>
            <div class="flex items-center gap-1">
              <UiButton v-if="custom" type="button" size="sm" variant="ghost"
                        class="h-7 px-2 text-xs" :class="{ 'text-primary': customNeedsReview }"
                        :disabled="generating" @click="custom = undefined">恢复默认</UiButton>
              <UiButton type="button" size="sm" variant="ghost" class="h-7 gap-1 px-2 text-xs"
                        :disabled="!canCopyPrompt" @click="copy(prompt.trim())">
                <Copy class="size-3" aria-hidden="true" /> 复制
              </UiButton>
              <UiButton type="button" size="sm" variant="ghost" class="h-7 px-2 text-xs"
                        :disabled="!canCopyPrompt || !selected.length" @click="copyRecipe">复制配方</UiButton>
            </div>
          </div>

          <!-- 手动提示词与最新参考图不同步时的明确内联提醒 -->
          <div v-if="customNeedsReview" class="studio-prompt-sync-banner" role="status">
            <AlertCircle class="size-3.5 shrink-0 text-amber-600 dark:text-amber-400" aria-hidden="true" />
            <span class="min-w-0 flex-1 text-xs">参考图已更新，当前仍保留你的手动提示词。</span>
            <UiButton type="button" size="sm" variant="outline" class="h-6 px-2 text-[11px]"
                      :disabled="generating" @click="custom = undefined">
              一键同步新配方
            </UiButton>
          </div>

          <UiTextarea v-model="prompt" rows="6" class="studio-prompt-editor" aria-label="配方提示词" :disabled="generating"
                      placeholder="选择素材后自动整理提示词，也可以直接编辑。" />
        </UiCard>

        <!-- 吸底主生成 CTA 栏（结合 InspiraShimmerButton 流光按钮效果） -->
        <div class="studio-sticky-cta" :aria-busy="generating">
          <InspiraShimmerButton type="button"
                                border-radius="10px"
                                background="var(--primary)"
                                shimmer-color="rgba(255, 255, 255, 0.85)"
                                shimmer-size="0.08em"
                                shimmer-duration="2.8s"
                                class="studio-generate-btn flex-1 gap-2 px-4 py-2.5 text-sm font-semibold text-primary-foreground shadow-sm disabled:cursor-not-allowed disabled:opacity-65"
                                :disabled="generationBusy"
                                @click="generate">
            <LoaderCircle v-if="generating" class="size-4 animate-spin" aria-hidden="true" />
            <Sparkles v-else class="size-4" aria-hidden="true" />
            <span>{{ generating ? `正在生成角色图 (${elapsedSeconds}s)` : '生成角色图' }}</span>
            <span v-if="!generating && selected.length" class="rounded-full bg-white/20 px-1.5 py-0.5 text-[11px] font-medium tabular-nums">
              {{ selected.length }}/3
            </span>
          </InspiraShimmerButton>
          <UiButton v-if="generating" type="button" variant="outline" class="h-10 shrink-0 px-3.5" @click="cancelGeneration">
            <Square class="size-3" aria-hidden="true" /> 取消
          </UiButton>
        </div>
      </div>

      <!-- 右栏：首屏成图主舞台 -->
      <UiCard ref="stageRef" class="studio-stage" :aria-busy="generating">
        <InspiraBorderBeam v-if="generating" :size="300" :duration="4.5" :border-width="2"
                           color-from="#5551b7" color-to="#a855f7" />
        <header class="studio-stage-header">
          <div class="flex min-w-0 flex-wrap items-center gap-2">
            <h2>成图舞台</h2>
            <template v-if="generated">
              <UiBadge variant="secondary" class="max-w-[165px] justify-start font-normal" :title="generated.providerLabel">
                <span class="truncate">{{ generated.providerLabel }}</span>
              </UiBadge>
              <UiBadge variant="outline" class="font-normal">{{ generated.styleLabel }}</UiBadge>
              <span class="hidden text-xs tabular-nums text-muted-foreground 2xl:inline">{{ generated.createdAt }}</span>
            </template>
          </div>
          <div v-if="generated" class="flex shrink-0 items-center gap-1.5">
            <UiButton type="button" size="sm" variant="outline" class="h-8 gap-1 px-2.5" @click="previewOpen = true">
              <Maximize2 class="size-3.5" aria-hidden="true" /> 放大
            </UiButton>
            <UiButton type="button" size="sm" variant="outline" class="h-8 gap-1 px-2.5" :disabled="generationBusy" @click="generate">
              <RefreshCw class="size-3.5" aria-hidden="true" /> 再生成
            </UiButton>
            <UiButton v-if="generated.download" type="button" size="sm" class="h-8 gap-1 px-2.5" @click="downloadGenerated">
              <Download class="size-3.5" aria-hidden="true" /> 下载
            </UiButton>
            <UiButton v-else :to="generated.src" external target="_blank" rel="noopener noreferrer" size="sm" class="h-8 gap-1 px-2.5">
              <ExternalLink class="size-3.5" aria-hidden="true" /> 打开原图
            </UiButton>
          </div>
        </header>

        <div class="studio-stage-canvas">
          <button v-if="generated" type="button" class="studio-stage-figure" aria-label="点击放大查看生成的角色图" @click="previewOpen = true">
            <img :src="generated.src" alt="生成的角色图" referrerpolicy="no-referrer"
                 @load="handleStageImageLoad"
                 @error="notifyGenerationError('接口已返回结果，图片加载失败，请重试或点击打开原图。', '图片加载失败')">
          </button>

          <div v-else-if="!generating" class="studio-stage-empty">
            <span class="studio-stage-empty-icon" aria-hidden="true"><Sparkles class="size-6" /></span>
            <h3>准备合成你的专属角色</h3>
            <p>在左侧挑选人像、服装与姿势，或点击下方状态胶囊直达收藏与图库，生成结果将在此实时展示。</p>
            <div class="studio-stage-checklist" role="group" aria-label="参考图准备状态">
              <button v-for="section in sections" :key="section.key" type="button"
                      class="studio-stage-check" :data-ready="Boolean(section.image)"
                      :title="favCountFor(section.key) > 0 ? `从收藏选择${section.short}` : `前往${section.navLabel}挑选`"
                      @click="handleStageSlotClick(section.key)">
                <Check v-if="section.image" class="size-3" aria-hidden="true" />
                <Plus v-else class="size-3" aria-hidden="true" />
                {{ section.short }}{{ section.image ? '已选' : '未选' }}
              </button>
            </div>
            <div v-if="!selected.length" class="mt-2 flex flex-wrap items-center justify-center gap-2">
              <UiButton v-if="savedCount" type="button" size="sm" variant="secondary"
                        class="h-8 gap-1.5 bg-accent px-3 text-xs text-primary hover:bg-accent/80"
                        @click="openFavorites()">
                <Bookmark class="size-3.5" fill="currentColor" aria-hidden="true" /> 从收藏快速搭配
              </UiButton>
              <UiButton type="button" size="sm" variant="outline" class="h-8 gap-1.5 px-3 text-xs"
                        :disabled="randomizing" @click="randomizeAll">
                <Shuffle class="size-3.5" :class="{ 'animate-spin': randomizing }" aria-hidden="true" /> 随机搭配试试
              </UiButton>
            </div>
          </div>

          <div v-if="generating" class="studio-stage-loading" role="status">
            <div class="studio-stage-loading-card">
              <LoaderCircle class="size-7 animate-spin text-primary" aria-hidden="true" />
              <p class="text-sm font-semibold text-foreground">正在合成角色图…</p>
              <p class="text-xs tabular-nums text-muted-foreground">已用时 {{ elapsedSeconds }} 秒 · {{ imageProviders[activeProvider].label }}</p>
              <UiButton type="button" size="sm" variant="outline" class="mt-1" @click="cancelGeneration">
                <Square class="size-3" aria-hidden="true" /> 取消生成
              </UiButton>
            </div>
          </div>
        </div>

        <footer v-if="history.length" class="studio-stage-footer">
          <span class="text-xs font-medium text-muted-foreground">本次生成 ({{ history.length }})</span>
          <div class="studio-history-strip" role="group" aria-label="本次生成历史">
            <button v-for="(entry, index) in history" :key="entry.id" type="button"
                    class="studio-history-thumb"
                    :data-active="entry.id === generated?.id"
                    :aria-pressed="entry.id === generated?.id"
                    :aria-label="`查看第 ${history.length - index} 张生成结果（${entry.createdAt}）`"
                    @click="activeHistoryId = entry.id">
              <img :src="entry.src" alt="" referrerpolicy="no-referrer">
              <span v-if="entry.id === generated?.id" class="image-picker-check" aria-hidden="true"><Check /></span>
            </button>
          </div>
        </footer>
      </UiCard>
    </div>

    <UiDialog v-model:open="saveRecipeOpen" title="收藏角色组合" description="保存当前已选的人像、服装、姿势、画风预设与提示词，下次可一键套用">
      <form :id="saveRecipeFormId" class="mt-4 grid gap-3" @submit.prevent="confirmSaveRecipe">
        <ShadcnLabel class="grid gap-1.5">组合名称
          <UiInput v-model="recipeName" maxlength="120" required placeholder="例如：黑夹克写实人像 · 手指镜头" />
        </ShadcnLabel>
        <p class="text-xs text-muted-foreground">
          包含：{{ sections.filter(s => s.item).map(s => s.short).join(' + ') }} · {{ style.label }}
          <template v-if="custom"> · 含自定义提示词</template>
        </p>
      </form>
      <template #footer>
        <UiButton type="button" variant="outline" :disabled="favBusy" @click="saveRecipeOpen = false">取消</UiButton>
        <UiButton type="submit" :form="saveRecipeFormId" :disabled="favBusy || !recipeName.trim()">{{ favBusy ? '保存中…' : '保存组合' }}</UiButton>
      </template>
    </UiDialog>

    <StudioFavoritesDialog v-model:open="favoritesOpen" :initial-tab="favoritesTab"
                           @pick-reference="handlePickFromFavorites" @apply-recipe="handleApplyRecipe" />

    <StudioApiConfigDialog v-model:open="apiConfigOpen" :initial-provider="activeProvider"
                           @saved="handleApiConfigSaved" />

    <UiDialog v-model:open="previewOpen" :title="generated ? `生成结果 · ${generated.createdAt}` : '生成结果预览'"
              description="滚轮或双指缩放查看生成细节" wide panel-class="reference-preview-dialog studio-lightbox-dialog"
              :panel-style="{ '--studio-lightbox-ratio': String(lightboxRatio) }">
      <div v-if="generated" class="studio-lightbox-body">
        <ReferenceImageViewer :src="generated.src" alt="生成的角色图" fill
                              :can-previous="activeHistoryIndex > 0"
                              :can-next="activeHistoryIndex >= 0 && activeHistoryIndex < history.length - 1"
                              @size="setLightboxRatio"
                              @step="stepHistory" />
      </div>
    </UiDialog>
  </section>
</template>

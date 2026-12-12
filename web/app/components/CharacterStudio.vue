<script setup lang="ts">
import {
  AlertCircle,
  Bookmark,
  BookMarked,
  BookmarkPlus,
  Check,
  Copy,
  Download,
  ExternalLink,
  ImagePlus,
  KeyRound,
  LayoutGrid,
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
  Upload,
  WandSparkles,
  X,
} from '@lucide/vue'
import type { ComponentPublicInstance } from 'vue'
import { useToastManager } from 'reka-ui'
import { imageProviderModelOptions, imageProviders, isHostedReferenceImage, isImageProvider, type ImageProvider } from '#shared/utils/imageProviders'
import type { StudioBaseImageSource } from '~/components/StudioBaseImageDialog.vue'
import type { StudioFavoritesTab } from '~/components/StudioFavoritesDialog.vue'
import type { ReferenceImage, ReferenceItem, ReferenceLibrary, SavedCharacterRecipe } from '~/types/reference'
import type { AdminStudioImageProfile, StudioGeneratedImage } from '~/types/studio'
import type { CharacterExpression, CharacterStyle } from '~/utils/characterPrompt'
import type { StudioReferenceRole } from '~/utils/imageGeneration'
import type { LocalReferenceUpload } from '~/utils/localReferenceImage'
import { fitStudioImage, studioAspectOptions, studioImageDimensions, studioResolutionPresets } from '~/utils/studioImageSize'

/**
 * AI 角色合成台页面（/references/studio）。
 * 桌面端采用「50:50 左配方控制栏 + 右首屏成图主舞台」双栏工作台布局：
 * - 左侧集成三槽参考配方（支持统一悬浮操作浮层、连续收藏挑选、随机搭配与清空）、模型参数配置、配方提示词与吸底生成按钮；
 * - 右侧为成图主舞台，支持流光生成态、交互式空态引导、会话历史对比与高清缩放预览。
 */
const props = defineProps<{ admin?: boolean }>()
defineSlots<{ 'result-actions'?: (props: { result: StudioGeneratedImage; optimizingPrompt: boolean }) => unknown }>()
const {
  slots, baseImage, itemCache, remember, safe, pendingCustomPrompt,
  add: pickSlot, setLocalSlot, setBaseImage, setSafe, remove, clear: clearSlots, applySavedRecipe, randomizing, randomize,
} = useReferenceRecipe()
const rollingTarget = ref<ReferenceLibrary | 'all' | null>(null)
const uploadInputRef = useTemplateRef<HTMLInputElement>('uploadInputRef')
const uploadTarget = ref<StudioReferenceRole>('base')
const basePickerOpen = ref(false)
const basePickerSource = ref<StudioBaseImageSource>('gallery')
const referencePicker = ref<ReferenceLibrary>()
const dragOverTarget = ref<StudioReferenceRole | null>(null)
const hoveredTarget = ref<StudioReferenceRole | null>(null)
const focusedTarget = ref<StudioReferenceRole | null>(null)
const INTERNAL_DRAG_MIME = 'application/x-frameset-image'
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
const adminProfiles = props.admin ? useAdminRead<AdminStudioImageProfile[]>('/api/admin/settings/studio-images') : undefined
const sharedProfiles = computed(() => adminProfiles?.data.value ?? [])
const historyKey = props.admin ? 'admin-reference-studio' : 'reference-studio'
const outputAspect = useState(`${historyKey}-aspect-ratio`, () => '9:20')
const shortEdge = useState(`${historyKey}-short-edge`, () => '1080')
const outputSize = computed(() => studioImageDimensions(outputAspect.value, Number(shortEdge.value)))
const resolutionOptions = computed(() => studioResolutionPresets.map(({ shortEdge: edge, label }) => {
  const { width, height } = studioImageDimensions(outputAspect.value, edge)
  return { value: String(edge), label: `${label}（${width} × ${height}）` }
}))
const providerOverride = useState<ImageProvider | null>(`${historyKey}-provider`, () => null)
const modelOverrides = useState<Partial<Record<ImageProvider, string>>>(`${historyKey}-models`, () => ({}))
const activeProvider = computed(() => providerOverride.value
  ?? (sharedProfiles.value.some(profile => profile.provider === savedProvider.value)
    ? savedProvider.value : sharedProfiles.value[0]?.provider ?? savedProvider.value))
const providerOptions = (Object.keys(imageProviders) as ImageProvider[])
  .map(value => ({ value, label: imageProviders[value].label }))
const sharedProfile = computed(() => sharedProfiles.value.find(profile => profile.provider === activeProvider.value))
const activeProfile = computed(() => ({ ...profileFor(activeProvider.value), ...sharedProfile.value }))
const modelOptions = computed(() => {
  const options: { value: string; label: string }[] = imageProviderModelOptions(activeProvider.value)
  const savedModel = activeProfile.value.model.trim()
  if (savedModel && !options.some(option => option.value === savedModel)) options.push({ value: savedModel, label: savedModel })
  return options
})
const apiSettings = computed(() => ({
  ...activeProfile.value,
  provider: activeProvider.value,
  configured: Boolean(sharedProfile.value || profiles.value[activeProvider.value]),
  model: modelOverrides.value[activeProvider.value] ?? activeProfile.value.model,
  transfer: sharedProfile.value?.endpoint === imageProviders.openai.endpoint ? 'file' as const : transfer.value,
  proxy: proxy.value,
  sharedKey: Boolean(sharedProfile.value),
}))
const { add: notify } = useToastManager()
const { settings: publicSettings, refresh: refreshPublicSettings } = usePublicSettings()
const generating = useState('reference-studio-generating', () => false)
const optimizingPrompt = ref(false)
const promptOptimized = ref(false)
const history = useState<StudioGeneratedImage[]>(`${historyKey}-history`, () => [])
const activeHistoryId = useState<number | null>(`${historyKey}-active-history`, () => null)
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
const elapsedClock = computed(() => {
  const mins = Math.floor(elapsedSeconds.value / 60)
  const secs = elapsedSeconds.value % 60
  return `${String(mins).padStart(2, '0')}:${String(secs).padStart(2, '0')}`
})
const generationStageLabel = computed(() => {
  if (elapsedSeconds.value < 5) return '正在解析参考特征'
  if (elapsedSeconds.value < 15) return '正在融合穿搭与光影'
  if (elapsedSeconds.value < 28) return '正在精修五官与质感'
  return '正在完成高清出图'
})
let elapsedTimer: ReturnType<typeof setInterval> | undefined
let generationRequest: AbortController | undefined
let optimizeRequest: AbortController | undefined

/** 停止生成耗时秒表 */
function stopElapsedTimer() {
  if (elapsedTimer) clearInterval(elapsedTimer)
  elapsedTimer = undefined
}

/** 触发隐藏文件选择器，将本地图片上传到主图或指定槽位 */
function triggerUpload(target: StudioReferenceRole) {
  if (generating.value) return
  uploadTarget.value = target
  uploadInputRef.value?.click()
}

function openBasePicker(source: StudioBaseImageSource) {
  if (generating.value) return
  basePickerSource.value = source
  basePickerOpen.value = true
}

function pickBaseImage(image: LocalReferenceUpload) {
  setBaseImage(image)
  notify({ status: 'success', title: '已选为主图底图' })
}

/** 返回目标槽位的人类可读中文名 */
function roleDisplayName(target: StudioReferenceRole) {
  return target === 'base' ? '主图底图' : getReferenceLibrary(target).short
}

/** 读取并校验本地图片文件后写入主图或对应槽位（仅驻留浏览器内存） */
async function applyLocalFile(target: StudioReferenceRole, file: File, sourceLabel: '上传' | '粘贴' | '拖入' = '上传') {
  try {
    const upload = await readLocalReferenceFile(file)
    if (target === 'base') {
      setBaseImage(upload)
      notify({
        status: 'success',
        title: `已${sourceLabel}为主图底图`,
        description: '将保留原图主体与场景，按已选槽位做局部替换（仅本地读取）。',
        duration: 4200,
      })
    } else {
      setLocalSlot(target, upload)
      notify({ status: 'success', title: `已${sourceLabel}到本地${getReferenceLibrary(target).short}` })
    }
  } catch (error) {
    notify({
      status: 'error',
      title: '图片读取失败',
      description: error instanceof Error ? error.message : '请重新选择 PNG、JPG 或 WebP 图片。',
      duration: 5000,
    })
  }
}

/** 将内部图片地址（Data URL / Blob / 站内或托管图 URL）转为本地 File 后写入目标槽位 */
async function applyImageUrlToTarget(
  target: StudioReferenceRole,
  rawUrl: string,
  name = '拖拽图片',
  sourceLabel: '粘贴' | '拖入' = '拖入',
) {
  const trimmed = rawUrl.trim()
  if (!trimmed) return false
  try {
    let fetchUrl = trimmed
    if (!trimmed.startsWith('data:image/') && !trimmed.startsWith('blob:')) {
      const parsed = new URL(trimmed, window.location.origin)
      if (isHostedReferenceImage(parsed)) {
        fetchUrl = `/api/studio/reference-image?url=${encodeURIComponent(parsed.href)}`
      } else if (parsed.protocol !== 'https:' && parsed.origin !== window.location.origin) {
        return false
      }
    }
    const response = await fetch(fetchUrl)
    if (!response.ok) throw new Error('无法拉取该图片')
    const blob = await response.blob()
    const mime = blob.type.toLowerCase()
    const normalizedType = mime === 'image/png' || mime === 'image/jpeg' || mime === 'image/webp' ? mime : 'image/png'
    const ext = normalizedType === 'image/jpeg' ? 'jpg' : normalizedType === 'image/webp' ? 'webp' : 'png'
    const file = new File([blob], `${name}.${ext}`, { type: normalizedType })
    await applyLocalFile(target, file, sourceLabel)
    return true
  } catch {
    notify({
      status: 'default',
      title: '该网页图片受跨域限制',
      description: `请先右键「复制图片」，再将鼠标移到「${roleDisplayName(target)}」区域按 Ctrl+V 粘贴。`,
      duration: 5500,
    })
    return false
  }
}

/** 从拖拽 HTML 片段中提取 <img src="..."> 地址 */
function extractImageUrlFromHtml(html: string): string | null {
  const match = html.match(/<img[^>]+src=["']([^"']+)["']/i)
  return match?.[1]?.replace(/&amp;/g, '&') ?? null
}

/** 开始拖拽页面内已有图片（成图舞台、主图或槽位图）到其他槽位 */
function startInternalImageDrag(event: DragEvent, src: string, name: string, fromRole?: StudioReferenceRole) {
  if (generating.value || !event.dataTransfer || !src) return
  event.dataTransfer.effectAllowed = 'copy'
  event.dataTransfer.setData(INTERNAL_DRAG_MIME, JSON.stringify({ src, name, fromRole }))
  event.dataTransfer.setData('text/uri-list', src)
}

function handleFileInput(event: Event) {
  const input = event.target as HTMLInputElement
  const file = input.files?.[0]
  input.value = ''
  if (file) void applyLocalFile(uploadTarget.value, file, '上传')
}

function handleDragOver(target: StudioReferenceRole, event: DragEvent) {
  if (generating.value) return
  if (event.dataTransfer) event.dataTransfer.dropEffect = 'copy'
  dragOverTarget.value = target
}

function handleDragLeave(target: StudioReferenceRole, event: DragEvent) {
  const current = event.currentTarget as HTMLElement | null
  const related = event.relatedTarget as Node | null
  if (current && related && current.contains(related)) return
  if (dragOverTarget.value === target) dragOverTarget.value = null
}

function handleSlotFocusOut(target: StudioReferenceRole, event: FocusEvent) {
  const current = event.currentTarget as HTMLElement | null
  const related = event.relatedTarget as Node | null
  if (current && related && current.contains(related)) return
  if (focusedTarget.value === target) focusedTarget.value = null
}

function handleDrop(target: StudioReferenceRole, event: DragEvent) {
  dragOverTarget.value = null
  if (generating.value) return
  const dt = event.dataTransfer
  if (!dt) return

  // 1. 页面内图片互拖（如右侧成图拖进主图/人像，或槽位之间互相复用）
  const internalRaw = dt.getData(INTERNAL_DRAG_MIME)
  if (internalRaw) {
    try {
      const parsed = JSON.parse(internalRaw) as { src?: string; name?: string; fromRole?: StudioReferenceRole }
      if (parsed.fromRole === target) return
      if (parsed.src) {
        void applyImageUrlToTarget(target, parsed.src, parsed.name || '参考图', '拖入')
        return
      }
    } catch {
      // 忽略畸形内部载荷，继续走通用文件/URL 识别
    }
  }

  // 2. 本地文件拖拽（资源管理器 / 桌面 / 聊天软件）
  const files = dt.files
  const file = files ? Array.from(files).find(item => item.type.startsWith('image/')) ?? files[0] : undefined
  if (file) {
    void applyLocalFile(target, file, '拖入')
    return
  }

  // 3. 浏览器网页图片拖拽（text/uri-list 或 text/html 中的 <img src>）
  const uriList = dt.getData('text/uri-list')
  const firstUri = uriList
    ?.split(/\r?\n/)
    .map(line => line.trim())
    .find(line => line && !line.startsWith('#'))
  const htmlSrc = !firstUri ? extractImageUrlFromHtml(dt.getData('text/html') || '') : null
  const imageUrl = firstUri || htmlSrc
  if (imageUrl) {
    void applyImageUrlToTarget(target, imageUrl, '网页图片', '拖入')
  }
}

/**
 * 支持在非输入态下按 Ctrl+V 直接粘贴图片到对应区域：
 * 优先落入当前鼠标悬停或点击聚焦的槽位（人像 / 服装 / 姿势 / 主图底图），未指向槽位时默认落入主图底图。
 */
function handlePasteImage(event: ClipboardEvent) {
  if (generating.value || referencePicker.value || favoritesOpen.value || apiConfigOpen.value || saveRecipeOpen.value || previewOpen.value) return
  const active = document.activeElement as HTMLElement | null
  if (active && (active.tagName === 'INPUT' || active.tagName === 'TEXTAREA' || active.isContentEditable)) return
  const items = event.clipboardData?.items
  if (!items) return
  const target: StudioReferenceRole = hoveredTarget.value ?? focusedTarget.value ?? 'base'
  const imageItem = Array.from(items).find(item => item.kind === 'file' && item.type.startsWith('image/'))
  const file = imageItem?.getAsFile()
  if (file) {
    event.preventDefault()
    void applyLocalFile(target, file, '粘贴')
    return
  }
  const plain = event.clipboardData?.getData('text/plain')?.trim() ?? ''
  if (plain.startsWith('data:image/')) {
    event.preventDefault()
    void applyImageUrlToTarget(target, plain, '粘贴图片', '粘贴')
  }
}

onMounted(() => {
  window.addEventListener('paste', handlePasteImage)
  void refreshPublicSettings()
})

onBeforeUnmount(() => {
  window.removeEventListener('paste', handlePasteImage)
  generationRequest?.abort()
  generationRequest = undefined
  optimizeRequest?.abort()
  optimizeRequest = undefined
  generating.value = false
  optimizingPrompt.value = false
  stopElapsedTimer()
})
const { data: picked, status } = useLazyAsyncData('reference-studio-selection', async (_app, { signal }) => {
  const entries = await Promise.allSettled(studioLibraries.map(async library => {
    const slot = slots.value[library.key]
    if (!slot || slot.local) return null
    const cached = itemCache.value[slot.id]
    if (cached && (!safe.value || !cached.sensitive)) return cached
    const fetched = await $fetch<ReferenceItem>('/api/v1/references/' + slot.id, { query: { safe: safe.value }, signal })
    if (fetched) remember(fetched)
    return fetched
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
  if (!slot) return { ...library, item: null, image: null, isLocal: false }
  if (slot.local) {
    const localImage: ReferenceImage = {
      url: slot.local.dataUrl,
      thumbnailUrl: slot.local.dataUrl,
      alt: slot.local.name,
      view: null,
      variant: 'reference',
    }
    const localItem: ReferenceItem = {
      id: slot.id,
      library: library.key,
      externalId: String(slot.id),
      title: slot.local.name,
      description: null,
      prompt: null,
      source: { key: 'local', name: '本地上传', url: '' },
      sensitive: false,
      published: false,
      facets: [],
      images: [localImage],
    }
    return { ...library, item: localItem, image: localImage, isLocal: true }
  }
  const cached = itemCache.value[slot.id]
  const loaded = picked.value?.[index]
  const item = (cached && (!safe.value || !cached.sensitive))
    ? cached
    : (loaded && loaded.id === slot.id && (!safe.value || !loaded.sensitive))
        ? loaded
        : (status.value === 'pending' && loaded && (!safe.value || !loaded.sensitive) ? loaded : null)
  if (!item) return { ...library, item: null, image: null, isLocal: false }
  return { ...library, item, image: item.images.find(image => image.url === slot.imageUrl) ?? item.images[0], isLocal: false }
}))
const visibleSlotSrc = reactive<Partial<Record<ReferenceLibrary, string>>>({})

function targetSlotSrc(section: (typeof sections.value)[number]) {
  return section.image ? (section.image.thumbnailUrl || section.image.url) : ''
}

watch(sections, (list) => {
  for (const section of list) {
    const target = targetSlotSrc(section)
    if (!target) {
      delete visibleSlotSrc[section.key]
    } else if (!visibleSlotSrc[section.key]) {
      visibleSlotSrc[section.key] = target
    }
  }
}, { immediate: true })

async function promoteSlotSrc(library: ReferenceLibrary, src: string, event: Event) {
  const img = event.currentTarget as HTMLImageElement | null
  if (img?.decode) {
    try { await img.decode() } catch { /* 解码失败时仍回退展示目标图 */ }
  }
  const current = sections.value.find(section => section.key === library)
  if (current && targetSlotSrc(current) === src) {
    visibleSlotSrc[library] = src
  }
}
const selected = computed(() => sections.value.flatMap(({ item, image, isLocal }) => item && image ? [{ item, image, isLocal }] : []))
const gallerySelected = computed(() => selected.value.filter(entry => !entry.isLocal))
const hasAnyReference = computed(() => Boolean(baseImage.value) || selected.value.length > 0)
const totalReferenceCount = computed(() => (baseImage.value ? 1 : 0) + selected.value.length)
const baseEditSummary = computed(() => {
  if (!baseImage.value) return ''
  if (!selected.value.length) return '保留原图主体与场景 · 按目标画风重绘'
  const targets = selected.value.map(entry => getReferenceLibrary(entry.item.library).short).join(' + ')
  return `保留原图底图 · 替换${targets}`
})
const synthPreviewThumbs = computed(() => {
  const list: { key: string; src: string }[] = []
  if (baseImage.value) list.push({ key: 'base', src: baseImage.value.dataUrl })
  for (const { item, image } of selected.value) {
    list.push({ key: String(item.id), src: image.thumbnailUrl || image.url })
  }
  return list.slice(0, 3)
})
const styleOptions = [...characterStylePresets]
const styleKey = useState<CharacterStyle['value']>('reference-studio-style', () => characterStylePresets[0].value)
const style = computed(() => styleOptions.find(option => option.value === styleKey.value) ?? characterStylePresets[0])
const expressionOptions = [...characterExpressionPresets]
const expressionKey = useState<CharacterExpression['value']>('reference-studio-expression', () => characterExpressionPresets[0].value)
const expression = computed(() => expressionOptions.find(option => option.value === expressionKey.value) ?? characterExpressionPresets[0])
const suggested = computed(() => buildCharacterPrompt(selected.value, style.value, baseImage.value, expression.value))
const selectionKey = computed(() => JSON.stringify({
  base: baseImage.value ? `${baseImage.value.name}:${baseImage.value.dataUrl.length}` : null,
  slots: studioLibraries.map(library => {
    const slot = slots.value[library.key]
    return slot ? { id: slot.id, imageUrl: slot.local ? null : slot.imageUrl } : null
  }),
}))
const recipeKey = computed(() => JSON.stringify([selectionKey.value, style.value.value, expression.value.value]))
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
  if (props.admin && activeProvider.value !== 'comfy') {
    return navigateTo({ path: '/admin/settings', query: { group: 'studio-images', provider: activeProvider.value } })
  }
  apiConfigOpen.value = true
}

/** 弹窗保存 API 配置后同步更新合成台当前选用的服务商与模型 */
function handleApiConfigSaved(nextProvider: ImageProvider, nextModel: string) {
  providerOverride.value = nextProvider
  if (nextModel) modelOverrides.value[nextProvider] = nextModel
}

/** 点击空舞台槽位时优先从收藏挑选，否则浏览对应参考图库。 */
function handleStageSlotClick(library: ReferenceLibrary) {
  if (favCountFor(library) > 0) {
    openFavorites(library)
  } else {
    openReferenceLibrary(library)
  }
}

function libraryLink(library: ReferenceLibrary) {
  return '/references/' + library
}

function openReferenceLibrary(library: ReferenceLibrary) {
  if (props.admin) referencePicker.value = library
  else void navigateTo(libraryLink(library))
}

function pickFromReferenceLibrary(item: ReferenceItem, image: ReferenceImage) {
  pickSlot(item, image.url)
  referencePicker.value = undefined
}

/** 按当前已选参考图标题自动拼出默认组合名称（最多 60 字符） */
function defaultRecipeName() {
  const parts = sections.value
    .filter(section => section.item && !section.isLocal)
    .map(section => section.item?.title.split(/[·・]/)[0]?.trim())
    .filter((value): value is string => Boolean(value))
  return (parts.join(' · ') || '我的角色组合').slice(0, 60)
}

/** 打开「保存当前组合」弹窗并预填建议名称 */
function openSaveRecipe() {
  if (!gallerySelected.value.length) {
    notify({
      status: 'default',
      title: '本地图片暂不支持保存到云端组合',
      description: '请至少选入一项图库素材后再收藏组合；本地图仅在当前浏览器内存使用。',
      duration: 4500,
    })
    return
  }
  recipeName.value = defaultRecipeName()
  saveRecipeOpen.value = true
}

/** 提交保存当前三槽配方、画风与手动提示词为角色组合（自动跳过本地上传图） */
async function confirmSaveRecipe() {
  const name = recipeName.value.trim()
  if (!name || !gallerySelected.value.length) return
  const portrait = sections.value.find(section => section.key === 'portrait' && !section.isLocal)
  const costume = sections.value.find(section => section.key === 'costume' && !section.isLocal)
  const pose = sections.value.find(section => section.key === 'pose' && !section.isLocal)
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
  rollingTarget.value = 'all'
  try {
    const count = await randomize()
    if (!count) notify({ status: 'error', title: '暂时没有可选参考素材' })
  } finally {
    rollingTarget.value = null
  }
}

/** 一键清空当前全部已选参考槽位与主图 */
function handleClearAll() {
  if (generating.value || !hasAnyReference.value) return
  clearSlots()
  notify({ status: 'default', title: '已清空当前配方与主图' })
}

const prompt = computed({
  get: () => custom.value?.text ?? suggested.value,
  set: text => {
    promptOptimized.value = false
    custom.value = { text, selection: selectionKey.value }
  },
})
const apiEndpoint = computed(() => normalizeImageApiEndpoint(apiSettings.value.endpoint))
const apiModel = computed(() => apiSettings.value.model.trim())
const apiReady = computed(() => apiSettings.value.configured && !!apiEndpoint.value
  && (apiSettings.value.provider === 'comfy' ? !!apiSettings.value.workflow : !!apiModel.value))
const missingKey = computed(() => apiReady.value && !apiSettings.value.sharedKey && apiSettings.value.provider !== 'comfy'
  && !keyFor(apiSettings.value.provider, apiEndpoint.value))
const hasUncachedSlot = computed(() => studioLibraries.some((library) => {
  const slot = slots.value[library.key]
  return Boolean(slot && !slot.local && !itemCache.value[slot.id])
}))
const canCopyPrompt = computed(() => !!prompt.value.trim() && !(hasUncachedSlot.value && status.value === 'pending'))
const generationBusy = computed(() => generating.value || (hasUncachedSlot.value && status.value === 'pending'))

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

/** 切换表情神态预设时原地替换“头部姿态与表情”段落，保留其余手动提示词 */
function selectExpression(value: string) {
  const next = expressionOptions.find(option => option.value === value)
  if (!next || next.value === expressionKey.value || generating.value) return
  if (custom.value?.text.trim()) {
    custom.value = { ...custom.value, text: reexpressCharacterPrompt(custom.value.text, expression.value, next) }
  }
  expressionKey.value = next.value
}

/** 为单个参考槽位随机抽取替换一张新素材 */
async function replaceReference(library: ReferenceLibrary) {
  if (randomizing.value || generating.value) return
  rollingTarget.value = library
  try {
    if (!await randomize(library)) notify({ status: 'error', title: '暂时没有可选参考素材' })
  } finally {
    rollingTarget.value = null
  }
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

/** 将当前配方写成可直接使用的文生图提示词，再次点击可取消。 */
async function optimizePrompt() {
  if (generating.value || randomizing.value) return
  if (optimizingPrompt.value) {
    optimizeRequest?.abort()
    optimizeRequest = undefined
    optimizingPrompt.value = false
    notify({ status: 'default', title: '已取消提示词优化' })
    return
  }
  const draft = prompt.value.trim()
  if (!draft) {
    notify({
      status: 'default',
      title: '请先生成或填写提示词',
      description: '选择参考素材自动生成草稿，或手动输入一段描述后再使用 AI 优化。',
      duration: 4200,
    })
    return
  }
  const optimizedSelection = selectionKey.value
  const styleLabel = style.value.label
  const expressionLabel = expression.value.label
  const ordered = orderStudioReferences(selected.value, baseImage.value, expression.value)
  const currentResult = props.admin ? generated.value : undefined
  const targetResult = currentResult && (currentResult.recipeKey
    ? currentResult.recipeKey === recipeKey.value
    : (currentResult.optimizedPrompt ?? currentResult.prompt) === draft)
    ? currentResult : undefined
  if (!publicSettings.value.promptOptimizeEnabled) {
    await refreshPublicSettings()
  }
  if (!publicSettings.value.promptOptimizeEnabled) {
    notify({
      status: 'default',
      title: 'AI 提示词优化尚未开启',
      description: props.admin ? '请在全局配置的「AI 提示词优化」中配置厂家、模型与 API Key 并启用开关。'
        : '请管理员前往「后台 → 全局配置 → AI 提示词优化」配置厂家、模型与 API Key 并启用开关。',
      duration: 5500,
    })
    return
  }

  const controller = new AbortController()
  const signal = AbortSignal.any([controller.signal, AbortSignal.timeout(90_000)])
  optimizeRequest = controller
  optimizingPrompt.value = true

  try {
    const result = await optimizeStudioPrompt({
      prompt: draft,
      styleLabel,
      expressionLabel,
      references: ordered.map(entry => ({
        role: entry.role,
        label: entry.label,
        url: entry.url,
        notes: entry.role !== 'base' && !entry.isLocal ? [
          entry.ref.item.facets.map(facet => facet.label).join('、'),
          entry.ref.image.view && referenceViewNames[entry.ref.image.view],
          entry.ref.item.description,
          entry.ref.item.prompt,
        ].filter(Boolean).join('\n') : undefined,
      })),
      signal,
    })
    if (signal.aborted) return
    custom.value = { text: result.optimizedPrompt, selection: optimizedSelection }
    promptOptimized.value = true
    if (targetResult) {
      history.value = history.value.map(entry => entry.requestId === targetResult.requestId
        ? { ...entry, optimizedPrompt: result.optimizedPrompt }
        : entry)
    }
    notify({
      status: 'success',
      title: 'AI 提示词优化完成',
      description: result.usedVision
        ? '已将可识别的画面细节写入提示词，可直接复制使用。'
        : '已根据草稿和素材说明生成纯文字提示词，复制前可核对细节。',
      duration: 4200,
    })
  } catch (error) {
    if (controller.signal.aborted) return
    if (signal.aborted) {
      notify({ status: 'error', title: 'AI 优化超时', description: '上游模型响应超时，请稍后重试。', duration: 5000 })
      return
    }
    const fetchErr = error as { data?: { detail?: string; message?: string }; statusCode?: number; message?: string }
    const detail = fetchErr?.data?.detail || fetchErr?.data?.message || (error instanceof Error ? error.message : '')
    notify({
      status: 'error',
      title: fetchErr?.statusCode === 429 ? '请求过于频繁' : 'AI 提示词优化失败',
      description: detail || '请稍后重试或联系管理员检查后台 AI 优化配置。',
      duration: 5500,
    })
  } finally {
    if (optimizeRequest === controller) {
      optimizeRequest = undefined
      optimizingPrompt.value = false
    }
  }
}

/** 恢复当前配方自动生成的默认提示词 */
function resetPromptToDefault() {
  custom.value = undefined
  promptOptimized.value = false
}

/** 一键复制当前配方提示词及按顺序排列的参考图说明（与发给生图模型的顺序完全一致） */
function copyRecipe() {
  const ordered = orderStudioReferences(selected.value, baseImage.value, expression.value)
  const references = ordered.map((entry, index) => {
    const roleLabel = entry.role === 'base' ? '人物与场景参考' : getReferenceLibrary(entry.role).short
    const loc = entry.isLocal ? '[本地上传图片，请手动附加]' : entry.url
    return `参考图 ${index + 1} · ${roleLabel} · ${entry.label}\n${loc}`
  })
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
  if (generationBusy.value || randomizing.value) return
  if (!hasAnyReference.value) {
    notify({
      status: 'default',
      title: '请先上传或选择参考图',
      description: '可上传主图/本地图，或从人像、服装、姿势中任选一项，也可点击「随机搭配」。',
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
  const requestedSize = outputSize.value
  const key = config.sharedKey ? '' : keyFor(config.provider, endpoint)
  const references: { library: StudioReferenceRole; url: string }[] = orderStudioReferences(
    selected.value,
    baseImage.value,
    expression.value,
  ).map(entry => ({ library: entry.role, url: entry.url }))
  if (requestPrompt.length > (config.provider === 'pixai' ? 10_000 : 32_000)) {
    notifyGenerationError('提示词过长，请缩短后重试。', '提示词超出长度限制')
    return
  }

  const controller = new AbortController()
  const signal = AbortSignal.any([controller.signal, AbortSignal.timeout(180_000)])
  const label = imageProviders[config.provider].label + (model ? ' · ' + model : '')
  const currentStyleLabel = style.value.label
  const generationRecipeKey = recipeKey.value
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
    const adminCsrf = config.sharedKey
      ? await $fetch<{ headerName: string; token: string }>('/api/admin/auth/csrf', { signal, retry: 0 })
      : undefined
    const original = await generateProviderImage({
      ...config, endpoint, model, key, signal, adminCsrf, outputSize: requestedSize,
    }, requestPrompt, references)
    if (original) {
      let result = original
      let fitted = true
      try {
        result = await fitStudioImage(original, requestedSize, AbortSignal.any([signal, AbortSignal.timeout(15_000)]))
      } catch {
        signal.throwIfAborted()
        fitted = false
      }
      const entry: StudioGeneratedImage = {
        ...result,
        id: Date.now(),
        requestId: crypto.randomUUID(),
        createdAt: new Date().toLocaleTimeString('zh-CN', { hour: '2-digit', minute: '2-digit', second: '2-digit' }),
        providerLabel: label,
        styleLabel: currentStyleLabel,
        model,
        prompt: requestPrompt,
        recipeKey: generationRecipeKey,
        size: fitted ? requestedSize : undefined,
      }
      history.value = [entry, ...history.value].slice(0, 8)
      activeHistoryId.value = entry.id
      if (fitted) notify({ status: 'success', title: '角色图已生成' })
      else notify({ status: 'default', title: '角色图已生成', description: '浏览器无法调整成图尺寸，已保留服务商原图。' })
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
  <section class="reference-workspace studio-workspace" :class="{ 'studio-workspace-admin': admin }">
    <h1 v-if="!admin" class="sr-only">{{ referenceStudioLink.label }}</h1>
    <UiCard v-if="!admin" class="reference-studio-nav">
      <ReferenceNavigation />
    </UiCard>

    <div class="studio-shell">
      <!-- 左栏：配方控制区（参考图 + 参数 + 提示词 + 吸底生成操作栏） -->
      <div class="studio-controls">
        <UiCard class="studio-section">
          <input ref="uploadInputRef" type="file" accept="image/png,image/jpeg,image/webp" class="sr-only"
                 aria-label="选择本地参考图片" @change="handleFileInput">
          <div class="studio-section-header flex-wrap">
            <div class="flex items-center gap-2">
              <h2>参考配方</h2>
              <UiBadge variant="secondary" class="h-5 px-2 text-[11px] font-semibold tabular-nums text-primary">
                {{ baseImage ? `主图 + ${selected.length}/3` : `${selected.length} / 3` }}
              </UiBadge>
            </div>
            <div class="flex flex-wrap items-center gap-1.5">
              <UiButton v-if="admin" type="button" size="sm" variant="outline" class="h-7 gap-1 px-2 text-xs"
                        :aria-pressed="safe" :disabled="generating" @click="setSafe(!safe)">
                <ShieldCheck class="size-3.5" aria-hidden="true" /> {{ safe ? '安全模式' : '18+ 完整模式' }}
              </UiButton>
              <UiButton type="button" size="sm" variant="ghost" class="h-7 gap-1 px-2 text-xs text-muted-foreground hover:text-foreground"
                        :disabled="generating" title="一键随机搭配人像、服装与姿势" @click="randomizeAll">
                <Shuffle class="size-3.5" :class="{ 'animate-spin': rollingTarget === 'all' }" aria-hidden="true" /> 随机搭配
              </UiButton>
              <UiButton type="button" size="sm" variant="secondary"
                        class="h-7 gap-1 bg-accent px-2.5 text-xs font-medium text-primary hover:bg-accent/80"
                        @click="openFavorites()">
                <Bookmark class="size-3.5" :fill="savedCount > 0 ? 'currentColor' : 'none'" aria-hidden="true" />
                我的收藏
                <span v-if="savedCount" class="tabular-nums opacity-80">({{ savedCount }})</span>
              </UiButton>
              <UiButton type="button" size="sm" variant="outline" class="h-7 gap-1 px-2 text-xs"
                        :disabled="!gallerySelected.length || !favReady || favBusy" @click="openSaveRecipe">
                <BookmarkPlus class="size-3.5" aria-hidden="true" /> 收藏组合
              </UiButton>
              <UiButton v-if="hasAnyReference" type="button" size="sm" variant="ghost"
                        class="h-7 gap-1 px-1.5 text-xs text-muted-foreground hover:text-destructive"
                        :disabled="generating" title="清空当前主图与全部参考槽位" @click="handleClearAll">
                <Trash2 class="size-3.5" aria-hidden="true" />
                <span class="hidden sm:inline">清空</span>
              </UiButton>
            </div>
          </div>

          <div :class="baseImage ? 'studio-base-card' : 'studio-base-drop'" tabindex="0"
               :data-drag-over="dragOverTarget === 'base'"
               :data-paste-target="hoveredTarget === 'base' || focusedTarget === 'base'"
               @mouseenter="hoveredTarget = 'base'"
               @mouseleave="hoveredTarget === 'base' && (hoveredTarget = null)"
               @focusin="focusedTarget = 'base'"
               @focusout="handleSlotFocusOut('base', $event)"
               @dragover.prevent="handleDragOver('base', $event)"
               @dragleave="handleDragLeave('base', $event)"
               @drop.prevent="handleDrop('base', $event)">
            <template v-if="admin">
              <div class="studio-slot-head">
                <span class="studio-slot-name">主图</span>
                <UiButton v-if="baseImage" type="button" variant="ghost" size="icon" class="size-6" aria-label="移除主图底图"
                          :disabled="generating" title="移除主图" @click="setBaseImage(null)">
                  <X aria-hidden="true" />
                </UiButton>
                <span v-else class="text-xs text-muted-foreground">可选</span>
              </div>
              <div class="studio-slot-media" :data-filled="Boolean(baseImage)">
                <img v-if="baseImage" :src="baseImage.dataUrl" :alt="baseImage.name" :title="baseEditSummary"
                     class="object-contain" draggable="true"
                     @dragstart="startInternalImageDrag($event, baseImage.dataUrl, baseImage.name, 'base')">
                <button v-else type="button" class="studio-upload" :disabled="generating" @click="triggerUpload('base')">
                  <ImagePlus aria-hidden="true" /> 上传主图
                  <span>支持拖拽或粘贴</span>
                </button>
              </div>
              <div class="studio-slot-foot">
                <span v-if="baseImage" class="studio-slot-title" :title="baseImage.name + ' · ' + baseEditSummary">
                  {{ baseImage.width && baseImage.height ? baseImage.width + '×' + baseImage.height : baseImage.name }}
                </span>
                <div class="studio-slot-foot-actions">
                  <UiButton v-if="baseImage" type="button" variant="ghost" size="icon" class="size-6"
                            :disabled="generating" aria-label="上传更换主图" title="上传更换" @click="triggerUpload('base')">
                    <Upload aria-hidden="true" />
                  </UiButton>
                  <UiButton type="button" variant="ghost" size="icon" class="size-6"
                            :disabled="generating" aria-haspopup="dialog" aria-label="从图库选主图" title="从图库选" @click="openBasePicker('gallery')">
                    <LayoutGrid aria-hidden="true" />
                  </UiButton>
                  <UiButton type="button" variant="ghost" size="icon" class="size-6"
                            :disabled="generating" aria-haspopup="dialog" aria-label="从收藏选主图" title="从收藏选" @click="openBasePicker('favorites')">
                    <Bookmark aria-hidden="true" />
                  </UiButton>
                </div>
              </div>
            </template>
            <template v-else>
              <template v-if="baseImage">
                <div class="studio-base-thumb">
                  <img :src="baseImage.dataUrl" :alt="baseImage.name" class="size-full object-cover object-top"
                       draggable="true"
                       @dragstart="startInternalImageDrag($event, baseImage.dataUrl, baseImage.name, 'base')">
                </div>
                <div class="min-w-0 flex-1">
                  <div class="flex items-center gap-1.5">
                    <UiBadge variant="secondary" class="h-4.5 shrink-0 px-1.5 text-[10px] font-semibold text-primary">主图底图</UiBadge>
                    <span class="truncate text-xs font-medium text-foreground" :title="baseImage.name">{{ baseImage.name }}</span>
                    <span v-if="baseImage.width && baseImage.height" class="hidden shrink-0 text-[10px] tabular-nums text-muted-foreground sm:inline">
                      {{ baseImage.width }}×{{ baseImage.height }}
                    </span>
                  </div>
                  <p class="mt-0.5 truncate text-[11px] text-muted-foreground">{{ baseEditSummary }}</p>
                </div>
              </template>
              <div v-else class="flex min-w-0 flex-1 flex-wrap items-center gap-x-2">
                <UiButton type="button" variant="ghost" size="sm" class="h-7 gap-1 px-1 text-xs [&_svg]:size-3.5"
                          :disabled="generating" @click="triggerUpload('base')">
                  <ImagePlus class="text-primary" aria-hidden="true" /> 上传主图 / 底图
                </UiButton>
                <span class="text-[11px] text-muted-foreground">支持拖拽或粘贴</span>
              </div>
              <div class="ml-auto flex flex-wrap items-center justify-end gap-1">
                <UiButton v-if="baseImage" type="button" variant="outline" size="sm" class="h-7 gap-1 px-2 text-xs [&_svg]:size-3"
                          :disabled="generating" @click="triggerUpload('base')">
                  <Upload aria-hidden="true" /> 上传更换
                </UiButton>
                <UiButton type="button" variant="outline" size="sm" class="h-7 gap-1 px-2 text-xs [&_svg]:size-3"
                          :disabled="generating" aria-haspopup="dialog" @click="openBasePicker('gallery')">
                  <LayoutGrid aria-hidden="true" /> 从图库选
                </UiButton>
                <UiButton type="button" variant="outline" size="sm" class="h-7 gap-1 px-2 text-xs [&_svg]:size-3"
                          :disabled="generating" aria-haspopup="dialog" @click="openBasePicker('favorites')">
                  <Bookmark aria-hidden="true" /> 从收藏选
                </UiButton>
                <UiButton v-if="baseImage" type="button" variant="ghost" size="icon"
                          class="size-7 text-muted-foreground hover:text-destructive [&_svg]:size-3.5"
                          :disabled="generating" aria-label="移除主图底图" title="移除主图" @click="setBaseImage(null)">
                  <X aria-hidden="true" />
                </UiButton>
              </div>
            </template>
          </div>

          <div class="studio-slots-grid" :aria-busy="status === 'pending'">
            <div v-for="section in sections" :key="section.key" class="studio-slot-card" tabindex="0"
                 :data-filled="Boolean(section.image)"
                 :data-drag-over="dragOverTarget === section.key"
                 :data-paste-target="hoveredTarget === section.key || focusedTarget === section.key"
                 @mouseenter="hoveredTarget = section.key"
                 @mouseleave="hoveredTarget === section.key && (hoveredTarget = null)"
                 @focusin="focusedTarget = section.key"
                 @focusout="handleSlotFocusOut(section.key, $event)"
                 @dragover.prevent="handleDragOver(section.key, $event)"
                 @dragleave="handleDragLeave(section.key, $event)"
                 @drop.prevent="handleDrop(section.key, $event)">
              <InspiraGlowBorder v-if="section.image && !admin" class="studio-slot-glow" :border-radius="10" :border-width="1.5"
                                 :duration="3.2" randomize />

              <!-- 槽位顶栏：状态点 + 槽位名 + 本地标识/收藏 + 移除 -->
              <div class="studio-slot-head">
                <div class="flex min-w-0 items-center gap-1.5">
                  <span class="studio-slot-dot" :data-filled="Boolean(section.image)" aria-hidden="true" />
                  <span class="studio-slot-name">{{ section.short }}</span>
                  <span v-if="section.isLocal" class="studio-slot-local-pill">本地</span>
                </div>
                <div v-if="section.item && section.image" class="flex shrink-0 items-center gap-0.5">
                  <UiButton type="button" variant="ghost" size="icon"
                            class="size-6 rounded-full text-muted-foreground hover:text-primary [&_svg]:size-3"
                            :disabled="generating" :aria-label="`上传本地${section.short}`"
                            title="点击上传本地图替换，也可直接拖拽或悬停 Ctrl+V"
                            @click="triggerUpload(section.key)">
                    <Upload aria-hidden="true" />
                  </UiButton>
                  <UiButton v-if="!section.isLocal" type="button" variant="ghost" size="icon"
                            class="size-6 rounded-full [&_svg]:size-3.5"
                            :class="isFavorited(section.item.id) ? 'text-primary hover:bg-accent hover:text-primary' : 'text-muted-foreground hover:text-primary'"
                            :disabled="!favReady || favBusy" :aria-pressed="isFavorited(section.item.id)"
                            :aria-label="(isFavorited(section.item.id) ? '取消收藏' : '收藏') + section.short"
                            :title="isFavorited(section.item.id) ? '已收藏（点击取消）' : '加入收藏'"
                            @click="toggleSlotFavorite(section.item, section.image.url)">
                    <Bookmark :fill="isFavorited(section.item.id) ? 'currentColor' : 'none'" aria-hidden="true" />
                  </UiButton>
                  <UiButton type="button" variant="ghost" size="icon"
                            class="size-6 rounded-full text-muted-foreground hover:text-destructive [&_svg]:size-3.5"
                            :disabled="generating" :aria-label="`移除${section.short}`" title="移除"
                            @click="remove(section.key)">
                    <X aria-hidden="true" />
                  </UiButton>
                </div>
              </div>

              <!-- 槽位主体预览区：双缓冲无闪烁切换，支持拖拽上传本地图 -->
              <div class="studio-slot-media" :data-kind="section.key" :data-filled="Boolean(section.image)">
                <template v-if="section.image && section.item">
                  <img v-if="visibleSlotSrc[section.key]"
                       :src="visibleSlotSrc[section.key]"
                       :alt="section.image.alt || section.item.title || section.short"
                       class="object-contain p-1"
                       draggable="true"
                       referrerpolicy="no-referrer"
                       @dragstart="startInternalImageDrag($event, section.image.url, section.item.title || section.short, section.key)">
                  <img v-if="targetSlotSrc(section) && targetSlotSrc(section) !== visibleSlotSrc[section.key]"
                       :key="targetSlotSrc(section)"
                       :src="targetSlotSrc(section)"
                       alt=""
                       aria-hidden="true"
                       class="pointer-events-none absolute inset-0 object-contain p-1 opacity-0"
                       referrerpolicy="no-referrer"
                       @load="promoteSlotSrc(section.key, targetSlotSrc(section), $event)"
                       @error="visibleSlotSrc[section.key] = targetSlotSrc(section)">
                </template>

                <!-- 空槽位引导状态（全部非必选：支持上传本地图 / 收藏选 / 逛库 / 随机） -->
                <button v-else-if="admin" type="button" class="studio-upload" :disabled="generating"
                        aria-haspopup="dialog" @click="openReferenceLibrary(section.key)">
                  <Plus aria-hidden="true" /> 选择{{ section.short }}
                  <span>支持拖拽或粘贴</span>
                </button>
                <div v-else class="studio-slot-empty">
                  <div class="grid w-full justify-items-center gap-1.5 px-1.5">
                    <UiButton type="button" variant="outline" size="sm"
                              class="h-7 w-full max-w-[132px] gap-1 px-2 text-xs [&_svg]:size-3"
                              :disabled="generating" @click="triggerUpload(section.key)">
                      <Upload aria-hidden="true" /> 上传{{ section.short }}
                    </UiButton>
                    <UiButton v-if="favCountFor(section.key)" type="button" variant="secondary" size="sm"
                              class="h-7 w-full max-w-[132px] gap-1 bg-accent px-2 text-xs font-medium text-primary hover:bg-accent/80 [&_svg]:size-3"
                              @click="openFavorites(section.key)">
                      <Bookmark fill="currentColor" aria-hidden="true" />
                      收藏选 ({{ favCountFor(section.key) }})
                    </UiButton>
                    <UiButton :to="props.admin ? undefined : libraryLink(section.key)" :type="props.admin ? 'button' : undefined"
                              variant="outline" size="sm" class="h-7 w-full max-w-[132px] gap-1 px-2 text-xs [&_svg]:size-3"
                              @click="props.admin && openReferenceLibrary(section.key)">
                      <Plus aria-hidden="true" /> 逛{{ section.short }}库
                    </UiButton>
                    <UiButton type="button" variant="ghost" size="sm"
                              class="h-6 gap-1 px-2 text-[11px] text-muted-foreground hover:text-foreground [&_svg]:size-3"
                              :disabled="generating" @click="replaceReference(section.key)">
                      <Shuffle aria-hidden="true" /> 随机一张
                    </UiButton>
                    <span class="text-[10px] leading-tight text-muted-foreground/80">支持拖拽 / 悬停 Ctrl+V</span>
                  </div>
                </div>

                <!-- 仅拖拽文件经过时显示的落点提示 -->
                <div v-if="dragOverTarget === section.key" class="studio-slot-drop-hint" aria-hidden="true">
                  <Upload class="size-4" />
                  <span>松开上传{{ section.short }}</span>
                </div>
              </div>

              <!-- 槽位底栏：标题 + 常驻紧凑操作按钮（随机换 / 从收藏选 / 逛图库） -->
              <div v-if="admin || section.item" class="studio-slot-foot">
                <span v-if="section.item" class="studio-slot-title" :title="section.item.title">{{ section.item.title }}</span>
                <div class="studio-slot-foot-actions" role="group" :aria-label="`${section.short}快捷操作`">
                  <UiButton v-if="admin && !section.image" type="button" variant="ghost" size="icon"
                            class="size-6" :disabled="generating" :aria-label="'上传本地' + section.short"
                            title="上传本地图片" @click="triggerUpload(section.key)">
                    <Upload aria-hidden="true" />
                  </UiButton>
                  <UiButton type="button" variant="ghost" size="icon"
                            class="size-6 text-muted-foreground hover:text-primary [&_svg]:size-3"
                            :disabled="generating" :aria-label="`随机换${section.short}`" title="随机换一张"
                            @click="replaceReference(section.key)">
                    <RefreshCw :class="{ 'animate-spin': rollingTarget === section.key || rollingTarget === 'all' }" aria-hidden="true" />
                  </UiButton>
                  <UiButton type="button" variant="ghost" size="icon"
                            class="size-6 text-muted-foreground hover:text-primary [&_svg]:size-3"
                            :disabled="generating" :aria-label="`从收藏选${section.short}`" title="从收藏选"
                            @click="openFavorites(section.key)">
                    <BookMarked aria-hidden="true" />
                  </UiButton>
                  <UiButton v-if="!admin || section.image" :to="props.admin ? undefined : libraryLink(section.key)" :type="props.admin ? 'button' : undefined"
                            variant="ghost" size="icon"
                            class="size-6 text-muted-foreground hover:text-primary [&_svg]:size-3"
                            :aria-label="`逛${section.short}图库`" :title="`逛${section.short}库`"
                            @click="props.admin && openReferenceLibrary(section.key)">
                    <Layers3 aria-hidden="true" />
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
              <button v-else-if="sharedProfile" type="button" class="studio-security-pill" @click="openApiConfig">
                <ShieldCheck class="size-3" aria-hidden="true" /> 全局密钥 · 服务端使用
              </button>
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
              {{ admin && activeProvider !== 'comfy' ? '全局生图配置' : !apiReady || missingKey ? '配置 API / 密钥' : 'API / 密钥配置' }}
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
            <div class="studio-param-expression grid min-w-0 gap-1">
              <span class="text-xs text-muted-foreground">表情神态</span>
              <UiSelect :model-value="expressionKey" :options="expressionOptions" label="表情神态" class="w-full"
                        :disabled="generating" @update:model-value="selectExpression" />
            </div>
            <div class="grid min-w-0 gap-1">
              <span class="text-xs text-muted-foreground">画幅比例</span>
              <UiSelect v-model="outputAspect" :options="studioAspectOptions" label="画幅比例" class="w-full" :disabled="generating" />
            </div>
            <div class="grid min-w-0 gap-1">
              <span class="text-xs text-muted-foreground">分辨率</span>
              <UiSelect :key="outputAspect" v-model="shortEdge" :options="resolutionOptions" label="分辨率" class="w-full" :disabled="generating" />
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
            <span class="shrink-0 text-xs font-semibold text-primary">立即配置<template v-if="!admin"> →</template></span>
          </button>
        </UiCard>

        <UiCard class="studio-section studio-prompt-card">
          <div class="studio-section-header flex-wrap gap-y-1.5">
            <div class="flex items-center gap-2">
              <h2>配方提示词</h2>
              <UiBadge v-if="custom && !customNeedsReview && promptOptimized" variant="secondary"
                       class="h-5 px-1.5 text-[10px] font-normal text-primary">AI 已优化</UiBadge>
              <UiBadge v-else-if="custom && !customNeedsReview" variant="secondary"
                       class="h-5 px-1.5 text-[10px] font-normal">已手动微调</UiBadge>
            </div>
            <div class="flex flex-wrap items-center gap-1">
              <UiButton type="button" size="sm"
                        :variant="optimizingPrompt || publicSettings.promptOptimizeEnabled ? 'secondary' : 'ghost'"
                        class="h-7 gap-1 px-2.5 text-xs"
                        :class="publicSettings.promptOptimizeEnabled && !optimizingPrompt ? 'bg-primary/10 font-medium text-primary hover:bg-primary/15' : ''"
                        :disabled="generating || randomizing || (!canCopyPrompt && !optimizingPrompt)"
                        :title="optimizingPrompt ? '点击取消本次优化' : publicSettings.promptOptimizeEnabled ? '将参考图与草稿写成可独立使用的文生图提示词' : '需管理员在后台全局配置中开启 AI 提示词优化'"
                        @click="optimizePrompt">
                <LoaderCircle v-if="optimizingPrompt" class="size-3 animate-spin" aria-hidden="true" />
                <WandSparkles v-else class="size-3" aria-hidden="true" />
                {{ optimizingPrompt ? '优化中…' : 'AI 优化' }}
              </UiButton>
              <UiButton v-if="custom" type="button" size="sm" variant="ghost"
                        class="h-7 px-2 text-xs" :class="{ 'text-primary': customNeedsReview }"
                        :disabled="generating || optimizingPrompt" @click="resetPromptToDefault">恢复默认</UiButton>
              <UiButton type="button" size="sm" variant="ghost" class="h-7 gap-1 px-2 text-xs"
                        :disabled="!canCopyPrompt || optimizingPrompt" @click="copy(prompt.trim())">
                <Copy class="size-3" aria-hidden="true" /> 复制
              </UiButton>
              <UiButton type="button" size="sm" variant="ghost" class="h-7 px-2 text-xs"
                        :disabled="!canCopyPrompt || !hasAnyReference || optimizingPrompt" @click="copyRecipe">复制配方</UiButton>
            </div>
          </div>

          <!-- 手动提示词与最新参考图不同步时的明确内联提醒 -->
          <div v-if="customNeedsReview" class="studio-prompt-sync-banner" role="status">
            <AlertCircle class="size-3.5 shrink-0 text-amber-600 dark:text-amber-400" aria-hidden="true" />
            <span class="min-w-0 flex-1 text-xs">参考图已更新，当前仍保留你的手动提示词。</span>
            <UiButton type="button" size="sm" variant="outline" class="h-6 px-2 text-[11px]"
                      :disabled="generating || optimizingPrompt" @click="resetPromptToDefault">
              一键同步新配方
            </UiButton>
          </div>

          <UiTextarea v-model="prompt" rows="6" class="studio-prompt-editor" aria-label="配方提示词"
                      :disabled="generating || optimizingPrompt"
                      placeholder="选择素材后自动整理提示词，也可以直接编辑或点击右上角「AI 优化」。" />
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
            <span v-if="!generating && totalReferenceCount" class="rounded-full bg-white/20 px-1.5 py-0.5 text-[11px] font-medium tabular-nums">
              {{ totalReferenceCount }} 图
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
            <h2>{{ admin ? '成图预览' : '成图舞台' }}</h2>
            <template v-if="generated && !admin">
              <UiBadge variant="secondary" class="max-w-[165px] justify-start font-normal" :title="generated.providerLabel">
                <span class="truncate">{{ generated.providerLabel }}</span>
              </UiBadge>
              <UiBadge variant="outline" class="font-normal">{{ generated.styleLabel }}</UiBadge>
              <UiBadge v-if="generated.size" variant="outline" class="font-normal tabular-nums">{{ generated.size.width }} × {{ generated.size.height }}</UiBadge>
              <span class="hidden text-xs tabular-nums text-muted-foreground 2xl:inline">{{ generated.createdAt }}</span>
            </template>
          </div>
          <div v-if="generated" class="flex flex-wrap items-center gap-1.5">
            <slot name="result-actions" :result="generated" :optimizing-prompt="optimizingPrompt" />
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
                 draggable="true"
                 title="点击放大查看，也可直接拖入左侧主图或任意槽位继续二创"
                 @dragstart="startInternalImageDrag($event, generated.src, '生成结果图')"
                 @load="handleStageImageLoad"
                 @error="notifyGenerationError('接口已返回结果，图片加载失败，请重试或点击打开原图。', '图片加载失败')">
          </button>

          <div v-else-if="!generating" class="studio-stage-empty">
            <span class="studio-stage-empty-icon" aria-hidden="true"><Sparkles class="size-6" /></span>
            <h3>{{ admin ? '生成的角色图会显示在这里' : '准备合成你的专属角色' }}</h3>
            <p v-if="admin">可以直接输入提示词，也可以先搭配主图、人像、服装和姿势。</p>
            <p v-else>可上传自己的照片作主图或单槽素材，也可自由搭配人像、服装与姿势（全部非必选），生成结果将在此实时展示。</p>
            <div class="studio-stage-checklist" role="group" aria-label="参考图准备状态">
              <button type="button" class="studio-stage-check" :data-ready="Boolean(baseImage)"
                      title="上传自己的照片作为主图底图" @click="triggerUpload('base')">
                <Check v-if="baseImage" class="size-3" aria-hidden="true" />
                <ImagePlus v-else class="size-3" aria-hidden="true" />
                主图{{ baseImage ? '已选' : '可选' }}
              </button>
              <button v-for="section in sections" :key="section.key" type="button"
                      class="studio-stage-check" :data-ready="Boolean(section.image)"
                      :title="favCountFor(section.key) > 0 ? `从收藏选择${section.short}` : `前往${section.navLabel}挑选`"
                      @click="handleStageSlotClick(section.key)">
                <Check v-if="section.image" class="size-3" aria-hidden="true" />
                <Plus v-else class="size-3" aria-hidden="true" />
                {{ section.short }}{{ section.image ? '已选' : '未选' }}
              </button>
            </div>
            <div v-if="!hasAnyReference" class="mt-2 flex flex-wrap items-center justify-center gap-2">
              <UiButton type="button" size="sm" variant="secondary"
                        class="h-8 gap-1.5 bg-accent px-3 text-xs text-primary hover:bg-accent/80"
                        @click="triggerUpload('base')">
                <Upload class="size-3.5" aria-hidden="true" /> 上传本地主图
              </UiButton>
              <UiButton v-if="savedCount" type="button" size="sm" variant="outline"
                        class="h-8 gap-1.5 px-3 text-xs"
                        @click="openFavorites()">
                <Bookmark class="size-3.5" fill="currentColor" aria-hidden="true" /> 从收藏选
              </UiButton>
              <UiButton type="button" size="sm" variant="outline" class="h-8 gap-1.5 px-3 text-xs"
                        :disabled="generating" @click="randomizeAll">
                <Shuffle class="size-3.5" :class="{ 'animate-spin': rollingTarget === 'all' }" aria-hidden="true" /> 随机搭配试试
              </UiButton>
            </div>
          </div>

          <div v-if="generating" class="studio-stage-loading" role="status" aria-live="polite">
            <div class="studio-synth-frame">
              <InspiraBorderBeam :size="220" :duration="3.6" :border-width="1.5"
                                 color-from="#5551b7" color-to="#a855f7" />
              <span class="studio-synth-corner studio-synth-corner-tl" aria-hidden="true" />
              <span class="studio-synth-corner studio-synth-corner-tr" aria-hidden="true" />
              <span class="studio-synth-corner studio-synth-corner-bl" aria-hidden="true" />
              <span class="studio-synth-corner studio-synth-corner-br" aria-hidden="true" />
              <div class="studio-synth-aurora" aria-hidden="true" />
              <div class="studio-synth-scan" aria-hidden="true" />

              <div class="studio-synth-inner">
                <div class="studio-synth-top">
                  <span class="studio-synth-live">
                    <span class="studio-synth-pulse" aria-hidden="true" />
                    合成中
                  </span>
                  <span class="studio-synth-timer">{{ elapsedClock }}</span>
                </div>

                <div class="studio-synth-visual">
                  <div v-if="synthPreviewThumbs.length" class="studio-synth-stack" :data-count="synthPreviewThumbs.length">
                    <figure v-for="(thumb, index) in synthPreviewThumbs" :key="thumb.key"
                            class="studio-synth-thumb" :data-slot="index">
                      <img :src="thumb.src" alt="" referrerpolicy="no-referrer">
                    </figure>
                  </div>
                  <div v-else class="studio-synth-orb" aria-hidden="true">
                    <Sparkles class="size-5 text-primary" />
                  </div>
                </div>

                <div class="studio-synth-copy">
                  <p class="studio-synth-title">{{ generationStageLabel }}</p>
                  <p class="studio-synth-meta">{{ imageProviders[activeProvider].label }} · {{ style.label }}</p>
                </div>

                <div class="studio-synth-bar" aria-hidden="true">
                  <span class="studio-synth-bar-fill" />
                </div>

                <button type="button" class="studio-synth-cancel" @click="cancelGeneration">
                  <X class="size-3.5" aria-hidden="true" />
                  取消本次生成
                </button>
              </div>
            </div>
          </div>
        </div>

        <div v-if="admin && generated" class="studio-output-info">
          <span>{{ generated.providerLabel }}</span>
          <span v-if="generated.model && generated.model !== generated.providerLabel">{{ generated.model }}</span>
          <span>{{ generated.styleLabel }}</span>
          <span v-if="generated.size">{{ generated.size.width }} × {{ generated.size.height }}</span>
          <span>{{ generated.createdAt }}</span>
          <NuxtLink to="/admin/settings?group=studio-drive" class="ml-auto text-primary hover:underline">云盘同步设置</NuxtLink>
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
          包含：{{ sections.filter(s => s.item && !s.isLocal).map(s => s.short).join(' + ') }} · {{ style.label }}
          <template v-if="custom"> · 含自定义提示词</template>
          <template v-if="baseImage || selected.some(s => s.isLocal)">（本地上传图片仅本地使用，不会保存至云端）</template>
        </p>
      </form>
      <template #footer>
        <UiButton type="button" variant="outline" :disabled="favBusy" @click="saveRecipeOpen = false">取消</UiButton>
        <UiButton type="submit" :form="saveRecipeFormId" :disabled="favBusy || !recipeName.trim()">{{ favBusy ? '保存中…' : '保存组合' }}</UiButton>
      </template>
    </UiDialog>

    <StudioBaseImageDialog v-if="basePickerOpen" v-model:open="basePickerOpen" :initial-source="basePickerSource" :admin="admin"
                           @pick="pickBaseImage" />
    <StudioReferencePicker v-if="referencePicker" :library="referencePicker" :safe="safe"
                           @close="referencePicker = undefined" @pick="pickFromReferenceLibrary" />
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

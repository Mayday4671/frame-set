/** 前后台合成台共用的本地选图、卡片互拖和剪贴板输入，所有入口复用同一套文件校验。 */
import { useToastManager } from 'reka-ui'
import { isHostedReferenceImage } from '#shared/utils/imageProviders'
import type { StudioGeneratedImage } from '~/types/studio'
import type { StudioReferenceRole } from '~/utils/imageGeneration'
import { decodeLocalImageBlob } from '~/utils/imageApi'

export function useStudioImageInput(
  generating: Ref<boolean>,
  generated: ComputedRef<StudioGeneratedImage | undefined>,
  { setBaseImage, setLocalSlot }: Pick<ReturnType<typeof useReferenceRecipe>, 'setBaseImage' | 'setLocalSlot'>,
  pickerActive: () => boolean,
) {
  const { add: notify } = useToastManager()
  const uploadInputRef = useTemplateRef<HTMLInputElement>('uploadInputRef')
  const uploadTarget = ref<StudioReferenceRole>('base')
  const dragOverTarget = ref<StudioReferenceRole | null>(null)
  const hoveredTarget = ref<StudioReferenceRole | null>(null)
  const focusedTarget = ref<StudioReferenceRole | null>(null)
  const INTERNAL_DRAG_MIME = 'application/x-frameset-image'

  /** 触发隐藏文件选择器，将本地图片上传到主图或指定槽位 */
  function triggerUpload(target: StudioReferenceRole) {
    if (generating.value) return
    uploadTarget.value = target
    uploadInputRef.value?.click()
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
      let blob = generated.value?.src === trimmed ? generated.value.file : undefined
      // 本地卡片互拖时直接解码，避免对 data: 地址发起被站点策略拦截的 fetch。
      if (!blob && trimmed.startsWith('data:image/')) blob = decodeLocalImageBlob(trimmed)
      if (!blob) {
        const response = await fetch(fetchUrl, { credentials: 'same-origin', referrerPolicy: 'no-referrer' })
        if (!response.ok) throw new Error('无法拉取该图片')
        blob = await response.blob()
      }
      const mime = blob.type.toLowerCase()
      const normalizedType = mime === 'image/png' || mime === 'image/jpeg' || mime === 'image/webp' ? mime : 'image/png'
      const ext = normalizedType === 'image/jpeg' ? 'jpg' : normalizedType === 'image/webp' ? 'webp' : 'png'
      const file = new File([blob], `${name}.${ext}`, { type: normalizedType })
      await applyLocalFile(target, file, sourceLabel)
      return true
    } catch (error) {
      if (trimmed.startsWith('data:image/')) {
        notify({ status: 'error', title: '本地图片读取失败', description: error instanceof Error ? error.message : '请重新选择图片。' })
        return false
      }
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

    // 1. 页面内图片互拖（如成图拖进主图/人像，或槽位之间互相复用）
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
    if (generating.value || pickerActive()) return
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

  // 弹窗打开时由弹窗自身处理剪贴板，避免后台槽位被意外覆盖。
  onMounted(() => window.addEventListener('paste', handlePasteImage))
  onBeforeUnmount(() => window.removeEventListener('paste', handlePasteImage))

  return {
    dragOverTarget, hoveredTarget, focusedTarget, triggerUpload, startInternalImageDrag,
    handleFileInput, handleDragOver, handleDragLeave, handleSlotFocusOut, handleDrop,
  }
}

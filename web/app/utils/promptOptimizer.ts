import { isHostedReferenceImage } from '#shared/utils/imageProviders'
import type { StudioReferenceRole } from '~/utils/imageGeneration'

export interface PromptOptimizeReference {
  role: StudioReferenceRole
  label: string
  url: string
}

export interface PromptOptimizeResponse {
  optimizedPrompt: string
  provider: string
  model: string
  usedVision: boolean
}

const MAX_EDGE = 512
const JPEG_QUALITY = 0.78

/**
 * 将本地 Data URL 或托管参考图拉取并压缩为 512px JPEG Data URL，
 * 使后端多模态提示词优化模型能够直观看到姿势线稿十字中轴、服饰质感与底图光影，同时保持请求体轻巧。
 */
async function compressReferenceToDataUrl(url: string, signal?: AbortSignal): Promise<string | undefined> {
  if (!import.meta.client) return undefined
  try {
    let sourceBlob: Blob
    if (url.startsWith('data:')) {
      sourceBlob = await fetch(url, { signal }).then(res => res.blob())
    } else {
      let fetchUrl = url
      try {
        const parsed = new URL(url, window.location.origin)
        if (isHostedReferenceImage(parsed)) {
          fetchUrl = `/api/studio/reference-image?url=${encodeURIComponent(parsed.href)}`
        }
      } catch {
        // 回退按原地址尝试加载
      }
      const response = await fetch(fetchUrl, { signal })
      if (!response.ok) return undefined
      sourceBlob = await response.blob()
    }

    const bitmap = await createImageBitmap(sourceBlob)
    try {
      const scale = Math.min(1, MAX_EDGE / Math.max(bitmap.width, bitmap.height, 1))
      const width = Math.max(1, Math.round(bitmap.width * scale))
      const height = Math.max(1, Math.round(bitmap.height * scale))
      const canvas = document.createElement('canvas')
      canvas.width = width
      canvas.height = height
      const ctx = canvas.getContext('2d')
      if (!ctx) return undefined
      ctx.fillStyle = '#ffffff'
      ctx.fillRect(0, 0, width, height)
      ctx.drawImage(bitmap, 0, 0, width, height)
      return canvas.toDataURL('image/jpeg', JPEG_QUALITY)
    } finally {
      bitmap.close()
    }
  } catch {
    return undefined
  }
}

/**
 * 调用后端受管 AI 提示词优化接口（POST /api/v1/studio/optimize-prompt），
 * 由服务端使用管理员配置的厂家、模型与密钥完成提示词润色。
 */
export async function optimizeStudioPrompt(params: {
  prompt: string
  styleLabel: string
  expressionLabel: string
  references: PromptOptimizeReference[]
  signal?: AbortSignal
}): Promise<PromptOptimizeResponse> {
  const preparedRefs = await Promise.all(
    params.references.slice(0, 4).map(async (ref) => ({
      role: ref.role,
      label: ref.label,
      dataUrl: await compressReferenceToDataUrl(ref.url, params.signal),
    })),
  )

  return $fetch<PromptOptimizeResponse>('/api/v1/studio/optimize-prompt', {
    method: 'POST',
    signal: params.signal,
    retry: 0,
    body: {
      prompt: params.prompt,
      styleLabel: params.styleLabel,
      expressionLabel: params.expressionLabel,
      references: preparedRefs,
    },
  })
}

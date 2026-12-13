/** 整理合成台参考信息并请求服务端优化提示词。 */
import { referenceImageBlob } from '~/utils/imageApi'
import type { StudioReferenceRole } from '~/utils/imageGeneration'

export interface PromptOptimizeReference {
  role: StudioReferenceRole
  label: string
  url: string
  notes?: string
}

export interface PromptOptimizeResponse {
  optimizedPrompt: string
  caseTitle?: string | null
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
async function compressReferenceToDataUrl(url: string, signal: AbortSignal): Promise<string | undefined> {
  if (!import.meta.client) return undefined
  try {
    const sourceBlob = await referenceImageBlob(url, signal)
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
 * 由服务端使用管理员配置的模型生成可直接用于文生图的提示词。
 */
export async function optimizeStudioPrompt(params: {
  prompt: string
  includeCaseTitle?: boolean
  styleLabel: string
  expressionLabel: string
  references: PromptOptimizeReference[]
  signal: AbortSignal
}): Promise<PromptOptimizeResponse> {
  const preparedRefs = await Promise.all(
    params.references.slice(0, 4).map(async (ref) => ({
      role: ref.role,
      label: ref.label.slice(0, 160),
      notes: ref.notes?.slice(0, 2000),
      dataUrl: await compressReferenceToDataUrl(ref.url, params.signal),
    })),
  )

  return $fetch<PromptOptimizeResponse>('/api/v1/studio/optimize-prompt', {
    method: 'POST',
    signal: params.signal,
    retry: 0,
    body: {
      prompt: params.prompt,
      includeCaseTitle: params.includeCaseTitle,
      styleLabel: params.styleLabel,
      expressionLabel: params.expressionLabel,
      references: preparedRefs,
    },
  })
}

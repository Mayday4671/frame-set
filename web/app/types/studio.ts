/** 定义合成台的服务商配置、参考输入与生成结果类型。 */
import type { GeneratedRoleImage } from '~/utils/imageApi'
import type { ImageProvider } from '#shared/utils/imageProviders'
import type { StudioImageSize } from '~/utils/studioImageSize'

export interface AdminStudioImageProfile {
  provider: Exclude<ImageProvider, 'comfy'>
  endpoint: string
  model: string
}

export interface StudioGeneratedImage extends GeneratedRoleImage {
  /** 后台本地成图用于保存和拖拽，避免重新请求临时预览地址。 */
  file?: Blob
  id: number
  requestId: string
  createdAt: string
  providerLabel: string
  styleLabel: string
  model: string
  prompt: string
  recipeKey?: string
  optimizedPrompt?: string
  caseTitle?: string
  size?: StudioImageSize
}

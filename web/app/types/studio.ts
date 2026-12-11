import type { GeneratedRoleImage } from '~/utils/imageApi'
import type { ImageProvider } from '#shared/utils/imageProviders'
import type { StudioImageSize } from '~/utils/studioImageSize'

export interface AdminStudioImageProfile {
  provider: Exclude<ImageProvider, 'comfy'>
  endpoint: string
  model: string
}

export interface StudioGeneratedImage extends GeneratedRoleImage {
  id: number
  requestId: string
  createdAt: string
  providerLabel: string
  styleLabel: string
  model: string
  prompt: string
  recipeKey?: string
  optimizedPrompt?: string
  size?: StudioImageSize
}

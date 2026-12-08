/** 三大参考图库标识：动作姿势 / 服装穿搭 / 人像发型 */
export type ReferenceLibrary = 'pose' | 'costume' | 'portrait'
/** 参考图变体类型：原参考图 / 素体白模 / 深度图 */
export type ReferenceVariant = 'reference' | 'mannequin' | 'depth'
/** 拍摄机位视角枚举 */
export type ReferenceView = 'front' | 'top' | 'low' | 'side' | 'three-quarter' | 'back'

/** 单张参考素材配图元数据 */
export interface ReferenceImage {
  url: string
  thumbnailUrl?: string | null
  variant: ReferenceVariant
  view?: ReferenceView | null
  alt?: string | null
  width?: number | null
  height?: number | null
}

export interface ReferenceFacet {
  group: string
  key: string
  label: string
}

export interface ReferenceInput {
  library: ReferenceLibrary
  externalId: string
  title: string
  description?: string | null
  prompt?: string | null
  source: { key: string; name: string; url: string }
  author?: string | null
  license?: string | null
  sensitive: boolean
  popularityRank?: number | null
  facets: ReferenceFacet[]
  images: ReferenceImage[]
}

export interface ReferenceItem extends ReferenceInput {
  id: number
  published: boolean
}

export interface ReferenceFacets {
  values: ReferenceFacetOption[]
  sources: { sourceKey: string; name: string; itemCount: number }[]
}

export interface ReferenceFacetOption {
  groupKey: string
  valueKey: string
  label: string
  itemCount: number
  sortOrder: number
  contentSensitive: boolean
}

export interface ReferenceDictionaryOption {
  key: string
  name: string
  sortOrder: number
  caseCount: number
  enabled: boolean
  contentSensitive: boolean
}

export interface ReferenceImportResult {
  processed: number
  published: number
}

/** 用户收藏的单条参考素材索引（含收藏时选中的具体视角图片 URL） */
export interface ReferenceFavorite {
  itemId: number
  library: ReferenceLibrary
  imageUrl?: string | null
  savedAt?: string
}

/** 用户收藏的角色合成组合 */
export interface SavedCharacterRecipe {
  id: number
  name: string
  portraitItemId: number | null
  portraitImageUrl: string | null
  costumeItemId: number | null
  costumeImageUrl: string | null
  poseItemId: number | null
  poseImageUrl: string | null
  styleKey: string
  customPrompt: string | null
  createdAt: string
  updatedAt: string
}

/** 创建/合并角色合成组合入参 */
export interface SaveCharacterRecipeInput {
  name: string
  portraitItemId?: number | null
  portraitImageUrl?: string | null
  costumeItemId?: number | null
  costumeImageUrl?: string | null
  poseItemId?: number | null
  poseImageUrl?: string | null
  styleKey?: string
  customPrompt?: string | null
}

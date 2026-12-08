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

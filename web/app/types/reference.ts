export type ReferenceLibrary = 'pose' | 'costume' | 'portrait'
export type ReferenceVariant = 'reference' | 'mannequin' | 'depth'
export type ReferenceView = 'front' | 'top' | 'low' | 'side' | 'three-quarter' | 'back'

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

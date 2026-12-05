export interface Facet {
  slug: string
  name: string
}

export interface TagFacet extends Facet {
  caseCount: number
}

export interface Facets {
  categories: Facet[]
  models: Facet[]
  tags: TagFacet[]
}

export interface Cover {
  position: number
  url: string
  width: number
  height: number
  alt: string
}

export interface CatalogCard {
  slug: string
  title: string
  category: Facet
  model: Facet | null
  cover: Cover
  demo: boolean
}

export interface CatalogPage {
  items: CatalogCard[]
  nextCursor: string | null
}

export interface CatalogImage {
  media: Cover
  prompt: { original: string; language: string; chinese: string | null }
}

export interface CatalogDetail {
  summary: CatalogCard
  images: CatalogImage[]
  tags: Facet[]
  source: { name: string; url: string | null; author: string | null }
  publishedAt: string
}

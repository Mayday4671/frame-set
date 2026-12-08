/** 公开图库基础筛选项（分类 / 模型 / 标签） */
export interface Facet {
  slug: string
  name: string
}

/** 带关联公开作品数量的标签筛选项 */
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

/** 图库瀑布流卡片摘要 */
export interface CatalogCard {
  slug: string
  title: string
  category: Facet
  model: Facet | null
  cover: Cover
  demo: boolean
}

/** 图库游标分页响应 */
export interface CatalogPage {
  items: CatalogCard[]
  nextCursor: string | null
}

export interface CatalogImage {
  media: Cover
  prompt: { original: string; language: string; chinese: string | null }
}

/** 图文案例公开详情响应 */
export interface CatalogDetail {
  summary: CatalogCard
  images: CatalogImage[]
  tags: Facet[]
  source: { name: string; url: string | null; author: string | null }
  publishedAt: string
}

/** 纯提示词页码分页响应 */
export interface PromptPage {
  items: { slug: string; title: string; category: string; author: string | null; preview: string }[]
  page: number
  total: number
}

export interface PromptDetail {
  title: string
  category: string
  model: string | null
  prompt: CatalogImage['prompt']
  source: CatalogDetail['source']
  tags: Facet[]
}

/** 公开图库基础筛选项（分类 / 模型 / 标签） */
export interface Facet {
  /** 唯一编码（slug） */
  slug: string
  /** 展示名称 */
  name: string
}

/** 带关联公开作品数量的标签筛选项 */
export interface TagFacet extends Facet {
  /** 关联的已发布图文案例数 */
  caseCount: number
}

/** 前台筛选面板聚合数据 */
export interface Facets {
  /** 可用分类列表 */
  categories: Facet[]
  /** 可用创作模型列表 */
  models: Facet[]
  /** 可用标签列表（含热度计数） */
  tags: TagFacet[]
}

/** 图片元数据与访问地址 */
export interface Cover {
  /** 图片在组图中的序号（从 1 开始） */
  position: number
  /** 同源媒体访问路径（/api/v1/media/:slug/:position） */
  url: string
  /** 图片原始宽度（px） */
  width: number
  /** 图片原始高度（px） */
  height: number
  /** 图片替代文本 */
  alt: string
}

/** 图库瀑布流卡片摘要 */
export interface CatalogCard {
  /** 作品唯一 slug */
  slug: string
  /** 作品标题 */
  title: string
  /** 所属分类 */
  category: Facet
  /** 创作模型（未标注时为 null） */
  model: Facet | null
  /** 封面图元数据 */
  cover: Cover
  /** 是否为演示样例 */
  demo: boolean
}

/** 图库游标分页响应 */
export interface CatalogPage {
  /** 当前页卡片列表 */
  items: CatalogCard[]
  /** 下一页游标 slug，已到底部时为 null */
  nextCursor: string | null
}

/** 详情页单张示例图及其对应提示词 */
export interface CatalogImage {
  /** 图片尺寸与访问路径 */
  media: Cover
  /** 与该图对应的提示词（优先取单图专属提示词，否则回退案例主提示词） */
  prompt: { original: string; language: string; chinese: string | null }
}

/** 图文案例公开详情响应 */
export interface CatalogDetail {
  /** 案例卡片摘要 */
  summary: CatalogCard
  /** 全部组图及对应提示词 */
  images: CatalogImage[]
  /** 关联标签列表 */
  tags: Facet[]
  /** 原始来源与作者署名 */
  source: { name: string; url: string | null; author: string | null }
  /** 发布时间（ISO 字符串） */
  publishedAt: string
}

/** 纯提示词页码分页响应 */
export interface PromptPage {
  /** 当前页纯提示词卡片（含最多 600 字的预览摘要） */
  items: { slug: string; title: string; category: string; author: string | null; preview: string }[]
  /** 当前有效页码 */
  page: number
  /** 总条数 */
  total: number
}

/** 纯提示词详情响应 */
export interface PromptDetail {
  /** 提示词标题 */
  title: string
  /** 分类展示名称 */
  category: string
  /** 适用模型名称（可选） */
  model: string | null
  /** 提示词原文、语种与中文译文 */
  prompt: CatalogImage['prompt']
  /** 来源与作者署名 */
  source: CatalogDetail['source']
  /** 关联标签列表 */
  tags: Facet[]
}

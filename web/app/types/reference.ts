/** 三大参考图库标识：动作姿势 / 服装穿搭 / 人像发型 */
export type ReferenceLibrary = 'pose' | 'costume' | 'portrait'
/** 参考图变体类型：原参考图 / 素体白模 / 深度图 */
export type ReferenceVariant = 'reference' | 'mannequin' | 'depth'
/** 拍摄机位视角枚举 */
export type ReferenceView = 'front' | 'top' | 'low' | 'side' | 'three-quarter' | 'back'

/** 单张参考素材配图元数据 */
export interface ReferenceImage {
  /** 原图访问地址 */
  url: string
  /** 列表页优先展示的缩略图地址（可选） */
  thumbnailUrl?: string | null
  /** 图片变体类型 */
  variant: ReferenceVariant
  /** 机位视角（可选） */
  view?: ReferenceView | null
  /** 图片替代描述 */
  alt?: string | null
  /** 图片宽度（px） */
  width?: number | null
  /** 图片高度（px） */
  height?: number | null
}

/** 参考素材关联的单个筛选标签 */
export interface ReferenceFacet {
  /** 所属筛选维度分组编码（如 body、action、category） */
  group: string
  /** 筛选项唯一编码 */
  key: string
  /** 筛选项中文展示名 */
  label: string
}

/** 参考素材录入与编辑载荷 */
export interface ReferenceInput {
  /** 所属参考图库 */
  library: ReferenceLibrary
  /** 原站唯一编号（入库后固定，用于导入去重） */
  externalId: string
  /** 素材标题 */
  title: string
  /** 补充说明（可选） */
  description?: string | null
  /** 关联参考提示词（可选） */
  prompt?: string | null
  /** 原始来源信息（编码、名称与链接） */
  source: { key: string; name: string; url: string }
  /** 原作者署名 */
  author?: string | null
  /** 授权许可说明 */
  license?: string | null
  /** 是否为敏感内容（安全模式下自动隐藏） */
  sensitive: boolean
  /** 热门排序位次（1–10，越小越靠前） */
  popularityRank?: number | null
  /** 关联筛选标签列表 */
  facets: ReferenceFacet[]
  /** 关联多视角/变体图片列表 */
  images: ReferenceImage[]
}

/** 数据库中已持久化的参考素材条目 */
export interface ReferenceItem extends ReferenceInput {
  /** 素材主键 ID */
  id: number
  /** 是否已发布至公开参考图库 */
  published: boolean
}

/** 指定参考图库的筛选面板聚合数据 */
export interface ReferenceFacets {
  /** 各筛选维度值及对应素材数量 */
  values: ReferenceFacetOption[]
  /** 来源列表及对应素材数量 */
  sources: { sourceKey: string; name: string; itemCount: number }[]
}

/** 前台参考图库单个筛选值及统计信息 */
export interface ReferenceFacetOption {
  /** 维度分组编码 */
  groupKey: string
  /** 筛选项编码 */
  valueKey: string
  /** 展示名称 */
  label: string
  /** 当前模式下命中该标签的公开素材数 */
  itemCount: number
  /** 排序权重（升序） */
  sortOrder: number
  /** 是否属于敏感标签（安全模式下在动作库隐藏） */
  contentSensitive: boolean
}

/** 后台参考字典管理行数据 */
export interface ReferenceDictionaryOption {
  /** 字典编码 */
  key: string
  /** 展示名称 */
  name: string
  /** 排序权重 */
  sortOrder: number
  /** 关联参考素材数量 */
  caseCount: number
  /** 是否启用 */
  enabled: boolean
  /** 是否标记为敏感标签 */
  contentSensitive: boolean
}

/** 参考素材批量导入统计结果 */
export interface ReferenceImportResult {
  /** 本次成功处理的条数 */
  processed: number
  /** 本次直接发布上架的条数 */
  published: number
}

/** 用户收藏的单条参考素材索引（含收藏时选中的具体视角图片 URL） */
export interface ReferenceFavorite {
  /** 参考素材主键 ID */
  itemId: number
  /** 所属参考图库 */
  library: ReferenceLibrary
  /** 收藏时选定的具体变体/视角图片 URL（为空时取默认首图） */
  imageUrl?: string | null
  /** 收藏时间（ISO 字符串） */
  savedAt?: string
}

/** 用户收藏的角色合成组合 */
export interface SavedCharacterRecipe {
  /** 组合主键 ID（访客本地模式下为时间戳） */
  id: number
  /** 组合自定义名称 */
  name: string
  /** 已选人像素材 ID */
  portraitItemId: number | null
  /** 已选人像具体图片 URL */
  portraitImageUrl: string | null
  /** 已选服装素材 ID */
  costumeItemId: number | null
  /** 已选服装具体图片 URL */
  costumeImageUrl: string | null
  /** 已选姿势素材 ID */
  poseItemId: number | null
  /** 已选姿势具体图片 URL */
  poseImageUrl: string | null
  /** 画风预设标识（如 realistic、anime） */
  styleKey: string
  /** 用户手动编辑保存的自定义提示词（为空时按配方自动生成） */
  customPrompt: string | null
  /** 创建时间 */
  createdAt: string
  /** 更新时间 */
  updatedAt: string
}

/** 创建/合并角色合成组合入参 */
export interface SaveCharacterRecipeInput {
  /** 组合名称 */
  name: string
  /** 人像素材 ID */
  portraitItemId?: number | null
  /** 人像图片 URL */
  portraitImageUrl?: string | null
  /** 服装素材 ID */
  costumeItemId?: number | null
  /** 服装图片 URL */
  costumeImageUrl?: string | null
  /** 姿势素材 ID */
  poseItemId?: number | null
  /** 姿势图片 URL */
  poseImageUrl?: string | null
  /** 画风预设标识 */
  styleKey?: string
  /** 自定义提示词 */
  customPrompt?: string | null
}

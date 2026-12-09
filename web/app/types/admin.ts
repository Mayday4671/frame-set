/** 通用后台词典下拉选项（分类 / 来源 / 模型 / 标签） */
export interface AdminOption {
  /** 词典唯一编码（slug） */
  key: string
  /** 词典展示名称 */
  name: string
}

/** 后台提示词三元组（原文 / 语种 / 中文译文） */
export interface AdminPrompt {
  /** 提示词原文 */
  original: string
  /** 原文 BCP-47 语种代码（如 en、zh-CN、und） */
  language: string
  /** 中文翻译或整理稿（可选） */
  chinese: string | null
}

/** 后台案例表单可编辑主字段集合 */
export interface AdminCaseFields {
  /** 作品标题 */
  title: string
  /** 原作者署名 */
  author: string
  /** 原始来源页面 URL */
  sourceUrl: string
  /** 所属分类编码 */
  category: string
  /** 创作模型词典项 */
  model: AdminOption
  /** 展示授权信息（许可协议与依据链接） */
  rights: { license: string; evidenceUrl: string }
  /** 主提示词内容 */
  prompt: AdminPrompt
  /** 关联标签列表 */
  tags: AdminOption[]
}

/** 删除案例接口响应 */
export interface AdminCaseDeletion {
  /** 实际删除的案例条数 */
  deleted: number
}

/** 案例生命周期状态 */
export type CaseStatus = 'DRAFT' | 'PENDING_REVIEW' | 'PUBLISHED' | 'REJECTED' | 'UNPUBLISHED'
/** 案例上下架流转动作 */
export type CaseReviewAction = 'publish' | 'withdraw'

/** 后台案例列表行摘要 */
export interface AdminCaseSummary {
  /** 案例主键 ID */
  id: number
  /** 公开访问唯一 slug */
  slug: string
  /** 作品标题 */
  title: string
  /** 来源展示名称（优先取来源字典名称） */
  sourceName: string
  /** 当前发布状态 */
  status: CaseStatus
  /** 是否为演示数据 */
  demo: boolean
  /** 分类展示名称 */
  category: string
  /** 模型展示名称 */
  modelName?: string | null
  /** 截断后的提示词原文摘要（最多 240 字符） */
  originalPrompt?: string
  /** 收录时间（导入批次时间或发布时间） */
  collectedAt?: string | null
  /** 收录方式标记（批量导入为 IMPORTED） */
  sourceType?: 'IMPORTED' | null
  /** 封面图在组图中的最小序号（纯提示词为 null） */
  mediaPosition?: number | null
  /** 是否为无图的纯提示词条目 */
  promptOnly?: boolean
}

/** 后台案例游标分页响应（非页码模式） */
export interface AdminCasePage {
  /** 当前批次条目列表 */
  items: AdminCaseSummary[]
  /** 下一页主键游标，无更多数据时为 null */
  nextBefore: number | null
}

/** 后台通用页码分页响应结构 */
export interface AdminPage<T> {
  /** 当前页数据列表 */
  items: T[]
  /** 当前有效页码（从 1 开始） */
  page: number
  /** 每页条数 */
  pageSize: number
  /** 符合筛选条件的总记录数 */
  total: number
}

/** 后台案例编辑与审核详情响应 */
export interface AdminCaseDetail {
  /** 案例主体字段 */
  entry: AdminCaseSummary & {
    /** 归一化后的来源字典编码（对应虚拟生成列 source_dict_key） */
    sourceDictKey: string
    /** 原始来源 URL */
    sourceUrl: string | null
    /** 作者名称 */
    authorName: string | null
    /** 完整提示词原文 */
    originalPrompt: string
    /** 原文语种代码 */
    originalLanguage: string
    /** 中文提示词 */
    chinesePrompt: string | null
    /** 授权许可说明 */
    rightsLicense: string | null
    /** 授权依据链接 */
    rightsEvidenceUrl: string | null
    /** 模型编码 */
    modelKey: string | null
    /** 模型名称 */
    modelName: string | null
  }
  /** 关联标签列表 */
  tags: AdminOption[]
  /** 案例关联图片及逐图提示词列表 */
  images: {
    /** 图片序号（从 1 开始） */
    position: number
    /** 无障碍替代文本 */
    alt: string
    /** 原图宽度（px） */
    width: number
    /** 原图高度（px） */
    height: number
    /** 后台预览代理地址 */
    url: string
    /** 外链原图地址（本地存储图片为 null） */
    remoteUrl: string | null
    /** 单图专属提示词原文（为空时沿用案例主提示词） */
    originalPrompt: string | null
    /** 单图专属提示词语种 */
    originalLanguage: string | null
    /** 单图专属中文提示词 */
    chinesePrompt: string | null
  }[]
  /** 最近审核/上下架操作日志（倒序） */
  history: { action: string; note: string | null; reviewedBy: string; createdAt: string }[]
}

/** 素材导入批次记录 */
export interface AdminImportBatch {
  /** 批次主键 ID */
  id: number
  /** 批次来源展示名称 */
  sourceName: string
  /** 清单包含的总案例数 */
  totalCases: number
  /** 本次实际新增入库的案例数（差值为重复跳过数） */
  importedCases: number
  /** 执行导入的管理员账号 */
  createdBy: string
  /** 导入时间 */
  createdAt: string
}

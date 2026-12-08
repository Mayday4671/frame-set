/** 通用后台词典下拉选项（分类 / 来源 / 模型 / 标签） */
export interface AdminOption {
  key: string
  name: string
}

/** 后台提示词三元组（原文 / 语种 / 中文译文） */
export interface AdminPrompt {
  original: string
  language: string
  chinese: string | null
}

/** 后台案例表单可编辑主字段集合 */
export interface AdminCaseFields {
  title: string
  author: string
  sourceUrl: string
  category: string
  model: AdminOption
  rights: { license: string; evidenceUrl: string }
  prompt: AdminPrompt
  tags: AdminOption[]
}

export interface AdminCaseDeletion {
  deleted: number
}

/** 案例生命周期状态 */
export type CaseStatus = 'DRAFT' | 'PENDING_REVIEW' | 'PUBLISHED' | 'REJECTED' | 'UNPUBLISHED'
/** 案例审核流转动作 */
export type CaseReviewAction = 'submit' | 'publish' | 'reject' | 'withdraw' | 'republish'

/** 后台案例列表行摘要 */
export interface AdminCaseSummary {
  id: number
  slug: string
  title: string
  sourceName: string
  status: CaseStatus
  demo: boolean
  category: string
  modelName?: string | null
  originalPrompt?: string
  collectedAt?: string | null
  sourceType?: 'IMPORTED' | null
  mediaPosition?: number | null
  promptOnly?: boolean
}

export interface AdminCasePage {
  items: AdminCaseSummary[]
  nextBefore: number | null
}

/** 后台通用页码分页响应结构 */
export interface AdminPage<T> {
  items: T[]
  page: number
  pageSize: number
  total: number
}

/** 后台案例编辑与审核详情响应 */
export interface AdminCaseDetail {
  localTestMode: boolean
  entry: AdminCaseSummary & {
    sourceDictKey: string
    sourceUrl: string | null
    authorName: string | null
    originalPrompt: string
    originalLanguage: string
    chinesePrompt: string | null
    rightsLicense: string | null
    rightsEvidenceUrl: string | null
    modelKey: string | null
    modelName: string | null
  }
  tags: AdminOption[]
  images: {
    position: number
    alt: string
    width: number
    height: number
    url: string
    remoteUrl: string | null
    originalPrompt: string | null
    originalLanguage: string | null
    chinesePrompt: string | null
  }[]
  history: { action: string; note: string | null; reviewedBy: string; createdAt: string }[]
}

export interface AdminImportBatch {
  id: number
  sourceName: string
  totalCases: number
  importedCases: number
  createdBy: string
  createdAt: string
}

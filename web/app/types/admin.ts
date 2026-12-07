export interface AdminOption {
  key: string
  name: string
}

export interface AdminPrompt {
  original: string
  language: string
  chinese: string | null
}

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

export type CaseStatus = 'DRAFT' | 'PENDING_REVIEW' | 'PUBLISHED' | 'REJECTED' | 'UNPUBLISHED'
export type CaseReviewAction = 'submit' | 'publish' | 'reject' | 'withdraw' | 'republish'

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

export interface AdminPage<T> {
  items: T[]
  page: number
  pageSize: number
  total: number
}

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

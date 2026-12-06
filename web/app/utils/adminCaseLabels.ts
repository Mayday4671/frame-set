import type { CaseReviewAction, CaseStatus } from '~/types/admin'

export const caseStatusLabels = {
  DRAFT: '草稿',
  PENDING_REVIEW: '待审核',
  PUBLISHED: '已发布',
  REJECTED: '已驳回',
  UNPUBLISHED: '已下架',
}

const caseActionLabels: Partial<Record<string, string>> = {
  submit: '提交审核',
  publish: '通过并上架',
  reject: '驳回',
  withdraw: '下架',
  republish: '重新上架',
}

const reviewActions: Record<CaseStatus, CaseReviewAction[]> = {
  DRAFT: ['submit'],
  PENDING_REVIEW: ['publish', 'reject'],
  PUBLISHED: ['withdraw'],
  REJECTED: ['submit'],
  UNPUBLISHED: ['republish', 'submit'],
}

const testReviewActions: Partial<Record<CaseStatus, CaseReviewAction[]>> = {
  DRAFT: ['publish'],
  REJECTED: ['publish'],
  UNPUBLISHED: ['republish'],
}

export function caseReviewActions(status: CaseStatus, localTestMode: boolean) {
  return (localTestMode ? testReviewActions[status] : undefined) ?? reviewActions[status]
}

export function caseActionLabel(action: string, localTestMode: boolean) {
  return action === 'publish' && localTestMode ? '上架' : caseActionLabels[action] ?? action
}

export const caseReviewOrder: CaseReviewAction[] = ['submit', 'publish', 'reject', 'republish', 'withdraw']

export function formatAdminTime(date: string) {
  return date.replace('T', ' ').slice(0, 16)
}

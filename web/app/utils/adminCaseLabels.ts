export const caseStatusLabels = {
  DRAFT: '草稿',
  PENDING_REVIEW: '待审核',
  PUBLISHED: '已发布',
  REJECTED: '已驳回',
  UNPUBLISHED: '已下架',
}

export const caseActionLabels: Record<string, string> = {
  submit: '提交审核',
  publish: '通过并发布',
  reject: '驳回',
  withdraw: '下架',
}

export function formatAdminTime(date: string) {
  return date.replace('T', ' ').slice(0, 16)
}

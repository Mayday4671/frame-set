import type { CaseReviewAction, CaseStatus } from '~/types/admin'

/** 案例审核状态到中文展示文案的映射 */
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

/** 正式环境下各案例状态允许触发的审核动作 */
const reviewActions: Record<CaseStatus, CaseReviewAction[]> = {
  DRAFT: ['submit'],
  PENDING_REVIEW: ['publish', 'reject'],
  PUBLISHED: ['withdraw'],
  REJECTED: ['submit'],
  UNPUBLISHED: ['republish', 'submit'],
}

/** 本地测试模式下允许草稿/驳回案例跳过审核直接上架 */
const testReviewActions: Partial<Record<CaseStatus, CaseReviewAction[]>> = {
  DRAFT: ['publish'],
  REJECTED: ['publish'],
  UNPUBLISHED: ['republish'],
}

/** 返回指定状态在当前运行模式下可用的审核动作列表 */
export function caseReviewActions(status: CaseStatus, localTestMode: boolean) {
  return (localTestMode ? testReviewActions[status] : undefined) ?? reviewActions[status]
}

/** 返回审核动作对应的中文按钮文案 */
export function caseActionLabel(action: string, localTestMode: boolean) {
  return action === 'publish' && localTestMode ? '上架' : caseActionLabels[action] ?? action
}

/** 批量操作栏按钮的固定展示顺序 */
export const caseReviewOrder: CaseReviewAction[] = ['submit', 'publish', 'reject', 'republish', 'withdraw']

/** 将后端 ISO 时间字符串格式化为 `YYYY-MM-DD HH:mm` */
export function formatAdminTime(date: string) {
  return date.replace('T', ' ').slice(0, 16)
}

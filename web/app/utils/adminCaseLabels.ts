/** 将后台案例的状态和审核动作映射为界面文案。 */
import type { CaseReviewAction, CaseStatus } from '~/types/admin'

/** 案例状态到中文展示文案的映射 */
export const caseStatusLabels = {
  DRAFT: '草稿',
  PENDING_REVIEW: '待审核',
  PUBLISHED: '已上架',
  REJECTED: '已驳回',
  UNPUBLISHED: '已下架',
}

const caseActionLabels: Partial<Record<string, string>> = {
  submit: '提交审核',
  publish: '上架',
  reject: '驳回',
  withdraw: '下架',
  republish: '上架',
}

/** 各案例状态允许触发的上下架动作（仅上架/下架，无提交审核） */
const reviewActions: Record<CaseStatus, CaseReviewAction[]> = {
  DRAFT: ['publish'],
  PENDING_REVIEW: ['publish'],
  PUBLISHED: ['withdraw'],
  REJECTED: ['publish'],
  UNPUBLISHED: ['publish'],
}

/** 返回指定状态可用的上下架动作列表 */
export function caseReviewActions(status: CaseStatus) {
  return reviewActions[status]
}

/** 返回操作动作对应的中文按钮文案 */
export function caseActionLabel(action: string) {
  return caseActionLabels[action] ?? action
}

/** 批量操作栏按钮的固定展示顺序 */
export const caseReviewOrder: CaseReviewAction[] = ['publish', 'withdraw']

/** 将后端 ISO 时间字符串格式化为 `YYYY-MM-DD HH:mm` */
export function formatAdminTime(date: string) {
  return date.replace('T', ' ').slice(0, 16)
}

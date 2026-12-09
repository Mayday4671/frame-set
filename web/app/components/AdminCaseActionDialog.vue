<script setup lang="ts">
import { useToastManager } from 'reka-ui'
import type { AdminCaseDeletion, AdminCaseSummary, CaseReviewAction } from '~/types/admin'

export type CaseListAction = CaseReviewAction | 'delete'

/**
 * 后台案例/纯提示词单条与批量上架/下架/删除确认弹窗。
 * 统一封装单条与批量接口分发、通知提示及完成回调。
 */
const props = defineProps<{
  open: boolean
  action: CaseListAction
  targets: AdminCaseSummary[]
  entryName: string
  promptOnly: boolean
}>()

const emit = defineEmits<{
  'update:open': [value: boolean]
  'busy': [value: boolean]
  'completed': [ids: number[]]
}>()

const { mutate } = useAdminAuth()
const { add: notify } = useToastManager()

const busy = ref(false)
watch(busy, value => emit('busy', value))

const actionLabel = computed(() => props.action === 'delete' ? '删除' : caseActionLabel(props.action))
const title = computed(() => props.targets.length === 1
  ? `${actionLabel.value}${props.entryName}`
  : `${actionLabel.value} ${props.targets.length} 件${props.entryName}`)
const publicationPage = computed(() => props.promptOnly ? '纯提示词栏目' : '图库')
const description = computed(() => ({
  delete: '删除后，关联的收藏、反馈和操作记录会一并移除。',
  publish: `上架后，所选内容将在公开${publicationPage.value}展示。`,
  withdraw: `下架后，所选内容将不再在公开${publicationPage.value}展示。`,
})[props.action])
const isDestructive = computed(() => props.action === 'delete' || props.action === 'withdraw')

/** 控制弹窗显隐（执行请求期间禁止关闭） */
function setOpen(value: boolean) {
  if (!busy.value) emit('update:open', value)
}

/** 分发单条或批量上架/下架/删除请求，完成后弹出通知并回调父列表刷新 */
async function perform() {
  const ids = props.targets.map(item => item.id)
  if (busy.value || !ids.length) return
  busy.value = true
  try {
    let count = ids.length
    if (props.action === 'delete') {
      const result = ids.length === 1
        ? await mutate<AdminCaseDeletion>(`/api/admin/cases/${ids[0]}`, 'DELETE')
        : await mutate<AdminCaseDeletion>('/api/admin/cases/bulk-delete', 'POST', { ids })
      count = result.deleted
    } else if (ids.length === 1) {
      await mutate(`/api/admin/cases/${ids[0]}/review`, 'POST', { action: props.action, note: null })
    } else {
      const result = await mutate<{ updated: number }>('/api/admin/cases/bulk-review', 'POST', {
        ids,
        decision: { action: props.action, note: null },
      })
      count = result.updated
    }
    emit('update:open', false)
    notify({ status: 'success', title: count ? `已${actionLabel.value} ${count} 件${props.entryName}` : `所选${props.entryName}已删除` })
    emit('completed', ids)
  } catch (err) {
    emit('update:open', false)
    notify({
      status: 'error',
      title: `${actionLabel.value}失败`,
      description: adminErrorMessage(err, '操作未完成，请刷新列表后重试。'),
      duration: 6000,
    })
  } finally {
    busy.value = false
  }
}
</script>

<template>
  <UiDialog :open="open" :title="title" :description="description"
            :close-on-esc="!busy" :close-on-outside="!busy" @update:open="setOpen">
    <p v-if="targets.length === 1" class="mt-4 break-words text-sm">{{ targets[0]?.title }}</p>
    <template #footer>
      <UiButton type="button" variant="outline" :disabled="busy" @click="setOpen(false)">取消</UiButton>
      <UiButton type="button" :variant="isDestructive ? 'destructive' : 'default'"
                :disabled="busy" @click="perform">
        {{ busy ? '正在处理…' : `确认${actionLabel}` }}
      </UiButton>
    </template>
  </UiDialog>
</template>

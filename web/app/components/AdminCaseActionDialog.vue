<script setup lang="ts">
import { useToastManager } from 'reka-ui'
import type { AdminCaseDeletion, AdminCaseSummary, CaseReviewAction } from '~/types/admin'

export type CaseListAction = CaseReviewAction | 'delete'

/**
 * 后台案例/纯提示词单条与批量审核/删除确认弹窗。
 * 统一封装驳回原因校验、单条与批量接口分发、错误透传及完成回调。
 */
const props = defineProps<{
  open: boolean
  action: CaseListAction
  targets: AdminCaseSummary[]
  entryName: string
  promptOnly: boolean
  localTestMode: boolean
}>()

const emit = defineEmits<{
  'update:open': [value: boolean]
  'busy': [value: boolean]
  'completed': [ids: number[]]
}>()

const { mutate } = useAdminAuth()
const { add: notify } = useToastManager()

const busy = ref(false)
const error = ref('')
const note = ref('')

// 每次重新打开弹窗时重置上次错误与驳回备注。
watch(() => props.open, (isOpen) => {
  if (isOpen) {
    error.value = ''
    note.value = ''
  }
})
watch(busy, value => emit('busy', value))

const actionLabel = computed(() => props.action === 'delete' ? '删除' : caseActionLabel(props.action, props.localTestMode))
const title = computed(() => props.targets.length === 1
  ? `${actionLabel.value}${props.entryName}`
  : `${actionLabel.value} ${props.targets.length} 件${props.entryName}`)
const publicationPage = computed(() => props.promptOnly ? '纯提示词栏目' : '图库')
const description = computed(() => ({
  delete: '删除后，关联的收藏、反馈和审核记录会一并移除。',
  submit: '所选案例将进入待审核。',
  publish: props.localTestMode ? `所选内容将在本地测试${publicationPage.value}展示。` : `审核通过后，所选内容将在公开${publicationPage.value}展示。`,
  reject: '驳回原因会记入每件案例的审核记录。',
  republish: `所选内容将重新在公开${publicationPage.value}展示。`,
  withdraw: `所选内容将从公开${publicationPage.value}下架。`,
})[props.action])
const isDestructive = computed(() => props.action === 'delete' || props.action === 'withdraw' || props.action === 'reject')

function setOpen(value: boolean) {
  if (!busy.value) emit('update:open', value)
}

async function perform() {
  const ids = props.targets.map(item => item.id)
  const trimmedNote = note.value.trim() || null
  if (busy.value || !ids.length || (props.action === 'reject' && !trimmedNote)) return
  busy.value = true
  error.value = ''
  try {
    let count = ids.length
    if (props.action === 'delete') {
      const result = ids.length === 1
        ? await mutate<AdminCaseDeletion>(`/api/admin/cases/${ids[0]}`, 'DELETE')
        : await mutate<AdminCaseDeletion>('/api/admin/cases/bulk-delete', 'POST', { ids })
      count = result.deleted
    } else if (ids.length === 1) {
      await mutate(`/api/admin/cases/${ids[0]}/review`, 'POST', { action: props.action, note: trimmedNote })
    } else {
      const result = await mutate<{ updated: number }>('/api/admin/cases/bulk-review', 'POST', {
        ids,
        decision: { action: props.action, note: trimmedNote },
      })
      count = result.updated
    }
    emit('update:open', false)
    notify({ status: 'success', title: count ? `已${actionLabel.value} ${count} 件案例` : '所选案例已删除' })
    emit('completed', ids)
  } catch (err) {
    error.value = adminErrorMessage(err, '操作未完成，请刷新列表后重试。')
  } finally {
    busy.value = false
  }
}
</script>

<template>
  <UiDialog :open="open" :title="title" :description="description"
            :close-on-esc="!busy" :close-on-outside="!busy" @update:open="setOpen">
    <p v-if="targets.length === 1" class="mt-4 break-words text-sm">{{ targets[0]?.title }}</p>
    <ShadcnLabel v-if="action === 'reject'" class="mt-4 grid gap-2">驳回原因
      <UiTextarea :model-value="note" :disabled="busy" maxlength="1000" rows="3" required
                  @update:model-value="note = $event ?? ''" />
    </ShadcnLabel>
    <p v-if="error" class="mt-3 text-sm text-destructive" role="alert">{{ error }}</p>
    <template #footer>
      <UiButton type="button" variant="outline" :disabled="busy" @click="setOpen(false)">取消</UiButton>
      <UiButton type="button" :variant="isDestructive ? 'destructive' : 'default'"
                :disabled="busy || (action === 'reject' && !note.trim())" @click="perform">
        {{ busy ? '正在处理…' : `确认${actionLabel}` }}
      </UiButton>
    </template>
  </UiDialog>
</template>

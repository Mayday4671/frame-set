<script setup lang="ts">
import { useToastManager } from 'reka-ui'

/** 后台单条 X（Twitter）帖子快速抓取并直接上架弹窗。 */
const open = defineModel<boolean>('open', { required: true })
const emit = defineEmits<{ published: [] }>()
const { publish: publishPost } = useAdminXPostImport()
const { add: notify } = useToastManager()
const formId = useId()
const postLink = ref('')
const busy = ref(false)
const errorMessage = ref('')

function close(value: boolean) {
  if (busy.value) return
  open.value = value
}

async function publish() {
  const url = postLink.value.trim()
  if (!url || busy.value) return
  busy.value = true
  errorMessage.value = ''
  try {
    const { promptOnly } = await publishPost(url)
    emit('published')
    open.value = false
    notify({ status: 'success', title: promptOnly ? '纯提示词已上架' : '案例已上架' })
  } catch (error) {
    errorMessage.value = xPostImportError(error)
  } finally {
    busy.value = false
  }
}
</script>

<template>
  <UiDialog :open="open" title="从 X 导入" panel-class="max-w-[40rem]" :show-close="!busy"
            :close-on-outside="false" :close-on-esc="!busy" @update:open="close">
    <form :id="formId" class="mt-5 grid gap-3" @submit.prevent="publish">
      <ShadcnLabel :for="`${formId}-link`">X 帖子链接</ShadcnLabel>
      <UiInput :id="`${formId}-link`" v-model="postLink" type="url" placeholder="https://x.com/…/status/…"
               maxlength="2048" :disabled="busy" required />
      <p class="text-sm text-muted-foreground">抓取成功后将直接上架，请确认帖子来源和授权。</p>
      <p v-if="errorMessage" class="admin-error" role="alert">{{ errorMessage }}</p>
    </form>
    <template #footer>
      <UiButton type="button" variant="outline" :disabled="busy" @click="close(false)">取消</UiButton>
      <UiButton type="submit" :form="formId" :disabled="busy || !postLink.trim()">
        {{ busy ? '正在抓取并上架…' : '抓取并上架' }}
      </UiButton>
    </template>
  </UiDialog>
</template>

<script setup lang="ts">
import { useToastManager } from 'reka-ui'
import type { AdminOption } from '~/types/admin'

interface XPostPreview {
  title: string
  author: string
  sourceUrl: string
  prompt: string
  language: string
  images: string[]
}

const open = defineModel<boolean>('open', { required: true })
const emit = defineEmits<{ published: [] }>()
const { mutate } = useAdminAuth()
const request = useRequestFetch()
const { read: readImage } = useAdminCaseImageSize()
const { add: notify } = useToastManager()
const formId = useId()
const postLink = ref('')
const busy = ref(false)
const errorMessage = ref('')
const defaultTagKeys = ['gpt-image2-5', 'gpt-image']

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
    const [post, sources, tags] = await Promise.all([
      request<XPostPreview>('/api/admin/cases/x-post-preview', { query: { url }, retry: 0 }),
      request<AdminOption[]>('/api/admin/case-sources', { retry: 0 }),
      request<AdminOption[]>('/api/admin/case-tags', { query: { q: 'GPT Image' }, retry: 0 }).catch(() => []),
    ])
    const source = sources.find(item => item.key === 'x') ?? sources.find(item => item.key === 'twitter')
    if (!post.prompt.trim() || !source) {
      errorMessage.value = !post.prompt.trim() ? '此帖子没有可用的提示词。'
        : '请先在字典管理中启用 X 来源。'
      return
    }

    const images = post.images.map(imageUrl => ({ url: imageUrl, width: '', height: '', reading: false, error: '' }))
    const checked = await Promise.all(images.map(readImage))
    const failed = checked.indexOf(false)
    if (failed >= 0) {
      errorMessage.value = `第 ${failed + 1} 张图片读取失败。${images[failed]?.error ?? ''}`
      return
    }

    const promptOnly = images.length === 0
    const manifest = {
      version: 1,
      source: { key: source.key, name: source.name },
      cases: [{
        externalId: post.sourceUrl.split('/').at(-1),
        title: post.title,
        author: post.author,
        sourceUrl: post.sourceUrl,
        category: 'portrait',
        model: { key: 'chatgpt', name: 'ChatGPT' },
        rights: {},
        prompt: { original: post.prompt, language: post.language },
        tags: tags.filter(tag => defaultTagKeys.includes(tag.key)).map(({ key, name }) => ({ key, name })),
        images: images.map(image => ({
          url: image.url, width: Number(image.width), height: Number(image.height), alt: post.title,
        })),
        promptOnly,
      }],
    }
    const form = new FormData()
    form.append('manifest', new Blob([JSON.stringify(manifest)], { type: 'application/json' }), 'manifest.json')
    await mutate('/api/admin/cases/x-post', 'POST', form)
    emit('published')
    open.value = false
    notify({ status: 'success', title: promptOnly ? '纯提示词已上架' : '案例已上架' })
  } catch (error) {
    const status = adminRequestStatus(error)
    errorMessage.value = status === 404 ? '这条帖子暂时无法公开读取，请检查链接。'
      : status === 429 ? '抓取请求过多，请稍后再试。'
      : adminErrorMessage(error, '暂时无法抓取或上架，请稍后重试。')
  } finally {
    busy.value = false
  }
}
</script>

<template>
  <UiDialog :open="open" title="从 X 导入" panel-class="max-w-[720px]"
            :close-on-outside="false" :close-on-esc="!busy" @update:open="close">
    <form :id="formId" class="space-y-3" @submit.prevent="publish">
      <ShadcnLabel :for="`${formId}-link`">X 帖子链接</ShadcnLabel>
      <UiInput :id="`${formId}-link`" v-model="postLink" type="url" placeholder="https://x.com/…/status/…"
               maxlength="2048" :disabled="busy" required />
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

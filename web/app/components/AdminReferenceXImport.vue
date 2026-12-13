<script setup lang="ts">
/** 从公开 X 帖子预览并选取配图，每张图作为一件可独立选用的服装或姿势素材。 */
import { useToastManager } from 'reka-ui'
import type { XPostPreview } from '~/composables/useAdminXPostImport'
import type { ReferenceImportResult, ReferenceInput, ReferenceVariant } from '~/types/reference'

const props = defineProps<{ library: 'pose' | 'costume' }>()
const open = defineModel<boolean>('open', { required: true })
const emit = defineEmits<{ imported: [] }>()
const { preview } = useAdminXPostImport()
const { read } = useAdminCaseImageSize()
const { mutate } = useAdminAuth()
const { add: notify } = useToastManager()
const formId = useId()
const link = ref('')
const post = shallowRef<XPostPreview>()
const title = ref('')
const variant = ref<ReferenceVariant>(props.library === 'pose' ? 'mannequin' : 'reference')
const publish = ref(true)
const sensitive = ref(false)
const busy = ref(false)
const selected = reactive(new Set<number>())

function selectAll(value: boolean) {
  selected.clear()
  if (value) post.value?.images.forEach((_, index) => selected.add(index))
}

async function loadPost() {
  const result = await preview(link.value.trim())
  if (!result.images.length) throw new Error('这条帖子没有可导入的图片，请换一个链接。')
  post.value = result
  const line = result.prompt.trim().split(/\r?\n/)[0]?.trim()
  title.value = line && line.length <= 40 && !line.startsWith('http') ? line : result.title
  sensitive.value = result.sensitive
  publish.value = true
  selectAll(true)
}

async function save(current: XPostPreview) {
  const author = current.author.slice(1).toLowerCase()
  const key = author.replace(/_+/g, '-').replace(/^-|-$/g, '') || 'x'
  const source = { key, name: 'X ' + current.author, url: current.sourceUrl }
  const postId = current.sourceUrl.split('/').at(-1)
  // 始终按原帖序号生成编号，分次勾选、重新抓取或更改标题都不会改变同一张图的身份。
  const pictures = current.images.map((url, index) => ({
    url, index, width: '', height: '', reading: false, error: '',
  })).filter(image => selected.has(image.index))
  const checked = await Promise.all(pictures.map(read))
  const failed = pictures[checked.indexOf(false)]
  if (failed) throw new Error(`第 ${failed.index + 1} 张图片读取失败。${failed.error}`)
  const items: ReferenceInput[] = pictures.map(image => {
    const number = String(image.index + 1).padStart(2, '0')
    const name = title.value.trim() + (current.images.length > 1 ? ' · ' + number : '')
    return {
      library: props.library, externalId: `${key}-${postId}-${number}`, title: name,
      source, author: current.author, sensitive: sensitive.value, facets: [],
      images: [{ url: image.url, width: Number(image.width), height: Number(image.height),
        variant: variant.value, alt: name }],
    }
  })
  const result = await mutate<ReferenceImportResult>('/api/admin/references/import?skipExisting=true', 'POST', {
    version: 1, publish: publish.value, items,
  })
  const skipped = items.length - result.processed
  notify({ status: 'success', title: `已导入 ${result.processed} 条${getReferenceLibrary(props.library).short}素材`,
    description: skipped ? `已跳过 ${skipped} 条重复素材` : undefined })
  open.value = false
  emit('imported')
}

async function submit() {
  if (busy.value || !link.value.trim() || (post.value && (!selected.size || !title.value.trim()))) return
  busy.value = true
  try {
    if (post.value) await save(post.value)
    else await loadPost()
  } catch (error) {
    notify({ status: 'error', title: '帖子导入失败', description: xPostImportError(error) })
  } finally {
    busy.value = false
  }
}
</script>

<template>
  <UiDialog :open="open" :title="'从 X 导入 · ' + getReferenceLibrary(library).navLabel"
            panel-class="reference-x-import max-w-[44rem]" :show-close="!busy" :close-on-outside="false"
            :close-on-esc="!busy" @update:open="value => { if (!busy) open = value }">
    <form :id="formId" class="mt-4 grid gap-4" @submit.prevent="submit">
      <div class="grid gap-2">
        <ShadcnLabel :for="formId + '-link'">X 帖子链接</ShadcnLabel>
        <UiInput :id="formId + '-link'" v-model="link" type="url" required maxlength="2048"
                 placeholder="https://x.com/…/status/…" :disabled="busy" @update:model-value="post = undefined" />
      </div>
      <template v-if="post">
        <div class="flex items-center justify-between gap-2 text-sm">
          <span>{{ post.author }} · 已选 {{ selected.size }} / {{ post.images.length }} 张</span>
          <UiButton type="button" variant="outline" size="sm" :disabled="busy" @click="selectAll(selected.size !== post.images.length)">
            {{ selected.size === post.images.length ? '取消全选' : '全选' }}
          </UiButton>
        </div>
        <div class="grid grid-cols-3 gap-2 sm:grid-cols-6" role="group" aria-label="选择帖子配图">
          <AdminMediaThumbnail v-for="(url, index) in post.images" :key="url" class="aspect-[4/5] w-full"
                               :active="selected.has(index)" :disabled="busy" :aria-label="'第 ' + (index + 1) + ' 张配图'"
                               @click="selected.has(index) ? selected.delete(index) : selected.add(index)">
            <img :src="url" class="size-full object-contain" alt="" referrerpolicy="no-referrer">
          </AdminMediaThumbnail>
        </div>
        <div class="flex items-end gap-3">
          <div class="grid min-w-0 flex-1 gap-2">
            <ShadcnLabel :for="formId + '-title'">素材标题</ShadcnLabel>
            <UiInput :id="formId + '-title'" v-model="title" :disabled="busy" required maxlength="170" />
          </div>
          <UiSelect v-if="library === 'pose'" v-model="variant" :options="referenceVariantOptions"
                    label="图片类型" class="w-32" portal-to=".reference-x-import" :disabled="busy" />
        </div>
        <div class="flex flex-wrap items-center gap-5">
          <label class="flex items-center gap-2 text-sm"><ShadcnCheckbox v-model="sensitive" :disabled="busy" />敏感内容</label>
          <label class="flex items-center gap-2 text-sm"><ShadcnCheckbox v-model="publish" :disabled="busy" />导入后立即发布</label>
        </div>
      </template>
      <p v-else class="text-sm text-muted-foreground">每张配图单独入库，已导入的素材会自动跳过。</p>
    </form>
    <template #footer>
      <UiButton type="button" variant="outline" :disabled="busy" @click="open = false">取消</UiButton>
      <UiButton type="submit" :form="formId" :disabled="busy || !link.trim() || (!!post && (!selected.size || !title.trim()))">
        {{ post ? (busy ? '正在导入…' : '导入 ' + selected.size + ' 张') : (busy ? '正在抓取…' : '抓取预览') }}
      </UiButton>
    </template>
  </UiDialog>
</template>

<script setup lang="ts">
import { ImagePlus, Plus, Upload, X } from '@lucide/vue'
import { TabsContent, TabsList, TabsRoot, TabsTrigger } from 'reka-ui'
import type { ReferenceDictionaryOption, ReferenceImage, ReferenceInput, ReferenceVariant, ReferenceView } from '~/types/reference'

const props = defineProps<{ editing: boolean; busy: boolean; error: string; initialImage?: number }>()
const input = defineModel<ReferenceInput>({ required: true })
const emit = defineEmits<{ save: [body: ReferenceInput | FormData]; close: [] }>()
const formId = useId()
const tab = ref('basic')
const activeImage = ref(props.initialImage ?? 0)
const { picker, chooseFiles, selectFiles, fileName, isStored, release, clearFile, reading, uploadError, payload } =
  useReferenceUploads(input, activeImage)
const locked = computed(() => props.busy || reading.value)
const group = ref(referenceFacetGroups[input.value.library][0].key as string)
const tagKey = ref('_none')
const groups = computed(() => referenceFacetGroups[input.value.library].map(item => ({ value: item.key, label: item.label })))
const dictionaryPath = computed(() => '/api/admin/references/dictionary/' + input.value.library + '/' + group.value)
const { data: dictionary, status: dictionaryStatus, error: dictionaryError, refresh: refreshDictionary } =
  useLazyFetch<ReferenceDictionaryOption[]>(dictionaryPath)
const availableTags = computed(() => (dictionary.value ?? []).filter(option =>
  option.enabled && !input.value.facets.some(tag => tag.group === group.value && tag.key === option.key)))
const tagOptions = computed(() => [{ value: '_none', label: '选择字典选项' },
  ...availableTags.value.map(option => ({ value: option.key, label: option.name }))])
const tabItems = [{ value: 'basic', label: '基本资料' }, { value: 'facets', label: '筛选标签' }, { value: 'images', label: '参考图片' }]
watch(dictionaryPath, () => { tagKey.value = '_none' })

/** 从当前字典组追加筛选标签（上限 24 个；若选中敏感标签则自动勾选敏感标记） */
function addTag() {
  if (dictionaryStatus.value !== 'success' || input.value.facets.length >= 24) return
  const option = availableTags.value.find(item => item.key === tagKey.value)
  if (!option) return
  input.value.facets.push({ group: group.value, key: option.key, label: option.name })
  if (option.contentSensitive) input.value.sensitive = true
  tagKey.value = '_none'
}

/** 追加一条空白参考图片配置项（单素材最多 20 张图）并切换到该标签 */
function addImage() {
  if (input.value.images.length >= 20) return
  input.value.images.push({ url: '', variant: input.value.library === 'pose' ? 'mannequin' : 'reference' })
  activeImage.value = input.value.images.length - 1
}

/** 移除指定下标的参考图并调整当前激活标签下标 */
function removeImage(index: number) {
  release(input.value.images[index]!.url)
  input.value.images.splice(index, 1)
  activeImage.value = Math.min(index, input.value.images.length - 1)
}

/** 将宽高输入框文本转换为数值或 null */
function dimension(image: ReferenceImage, key: 'width' | 'height', value: string) {
  image[key] = value === '' ? null : Number(value)
}

/** 执行全表单 HTML5 约束校验，若隐藏标签页内有非法项则自动切回对应分区并聚焦提示 */
async function submit(event: Event) {
  if (locked.value) return
  uploadError.value = ''
  const form = event.currentTarget as HTMLFormElement
  const invalid = form.querySelector<HTMLInputElement | HTMLTextAreaElement>('input:invalid, textarea:invalid')
  if (!invalid) {
    emit('save', payload())
    return
  }
  tab.value = invalid.closest<HTMLElement>('[data-reference-tab]')?.dataset.referenceTab ?? 'basic'
  const image = invalid.closest<HTMLElement>('[data-reference-image]')?.dataset.referenceImage
  if (image) activeImage.value = Number(image)
  await nextTick()
  invalid.reportValidity()
  invalid.focus()
}
</script>

<template>
  <AdminReferenceImages v-model="activeImage" :images="input.images" :title="input.title" editing :busy="locked"
                        :dialog-title="editing ? '编辑参考素材' : '新增参考素材'" @close="emit('close')" @files="selectFiles">
    <template #upload>
      <button type="button" class="reference-upload" :disabled="locked" @click="picker?.click()">
        <ImagePlus class="size-8 text-primary" aria-hidden="true" />
        <strong class="text-base text-foreground">{{ reading ? '正在读取图片…' : '点击上传或拖入图片' }}</strong>
        <span>JPG / PNG · 每张最多 6 MiB · 支持多选</span>
      </button>
    </template>
    <form :id="formId" class="reference-editor" novalidate @submit.prevent="submit">
      <input ref="uploadPicker" type="file" accept="image/jpeg,image/png" multiple hidden :disabled="locked" @change="chooseFiles">
      <TabsRoot v-model="tab" class="min-w-0">
        <TabsList class="reference-tabs" aria-label="参考素材编辑分区">
          <TabsTrigger v-for="item in tabItems" :key="item.value" :value="item.value" type="button" class="reference-tab">
            {{ item.label }}
          </TabsTrigger>
        </TabsList>
        <p v-if="uploadError || error" class="admin-error mt-3" role="alert">{{ uploadError || error }}</p>
        <TabsContent v-show="tab === 'basic'" value="basic" force-mount data-reference-tab="basic" class="reference-section">
          <div class="admin-form-grid">
            <ShadcnLabel class="admin-field grid">标题 <UiInput v-model="input.title" maxlength="180" required /></ShadcnLabel>
            <ShadcnLabel class="admin-field grid">图库
              <UiInput :model-value="getReferenceLibrary(input.library).navLabel" readonly />
            </ShadcnLabel>
            <ShadcnLabel class="admin-field grid">来源名称 <UiInput v-model="input.source.name" maxlength="180" required /></ShadcnLabel>
            <ShadcnLabel class="admin-field grid">来源编码
              <UiInput v-model="input.source.key" :readonly="editing" maxlength="80" pattern="[a-z0-9]+(?:-[a-z0-9]+)*" required />
            </ShadcnLabel>
            <ShadcnLabel class="admin-field grid">原站编号 <UiInput v-model="input.externalId" :readonly="editing" maxlength="180" required /></ShadcnLabel>
            <ShadcnLabel class="admin-field grid">原始页面 <UiInput v-model="input.source.url" type="url" maxlength="2048" required /></ShadcnLabel>
            <ShadcnLabel class="admin-field grid">作者 <UiInput :model-value="input.author || ''" maxlength="180" @update:model-value="input.author = $event || null" /></ShadcnLabel>
            <ShadcnLabel class="admin-field grid">授权 <UiInput :model-value="input.license || ''" maxlength="180" @update:model-value="input.license = $event || null" /></ShadcnLabel>
            <ShadcnLabel v-if="input.library === 'portrait'" class="admin-field grid">热榜名次
              <UiInput :model-value="input.popularityRank?.toString() || ''" type="number" min="1" max="10"
                       @update:model-value="input.popularityRank = $event ? Number($event) : null" />
            </ShadcnLabel>
            <div class="admin-check self-end py-2" :class="{ 'col-span-full': input.library !== 'portrait' }">
              <ShadcnCheckbox :id="formId + '-sensitive'" :model-value="input.sensitive" @update:model-value="input.sensitive = $event === true" />
              <ShadcnLabel :for="formId + '-sensitive'">敏感素材（安全模式隐藏）</ShadcnLabel>
            </div>
            <ShadcnLabel class="admin-field grid">说明 <UiTextarea v-model="input.description" maxlength="1200" rows="4" /></ShadcnLabel>
            <ShadcnLabel class="admin-field grid">提示词 <UiTextarea v-model="input.prompt" maxlength="12000" rows="4" /></ShadcnLabel>
          </div>
        </TabsContent>
        <TabsContent v-show="tab === 'facets'" value="facets" force-mount data-reference-tab="facets" class="reference-section admin-stack">
          <div v-if="input.facets.length" class="reference-chips">
            <UiBadge v-for="(facet, index) in input.facets" :key="facet.group + ':' + facet.key" variant="outline">
              {{ groups.find(item => item.value === facet.group)?.label }} · {{ facet.label }}
              <UiButton type="button" variant="ghost" size="icon" class="size-6" :aria-label="'移除 ' + facet.label" @click="input.facets.splice(index, 1)"><X aria-hidden="true" /></UiButton>
            </UiBadge>
          </div>
          <div class="admin-form-grid">
            <div class="admin-field">筛选组
              <UiSelect v-model="group" :options="groups" label="筛选组" class="w-full" portal-to=".admin-reference-editor" />
            </div>
            <div class="admin-field">字典选项
              <UiSelect v-model="tagKey" :options="tagOptions" label="字典选项" class="w-full" portal-to=".admin-reference-editor" />
            </div>
            <div class="flex items-end">
              <UiButton type="button" variant="outline" :disabled="input.facets.length >= 24 || tagKey === '_none' || dictionaryStatus !== 'success'"
                        @click="addTag"><Plus aria-hidden="true" /> 添加标签</UiButton>
            </div>
            <p v-if="dictionaryError" class="flex items-center gap-2 text-sm text-muted-foreground" role="alert">
              字典加载失败 <UiButton type="button" variant="outline" size="sm" @click="refreshDictionary()">重试</UiButton>
            </p>
          </div>
        </TabsContent>
        <TabsContent v-show="tab === 'images'" value="images" force-mount data-reference-tab="images" class="reference-section">
          <div class="mb-4 flex flex-wrap items-center gap-2">
            <strong class="mr-auto">{{ activeImage === 0 ? '封面' : '图片 ' + (activeImage + 1) }} · 共 {{ input.images.length }} 张</strong>
            <UiButton type="button" size="sm" variant="outline" :disabled="locked" @click="picker?.click()">
              <Upload aria-hidden="true" />{{ input.images[activeImage]?.url ? '替换图片' : '本地上传' }}
            </UiButton>
            <UiButton type="button" size="sm" variant="outline" :disabled="locked || input.images.length >= 20" @click="addImage"><Plus aria-hidden="true" /> 添加图片</UiButton>
            <UiButton v-if="input.images.length > 1" type="button" size="sm" variant="destructive-outline" :disabled="locked" @click="removeImage(activeImage)">移除图片</UiButton>
          </div>
          <div v-for="(image, index) in input.images" v-show="activeImage === index" :key="index"
               :data-reference-image="index" class="admin-form-grid">
            <div v-if="fileName(image.url) || isStored(image.url)" class="flex min-w-0 items-center gap-2 rounded-lg bg-muted px-3 py-2 sm:col-span-2">
              <span class="flex-1 truncate text-sm">{{ fileName(image.url) || '已上传的本地图片' }}</span>
              <UiButton type="button" variant="outline" size="sm" :disabled="locked" @click="clearFile(image)">改用网址</UiButton>
            </div>
            <ShadcnLabel v-else class="admin-field grid sm:col-span-2">图片地址 <UiInput v-model="image.url" type="url" maxlength="2048" required /></ShadcnLabel>
            <ShadcnLabel v-if="!fileName(image.url) && !isStored(image.url)" class="admin-field grid sm:col-span-2">缩略图地址
              <UiInput :model-value="image.thumbnailUrl || ''" type="url" maxlength="2048" @update:model-value="image.thumbnailUrl = $event || null" />
            </ShadcnLabel>
            <div class="admin-field">图片类型
              <UiSelect :model-value="image.variant" :options="referenceVariantOptions" :label="'图片 ' + (index + 1) + ' 类型'" portal-to=".admin-reference-editor" class="w-full"
                        @update:model-value="image.variant = $event as ReferenceVariant" />
            </div>
            <div class="admin-field">镜头角度
              <UiSelect :model-value="image.view || '_none'" :options="[{ value: '_none', label: '未标注' }, ...referenceViewOptions]"
                        :label="'图片 ' + (index + 1) + ' 角度'" portal-to=".admin-reference-editor" class="w-full"
                        @update:model-value="image.view = $event === '_none' ? null : $event as ReferenceView" />
            </div>
            <ShadcnLabel class="admin-field grid">宽度 <UiInput :model-value="image.width?.toString() || ''" type="number" min="1" max="20000" :readonly="Boolean(fileName(image.url))" :required="Boolean(image.height)" @update:model-value="dimension(image, 'width', $event)" /></ShadcnLabel>
            <ShadcnLabel class="admin-field grid">高度 <UiInput :model-value="image.height?.toString() || ''" type="number" min="1" max="20000" :readonly="Boolean(fileName(image.url))" :required="Boolean(image.width)" @update:model-value="dimension(image, 'height', $event)" /></ShadcnLabel>
            <ShadcnLabel class="admin-field grid sm:col-span-2">图片说明 <UiInput :model-value="image.alt || ''" maxlength="180" @update:model-value="image.alt = $event || null" /></ShadcnLabel>
          </div>
        </TabsContent>
      </TabsRoot>
    </form>
    <template #footer>
      <UiButton type="button" variant="outline" :disabled="locked" @click="emit('close')">取消</UiButton>
      <UiButton type="submit" :form="formId" :disabled="locked">{{ busy ? '正在保存…' : '保存素材' }}</UiButton>
    </template>
  </AdminReferenceImages>
</template>

<style scoped>
.reference-upload {
  display: grid;
  place-content: center;
  justify-items: center;
  gap: 10px;
  cursor: pointer;
  color: var(--muted-foreground);
  background: var(--muted);
  font-size: 13px;
}
.reference-upload:is(:hover, :focus-visible) { background: var(--selected); }
.reference-tabs { display: flex; flex-wrap: wrap; gap: 1.75em; border-bottom: 1px solid var(--border); }
.reference-tab {
  color: var(--muted-foreground);
  font-weight: 500;
  padding-block: .1em .8em;
  margin-bottom: -1px;
  border-bottom: 2px solid transparent;
}
.reference-tab:hover, .reference-tab[data-state=active] { color: var(--primary); }
.reference-tab[data-state=active] { border-color: currentColor; font-weight: 600; }
.reference-section { padding-block-start: 1.2rem; }
.reference-section :deep(input[readonly]) { color: var(--muted-foreground); background: var(--muted); }
</style>

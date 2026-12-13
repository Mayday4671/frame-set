<script setup lang="ts">
import { TabsContent, TabsList, TabsRoot, TabsTrigger, useToastManager } from 'reka-ui'
import type { AdminCaseFields } from '~/types/admin'

/** 后台案例与纯提示词通用编辑表单壳，承载基础信息字段、标签选择与多图逐图提示词切换。 */
const props = defineProps<{
  formId: string
  title: string
  imageTabs: { key: string; src?: string | null }[]
  values: AdminCaseFields
  categories: { value: string; label: string }[]
  requireRights?: boolean
  allowBlankOriginal?: boolean
  promptOnly?: boolean
  inline?: boolean
}>()
const activeImage = defineModel<string>('image', { required: true })
const emit = defineEmits<{ save: []; size: [width: number, height: number] }>()
const { add: notify } = useToastManager()
const activeTab = ref('basic')
const activeIndex = computed(() => props.imageTabs.findIndex(item => item.key === activeImage.value))
const preview = computed(() => props.imageTabs[activeIndex.value]?.src)
defineExpose({ showImages: () => { activeTab.value = 'images' } })
const tabs = computed(() => [
  { value: 'basic', label: '基本资料' },
  { value: 'prompt', label: '作品提示词' },
  ...(!props.promptOnly ? [{ value: 'images', label: '图片管理' }] : []),
])
watch(() => props.promptOnly, (promptOnly) => {
  if (promptOnly && activeTab.value === 'images') activeTab.value = 'prompt'
})

async function validate(event: Event) {
  const form = event.currentTarget as HTMLFormElement
  const invalid = form.querySelector<HTMLInputElement | HTMLTextAreaElement>('input:invalid, textarea:invalid')
  if (invalid) {
    activeTab.value = invalid.closest<HTMLElement>('[data-case-tab]')?.dataset.caseTab ?? 'basic'
    const image = invalid.closest<HTMLElement>('[data-case-image]')?.dataset.caseImage
    if (image) activeImage.value = image
    await nextTick()
    invalid.reportValidity()
    invalid.focus()
    return
  }
  if (!props.values.category || (props.requireRights && !props.values.rights.license.trim())) {
    activeTab.value = 'basic'
    notify({
      status: 'error',
      title: '请完善必填项',
      description: props.values.category ? '请选择授权类型。' : '请选择分类。',
      duration: 5000,
    })
    return
  }
  emit('save')
}
</script>

<template>
  <form :id="formId" class="admin-case-editor-form" :class="{ 'admin-media-split': !inline }" :aria-label="title" novalidate @submit.prevent="validate">
    <div v-if="!promptOnly && !inline" class="admin-editor-stage admin-media-art">
      <ReferenceImageViewer v-if="preview" :src="preview" :alt="values.title || '图片预览'" plain
                            @size="(width, height) => emit('size', width, height)" />
      <slot v-else name="empty-preview">
        <UiButton type="button" variant="outline" @click="activeTab = 'images'">检查图片链接</UiButton>
      </slot>
    </div>
    <TabsRoot class="admin-editor-fields" :class="{ 'admin-media-fields': !inline }" :model-value="activeTab" @update:model-value="activeTab = String($event)">
      <AdminCaseImageTabList v-if="!promptOnly && (imageTabs.length > 1 || $slots['image-actions'])"
                             v-model="activeImage" :items="imageTabs">
        <slot name="image-actions" />
      </AdminCaseImageTabList>
      <div class="admin-case-editor-header">
        <TabsList aria-label="案例编辑分区" class="admin-case-editor-tabs">
          <TabsTrigger v-for="tab in tabs" :key="tab.value" :value="tab.value" type="button" class="admin-case-editor-tab">
            {{ tab.label }}
          </TabsTrigger>
        </TabsList>
      </div>
      <TabsContent v-show="activeTab === 'basic'" force-mount value="basic" data-case-tab="basic" class="admin-case-editor-section">
        <AdminCaseFields :values="values" :categories="categories" :require-rights="requireRights">
          <template #source><slot name="source" /></template>
        </AdminCaseFields>
      </TabsContent>
      <TabsContent v-show="activeTab === 'prompt'" force-mount value="prompt" data-case-tab="prompt" class="admin-case-editor-section">
        <AdminPromptFields v-model="values.prompt" :allow-blank-original="allowBlankOriginal" />
      </TabsContent>
      <TabsContent v-if="!promptOnly" v-show="activeTab === 'images'" force-mount value="images" data-case-tab="images" class="admin-case-editor-section">
        <slot name="images" />
      </TabsContent>
    </TabsRoot>
  </form>
</template>

<script setup lang="ts">
import { TabsContent, TabsList, TabsRoot, TabsTrigger } from 'reka-ui'
import type { AdminCaseFields } from '~/types/admin'

const props = defineProps<{
  formId: string
  title: string
  values: AdminCaseFields
  categories: { value: string; label: string }[]
  problem?: string
  requireRights?: boolean
  allowBlankOriginal?: boolean
  promptOnly?: boolean
}>()
const activeImage = defineModel<string>('image', { required: true })
const emit = defineEmits<{ save: [] }>()
const activeTab = ref('basic')
const localProblem = ref('')
defineExpose({ showImages: () => { activeTab.value = 'images' } })
const tabs = computed(() => [
  { value: 'basic', label: '基本资料' },
  { value: 'prompt', label: '作品提示词' },
  ...(!props.promptOnly ? [{ value: 'images', label: '图片' }] : []),
])
watch(() => props.promptOnly, (promptOnly) => {
  if (promptOnly && activeTab.value === 'images') activeTab.value = 'prompt'
})

async function validate(event: Event) {
  const form = event.currentTarget as HTMLFormElement
  localProblem.value = ''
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
    localProblem.value = props.values.category ? '请选择授权类型。' : '请选择分类。'
    return
  }
  emit('save')
}
</script>

<template>
  <UiCard :id="formId" as="form" class="admin-case-editor-form" novalidate @submit.prevent="validate">
    <TabsRoot :model-value="activeTab" @update:model-value="activeTab = String($event)">
      <div class="admin-case-editor-header">
        <h2 class="text-base font-semibold">{{ title }}</h2>
        <TabsList aria-label="案例编辑分区" class="admin-case-editor-tabs">
          <TabsTrigger v-for="tab in tabs" :key="tab.value" :value="tab.value" type="button" class="admin-case-editor-tab">
            {{ tab.label }}
          </TabsTrigger>
        </TabsList>
      </div>
      <p v-if="localProblem || problem" class="admin-error mx-4 mt-4 sm:mx-5" role="alert">{{ localProblem || problem }}</p>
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
  </UiCard>
</template>

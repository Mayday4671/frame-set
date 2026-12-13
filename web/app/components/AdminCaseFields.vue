<script setup lang="ts">
/** 编辑图文案例的分类、模型与来源，兼容历史字典选项。 */
import { Plus, X } from '@lucide/vue'
import type { AdminCaseFields, AdminOption } from '~/types/admin'

const props = defineProps<{ values: AdminCaseFields; categories: { value: string; label: string }[]; requireRights?: boolean }>()
const currentModel = props.values.model.key
const { data: models, error: modelError, refresh: retryModels } = useAdminRead<AdminOption[]>('/api/admin/case-models', { current: currentModel })
const modelOptions = computed(() => {
  const items = models.value ?? []
  const fallback = props.values.model.key && !items.some(item => item.key === props.values.model.key)
    ? [props.values.model] : []
  return [{ value: '__none__', label: '未指定' }, ...[...items, ...fallback].map(item => ({ value: item.key, label: item.name }))]
})
const modelKey = computed({
  get: () => props.values.model.key || '__none__',
  set(key: string) {
    if (key === '__none__') props.values.model = { key: '', name: '' }
    else {
      const model = models.value?.find(option => option.key === key)
      if (model) props.values.model = { ...model }
    }
  },
})

const licenses = ['CC BY 4.0', 'CC BY-SA 4.0', 'CC BY-NC 4.0', 'CC0 1.0']
const licenseOptions = [
  { value: '__none__', label: '待补授权' },
  ...licenses.map(license => ({ value: license, label: license })),
  { value: '__custom__', label: '其他授权' },
]
const customLicense = ref(Boolean(props.values.rights.license) && !licenses.includes(props.values.rights.license))
const licenseChoice = computed({
  get: () => customLicense.value ? '__custom__' : props.values.rights.license || '__none__',
  set(value: string) {
    customLicense.value = value === '__custom__'
    props.values.rights.license = value === '__none__' || customLicense.value ? '' : value
  },
})
</script>

<template>
  <div class="admin-stack">
    <div class="admin-form-grid">
      <ShadcnLabel class="admin-field grid">标题 <UiInput v-model="values.title" maxlength="180" required /></ShadcnLabel>
      <ShadcnLabel class="admin-field grid">作者署名 <UiInput v-model="values.author" maxlength="180" /></ShadcnLabel>
      <div class="admin-field">分类
        <UiSelect v-model="values.category" :options="categories" label="分类" placeholder="选择分类" portal-to=".admin-case-dialog-editor" class="w-full" />
      </div>
      <div class="admin-field">模型
        <UiSelect v-model="modelKey" :options="modelOptions" label="模型" portal-to=".admin-case-dialog-editor" class="w-full" />
        <UiButton v-if="modelError" type="button" size="sm" variant="outline" @click="retryModels()">重新加载模型</UiButton>
      </div>
      <slot name="source" />
      <ShadcnLabel class="admin-field grid">来源链接 <UiInput v-model="values.sourceUrl" type="url" maxlength="2048" required /></ShadcnLabel>
      <div class="admin-field">授权类型
        <UiSelect v-model="licenseChoice" :options="licenseOptions" label="授权类型" portal-to=".admin-case-dialog-editor" class="w-full" />
      </div>
      <ShadcnLabel class="admin-field grid">授权依据链接 <UiInput v-model="values.rights.evidenceUrl" type="url" maxlength="2048" :required="requireRights" /></ShadcnLabel>
      <ShadcnLabel v-if="customLicense" class="admin-field grid">其他授权 <UiInput v-model="values.rights.license" maxlength="150" required /></ShadcnLabel>
    </div>
    <div class="admin-field">
      <span>标签</span>
      <div class="flex min-h-10 flex-wrap items-center gap-2 rounded-md border border-border bg-background p-2">
        <UiBadge v-for="(tag, index) in values.tags" :key="tag.key" variant="outline" class="max-w-full gap-1 bg-muted py-0 pl-2 pr-0.5">
          <span class="truncate">{{ tag.name }}</span>
          <UiButton type="button" variant="ghost" size="icon" class="size-6" :aria-label="`移除标签 ${tag.name}`"
                    @click="values.tags.splice(index, 1)"><X class="size-3" aria-hidden="true" /></UiButton>
        </UiBadge>
        <ShadcnPopover>
          <ShadcnPopoverTrigger as-child>
            <UiButton type="button" variant="outline" size="sm" class="h-7 gap-1 px-2">
              <Plus class="size-3.5" aria-hidden="true" /> 添加标签
            </UiButton>
          </ShadcnPopoverTrigger>
          <ShadcnPopoverContent portal-to=".admin-case-dialog-editor" align="start" class="z-[100] w-72 p-2">
            <AdminCaseTagPicker v-model="values.tags" />
          </ShadcnPopoverContent>
        </ShadcnPopover>
      </div>
    </div>
  </div>
</template>

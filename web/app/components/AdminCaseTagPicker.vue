<script setup lang="ts">
/** 从标签字典检索并维护当前案例选中的标签。 */
import { Check, Search } from '@lucide/vue'
import { refDebounced } from '@vueuse/core'
import type { AdminOption } from '~/types/admin'

const tags = defineModel<AdminOption[]>({ required: true })
const search = ref('')
const term = refDebounced(search, 180)
const { data, status, error, refresh } = useAdminRead<AdminOption[]>('/api/admin/case-tags', { q: () => term.value.trim() })
const selected = computed(() => tags.value.map(tag => tag.key))
const searching = computed(() => status.value === 'pending' || search.value.trim() !== term.value.trim())

function select(values: unknown) {
  if (!Array.isArray(values) || searching.value) return
  const keys = new Set(values)
  const retained = tags.value.filter(tag => keys.has(tag.key))
  const added = (data.value ?? []).filter(tag => keys.has(tag.key) && !selected.value.includes(tag.key))
  tags.value = [...retained, ...added].slice(0, 16)
}
</script>

<template>
  <div class="grid gap-2">
    <div class="flex items-center gap-1">
      <Search class="ml-1 size-4 shrink-0 text-muted-foreground" aria-hidden="true" />
      <UiSearchInput v-model="search" appearance="field" maxlength="100" placeholder="搜索标签" aria-label="搜索标签" class="flex-1" />
    </div>
    <p v-if="searching" class="px-2 py-2 text-xs text-muted-foreground" role="status">正在查找标签…</p>
    <div v-else-if="error" class="flex items-center gap-2 px-2 text-xs" role="alert">
      标签加载失败 <UiButton type="button" variant="outline" size="sm" @click="refresh()">重试</UiButton>
    </div>
    <ShadcnToggleGroup v-else-if="data?.length" type="multiple" orientation="vertical" :spacing="1"
                       :model-value="selected" aria-label="标签字典" class="grid max-h-56 w-full overflow-y-auto"
                       @update:model-value="select">
      <ShadcnToggleGroupItem v-for="tag in data" :key="tag.key" :value="tag.key" type="button"
                             :disabled="selected.length >= 16 && !selected.includes(tag.key)"
                             class="h-8 w-full justify-start gap-2 px-2 text-sm font-normal">
        <span class="grid size-4 shrink-0 place-items-center">
          <Check v-if="selected.includes(tag.key)" class="size-3.5" aria-hidden="true" />
        </span>
        <span class="truncate">{{ tag.name }}</span>
      </ShadcnToggleGroupItem>
    </ShadcnToggleGroup>
    <p v-else class="px-2 py-2 text-center text-xs text-muted-foreground">没有匹配的标签</p>
    <p v-if="selected.length >= 16" class="px-2 text-xs text-muted-foreground">最多选择 16 个标签</p>
  </div>
</template>

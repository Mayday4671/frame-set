<script setup lang="ts">
/** 处理公开图库的关键词输入、搜索提交及清空操作。 */
import { useEventListener } from '@vueuse/core'

const props = defineProps<{ appearance?: 'toolbar' }>()
const emit = defineEmits<{ shortcut: [] }>()
const route = useRoute()
const { get, update, reset } = useGalleryFilters()
const previewSlug = useGalleryPreview()
const searchControl = useTemplateRef<{ focus: () => void }>('searchControl')
const appleKeyboard = ref(false)
const activeSearch = computed(() => isFilterableGalleryPath(route.path) ? get(route.query).q : '')
const searchText = ref(activeSearch.value)
watch([activeSearch, () => route.path], ([value]) => { searchText.value = value })
onMounted(() => { appleKeyboard.value = /Mac|iPhone|iPad/.test(navigator.platform) })

useEventListener('keydown', async (event) => {
  if (props.appearance !== 'toolbar' || previewSlug.value || event.defaultPrevented || event.isComposing) return
  if ((!event.ctrlKey && !event.metaKey) || event.altKey || event.shiftKey) return
  if (typeof event.key !== 'string' || event.key.toLowerCase() !== 'k') return
  event.preventDefault()
  emit('shortcut')
  await nextTick()
  searchControl.value?.focus()
})

async function search() {
  const q = queryValue(searchText.value)
  searchText.value = q
  if (isFilterableGalleryPath(route.path)) {
    update({ q }, route.query)
    return
  }
  reset()
  update({ q })
  await navigateTo('/')
}

function clearSearch() {
  if (activeSearch.value) update({ q: '' }, route.query)
}
</script>

<template>
  <InspiraHaloSearch ref="searchControl" v-model="searchText" class="search-form" label="搜索作品或提示词" :appearance="appearance"
                     :maxlength="120" placeholder="搜索作品、提示词、风格或模型…" :has-applied-query="!!activeSearch"
                     :key-shortcuts="appearance === 'toolbar' ? (appleKeyboard ? 'Meta+K' : 'Control+K') : undefined"
                     @submit="search" @clear="clearSearch">
    <template v-if="appearance === 'toolbar'" #shortcut>
      <ShadcnKbd class="hidden min-[621px]:inline-flex" aria-hidden="true">{{ appleKeyboard ? '⌘K' : 'Ctrl+K' }}</ShadcnKbd>
    </template>
  </InspiraHaloSearch>
</template>

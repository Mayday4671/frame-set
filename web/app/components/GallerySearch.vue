<script setup lang="ts">
import { useEventListener } from '@vueuse/core'

const props = defineProps<{ appearance?: 'toolbar' }>()
const emit = defineEmits<{ shortcut: [] }>()
const route = useRoute()
const { get, update, reset } = useGalleryFilters()
const previewSlug = useGalleryPreview()
const searchControl = useTemplateRef<{ focus: () => void }>('searchControl')
const appleKeyboard = ref(false)
const activeSearch = computed(() => isFilterableGalleryPath(route.path) ? get(route.path, route.query).q : '')
const searchText = ref(activeSearch.value)
watch([activeSearch, () => route.path], ([value]) => { searchText.value = value })
onMounted(() => { appleKeyboard.value = /Mac|iPhone|iPad/.test(navigator.platform) })

useEventListener('keydown', async (event) => {
  if (props.appearance !== 'toolbar' || previewSlug.value || event.defaultPrevented || event.isComposing) return
  if (event.key.toLowerCase() !== 'k' || (!event.ctrlKey && !event.metaKey) || event.altKey || event.shiftKey) return
  event.preventDefault()
  emit('shortcut')
  await nextTick()
  searchControl.value?.focus()
})

async function search() {
  const q = queryValue(searchText.value)
  searchText.value = q
  if (isFilterableGalleryPath(route.path)) {
    update(route.path, { q }, route.query)
    return
  }
  reset('/explore')
  update('/explore', { q })
  await navigateTo('/explore')
}
</script>

<template>
  <InspiraHaloSearch ref="searchControl" v-model="searchText" class="search-form" label="搜索作品或提示词" :appearance="appearance"
                     :maxlength="120" placeholder="搜索作品、提示词、风格或模型…"
                     :key-shortcuts="appearance === 'toolbar' ? (appleKeyboard ? 'Meta+K' : 'Control+K') : undefined" @submit="search">
    <template v-if="appearance === 'toolbar'" #shortcut>
      <ShadcnKbd class="hidden min-[621px]:inline-flex" aria-hidden="true">{{ appleKeyboard ? '⌘K' : 'Ctrl+K' }}</ShadcnKbd>
    </template>
  </InspiraHaloSearch>
</template>

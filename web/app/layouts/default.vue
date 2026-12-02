<script setup lang="ts">
import { Aperture, Bookmark, Compass, Images, Info, Search } from '@lucide/vue'

const route = useRoute()
const navigation = [
  { label: '发现作品', to: '/', icon: Compass },
  { label: '探索图库', to: '/explore', icon: Images },
  { label: '我的收藏', to: '/favorites', icon: Bookmark },
  { label: '关于', to: '/about', icon: Info },
]

const { get, update, reset } = useGalleryFilters()
const activeSearch = computed(() => isFilterableGalleryPath(route.path) ? get(route.path, route.query).q : '')
const searchText = ref(activeSearch.value)
watch([activeSearch, () => route.path], ([value]) => { searchText.value = value })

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
  <div class="app-shell">
    <a class="skip-link" href="#main-content">跳转至内容</a>
    <aside class="site-sidebar">
      <NuxtLink to="/" class="brand">
        <span class="brand-mark"><Aperture :size="19" aria-hidden="true" /></span>
        <span>帧集 <small>FRAME SET</small></span>
      </NuxtLink>
      <nav aria-label="主导航" class="site-nav">
        <NuxtLink v-for="entry in navigation" :key="entry.to" :to="entry.to" class="nav-link">
          <component :is="entry.icon" :size="17" aria-hidden="true" />
          {{ entry.label }}
        </NuxtLink>
      </nav>
    </aside>
    <div class="site-body">
      <header class="site-header">
        <NuxtLink to="/" class="mobile-brand" aria-label="帧集首页">
          <Aperture :size="22" aria-hidden="true" />
        </NuxtLink>
        <form class="search-form" role="search" @submit.prevent="search">
          <Search :size="17" class="search-icon" aria-hidden="true" />
          <UiInput v-model="searchText" class="pl-9" aria-label="搜索作品或提示词" maxlength="120"
                   placeholder="搜索作品、提示词、风格或模型" />
          <UiButton type="submit" variant="outline" size="sm">搜索</UiButton>
        </form>
      </header>
      <main id="main-content" class="site-content" tabindex="-1">
        <slot />
      </main>
    </div>
    <nav class="mobile-nav" aria-label="主导航">
      <NuxtLink v-for="entry in navigation" :key="entry.to" :to="entry.to">
        <component :is="entry.icon" :size="20" aria-hidden="true" />
        {{ entry.label }}
      </NuxtLink>
    </nav>
  </div>
</template>

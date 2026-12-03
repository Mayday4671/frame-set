<script setup lang="ts">
import { Bookmark } from '@lucide/vue'
import type { CatalogCard } from '~/types/catalog'

useSeoMeta({ title: '我的收藏', robots: 'noindex' })

const { user } = useUserAuth()
const { show: showAccount } = useAccountDialog()
const { slugs, ready, busy, problem, sync, clear } = useFavorites()
const clearOpen = ref(false)
const favoriteKey = computed(() => 'favorite-cards:' + slugs.value.join(','))
const { data, error, status, refresh } = useLazyAsyncData(favoriteKey, async () => {
  const wanted = [...slugs.value]
  const batches: Promise<CatalogCard[]>[] = []
  for (let offset = 0; offset < wanted.length; offset += 24) {
    batches.push($fetch<CatalogCard[]>('/api/v1/saved-cases', {
      query: { slugs: wanted.slice(offset, offset + 24).join(',') },
    }))
  }
  return (await Promise.all(batches)).flat()
}, { server: false, default: () => [] })

const visible = computed(() => {
  const cardsBySlug = new Map(data.value.map(card => [card.slug, card]))
  return slugs.value.flatMap(slug => {
    const card = cardsBySlug.get(slug)
    return card ? [card] : []
  })
})

async function clearFavorites() {
  if (await clear()) clearOpen.value = false
}
</script>

<template>
  <div class="page-heading">
    <h1>我的收藏</h1>
    <div class="flex flex-wrap items-center gap-2">
      <UiButton v-if="!user && ready" type="button" variant="secondary" size="sm" aria-haspopup="dialog" @click="showAccount()">登录同步</UiButton>
      <UiButton v-if="slugs.length" type="button" variant="outline" size="sm" :disabled="busy" @click="clearOpen = true">清空收藏</UiButton>
    </div>
  </div>
  <div v-if="problem && !clearOpen" class="inline-status" role="alert">
    {{ problem }} <UiButton type="button" variant="outline" size="sm" :disabled="busy" @click="sync()">刷新收藏</UiButton>
  </div>
  <p v-if="!ready || (status === 'pending' && !visible.length)" class="inline-status" role="status">
    正在读取收藏…
  </p>
  <UiEmptyState v-else-if="error" role="alert">
    <h2>收藏的作品暂时无法加载</h2>
    <UiButton type="button" @click="refresh()">重试</UiButton>
  </UiEmptyState>
  <div v-else-if="visible.length" class="gallery-grid">
    <GalleryCard v-for="(item, index) in visible" :key="item.slug" :item="item" :priority="index < 4" />
  </div>
  <UiEmptyState v-else>
    <Bookmark aria-hidden="true" />
    <h2>{{ slugs.length ? '收藏的作品目前不可访问' : '还没有收藏' }}</h2>
    <UiButton to="/">浏览作品</UiButton>
  </UiEmptyState>

  <UiDialog v-model:open="clearOpen" title="清空收藏"
            :description="user ? '将移除此账号在所有设备上的全部收藏。' : '将移除当前浏览器保存的全部作品收藏。'">
    <p v-if="problem" class="mt-3 text-sm text-destructive" role="alert">{{ problem }}</p>
    <template #footer>
      <UiButton type="button" variant="outline" :disabled="busy" @click="clearOpen = false">取消</UiButton>
      <UiButton type="button" variant="destructive" :disabled="busy" @click="clearFavorites">确认清空</UiButton>
    </template>
  </UiDialog>
</template>

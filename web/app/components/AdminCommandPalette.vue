<script setup lang="ts">
import { ArrowUpRight, Search } from '@lucide/vue'
import { refDebounced, useEventListener } from '@vueuse/core'
import { DialogContent, DialogOverlay, DialogPortal, DialogRoot, DialogTitle, DialogTrigger } from 'reka-ui'
import type { AdminCaseSummary, AdminPage } from '~/types/admin'

const props = defineProps<{ links: { to: string; label: string }[] }>()
const route = useRoute()
const open = ref(false)
const query = ref('')
const deferred = refDebounced(query, 180)
const cases = shallowRef<AdminCaseSummary[]>([])
const loading = ref(false)
const failed = ref(false)
const shortcut = ref('Ctrl+K')
const matchingLinks = computed(() => {
  const keyword = query.value.trim().toLowerCase()
  return props.links.filter(link => link.label.toLowerCase().includes(keyword) || link.to.includes(keyword))
})

onMounted(() => { if (/Mac|iPhone|iPad/i.test(navigator.platform)) shortcut.value = '⌘K' })
useEventListener('keydown', (event) => {
  if ((event.ctrlKey || event.metaKey) && !event.altKey && !event.shiftKey && !event.isComposing
      && event.key.toLowerCase() === 'k' && !event.defaultPrevented && !document.querySelector('[role="dialog"][data-state="open"]')) {
    event.preventDefault()
    open.value = true
  }
})

watch(open, (visible) => {
  if (!visible) query.value = ''
})

watch([open, deferred], async ([visible, value], _, onCleanup) => {
  const q = value.trim()
  cases.value = []
  failed.value = false
  loading.value = false
  if (!visible || !q) return
  const controller = new AbortController()
  onCleanup(() => controller.abort())
  loading.value = true
  try {
    const results = await $fetch<AdminPage<AdminCaseSummary>>('/api/admin/cases', {
      query: { page: 1, pageSize: 6, q }, signal: controller.signal, retry: 0,
    })
    if (!controller.signal.aborted) cases.value = results.items
  } catch {
    if (!controller.signal.aborted) failed.value = true
  } finally {
    if (!controller.signal.aborted) loading.value = false
  }
})

async function search() {
  const q = query.value.trim()
  if (!q) return
  open.value = false
  const path = route.path === '/admin/prompts' || route.path.startsWith('/admin/prompts/') ? '/admin/prompts' : '/admin/cases'
  await navigateTo({ path, query: { q } })
}
</script>

<template>
  <DialogRoot v-model:open="open">
    <DialogTrigger as-child>
      <UiButton type="button" variant="outline" size="sm" class="admin-command-trigger"
                aria-label="后台搜索" :aria-keyshortcuts="shortcut === '⌘K' ? 'Meta+K' : 'Control+K'">
        <Search aria-hidden="true" />
        <span>搜索</span><kbd aria-hidden="true">{{ shortcut }}</kbd>
      </UiButton>
    </DialogTrigger>
    <DialogPortal>
      <DialogOverlay class="admin-overlay" />
      <DialogContent class="admin-command-panel" :aria-describedby="undefined">
        <DialogTitle class="sr-only">后台搜索</DialogTitle>
        <form class="admin-command-form" @submit.prevent="search">
          <Search :size="16" aria-hidden="true" />
          <UiSearchInput v-model="query" autocomplete="off" maxlength="120" class="flex-1" aria-label="搜索模块或作品"
                         placeholder="搜索模块或作品标题…" />
          <kbd aria-hidden="true">ESC</kbd>
        </form>
        <div class="admin-command-results" :aria-busy="loading">
          <p v-if="matchingLinks.length" class="admin-command-caption">前往页面</p>
          <NuxtLink v-for="link in matchingLinks" :key="link.to" :to="link.to" @click="open = false">
            {{ link.label }} <ArrowUpRight :size="14" aria-hidden="true" />
          </NuxtLink>
          <template v-if="deferred === query && cases.length">
            <p class="admin-command-caption">案例</p>
            <NuxtLink v-for="item in cases" :key="item.id" :to="`${item.promptOnly ? '/admin/prompts' : '/admin/cases'}/${item.id}`" @click="open = false">
              {{ item.title }} <ArrowUpRight :size="14" aria-hidden="true" />
            </NuxtLink>
          </template>
          <p v-if="loading" class="admin-command-caption" role="status">正在搜索…</p>
          <p v-else-if="failed" class="admin-command-caption" role="alert">案例搜索暂不可用</p>
          <p v-else-if="deferred === query && !matchingLinks.length && !cases.length" class="admin-command-caption" role="status">没有找到匹配项</p>
        </div>
      </DialogContent>
    </DialogPortal>
  </DialogRoot>
</template>

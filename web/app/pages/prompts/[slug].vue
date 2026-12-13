<script setup lang="ts">
/** 按条目标识加载公开的纯提示词正文与来源。 */
import type { PromptDetail } from '~/types/catalog'

definePageMeta({ key: route => String(route.params.slug) })
const route = useRoute()
const slug = String(route.params.slug)
if (!/^[a-z0-9-]{1,120}$/.test(slug)) throw createError({ statusCode: 404, statusMessage: '提示词不存在' })
const { data, error } = await useFetch<PromptDetail>(`/api/v1/prompts/${slug}`)
if (error.value) throw createError(error.value)
useSeoMeta({ title: () => data.value?.title ?? '纯提示词' })

const back = computed(() => ({ path: '/prompts', query: {
  q: queryValue(route.query.q) || undefined,
  page: queryValue(route.query.page) || undefined,
} }))
</script>

<template>
  <div v-if="data" class="mx-auto w-full max-w-5xl">
    <nav aria-label="提示词导航" class="mb-3">
      <NuxtLink :to="back" class="text-sm text-muted-foreground underline-offset-4 hover:text-primary hover:underline">返回纯提示词</NuxtLink>
    </nav>
    <UiCard as="article" class="p-5 sm:px-8 sm:py-6">
      <h1 class="text-xl leading-snug font-semibold break-words">{{ data.title }}</h1>
      <PromptDetailContent :detail="data" heading="h2" />
    </UiCard>
  </div>
</template>

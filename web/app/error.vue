<script setup lang="ts">
import type { NuxtError } from '#app'

const { error } = defineProps<{ error: NuxtError }>()
const route = useRoute()
const missing = computed(() => error.statusCode === 404)
const unavailable = computed(() => error.statusCode === 503)
const heading = computed(() => missing.value ? '没有找到此页面' :
  unavailable.value ? '服务暂时不可用' : '页面暂时无法加载')

useSeoMeta({ title: () => missing.value ? '页面不存在' : '加载失败', robots: 'noindex' })

function retry() {
  if (unavailable.value) return reloadNuxtApp({ force: true })
  return clearError({ redirect: route.fullPath })
}
</script>

<template>
  <NuxtLayout :name="unavailable ? false : undefined">
    <UiEmptyState role="alert" :class="{ 'min-h-dvh': unavailable }">
      <h1>{{ heading }}</h1>
      <div class="dialog-actions">
        <UiButton v-if="!missing" type="button" @click="retry">重试</UiButton>
        <UiButton type="button" variant="outline" @click="clearError({ redirect: '/' })">返回图库</UiButton>
      </div>
    </UiEmptyState>
  </NuxtLayout>
</template>

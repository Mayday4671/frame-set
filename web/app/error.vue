<script setup lang="ts">
import type { NuxtError } from '#app'

const { error } = defineProps<{ error: NuxtError }>()
const route = useRoute()
const missing = computed(() => error.statusCode === 404)

useSeoMeta({ title: () => missing.value ? '页面不存在' : '加载失败', robots: 'noindex' })
</script>

<template>
  <NuxtLayout>
    <div class="empty-state" role="alert">
      <h1>{{ missing ? '没有找到此页面' : '页面暂时无法加载' }}</h1>
      <div class="dialog-actions">
        <UiButton v-if="!missing" type="button" @click="clearError({ redirect: route.fullPath })">重试</UiButton>
        <UiButton type="button" variant="outline" @click="clearError({ redirect: '/' })">返回图库</UiButton>
      </div>
    </div>
  </NuxtLayout>
</template>

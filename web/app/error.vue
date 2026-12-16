<script setup lang="ts">
/** 展示找不到页面或服务异常时的恢复入口。 */
import type { NuxtError } from '#app'
import { ToastProvider } from 'reka-ui'

const { error } = defineProps<{ error: NuxtError }>()
const route = useRoute()
const missing = computed(() => error.statusCode === 404)
const unavailable = computed(() => error.statusCode === 503)
// 服务端内部错误请求会改写地址，客户端中间件中止跳转时则可能仍保留上一页的路由。
const path = import.meta.server ? route.path : window.location.pathname
const admin = /^\/admin(?:\/|$)/.test(path)
const standalone = unavailable.value || (admin && route.meta.layout !== 'admin')
if (standalone) usePageTheme(admin ? 'admin' : 'site')
const heading = computed(() => missing.value ? '没有找到此页面' :
  unavailable.value ? '服务暂时不可用' : '页面暂时无法加载')

useSeoMeta({ title: () => missing.value ? '页面不存在' : '加载失败', robots: 'noindex' })

function retry() {
  if (unavailable.value) return reloadNuxtApp({ force: true })
  return clearError({ redirect: route.fullPath })
}
</script>

<template>
  <!-- Nuxt 独立渲染错误页，布局初始化时仍需要通知上下文。 -->
  <ToastProvider label="操作通知" :duration="3500" disable-swipe>
    <NuxtLayout :name="standalone ? false : undefined">
      <UiEmptyState role="alert" :class="{ 'min-h-dvh': standalone }">
        <h1>{{ heading }}</h1>
        <div class="dialog-actions">
          <UiButton v-if="!missing" type="button" @click="retry">重试</UiButton>
          <UiButton type="button" variant="outline" @click="clearError({ redirect: '/' })">返回图库</UiButton>
        </div>
      </UiEmptyState>
    </NuxtLayout>
    <ClientOnly><UiNotifications /></ClientOnly>
  </ToastProvider>
</template>

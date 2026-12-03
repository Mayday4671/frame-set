<script setup lang="ts">
import { ToastProvider } from 'reka-ui'

const { sync } = useFavorites()
onMounted(sync)
</script>

<template>
  <ToastProvider label="操作通知" :duration="3500" disable-swipe>
    <NuxtLayout>
      <NuxtPage />
    </NuxtLayout>
    <ClientOnly>
      <GalleryDetailDialog />
      <UiNotifications />
    </ClientOnly>
  </ToastProvider>
</template>

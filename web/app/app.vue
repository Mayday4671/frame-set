<script setup lang="ts">
import { ToastProvider } from 'reka-ui'

useHead({ link: [{ rel: 'icon', type: 'image/svg+xml', href: '/frameset.svg' }] })
</script>

<template>
  <ToastProvider label="操作通知" :duration="3500" disable-swipe>
    <NuxtLayout>
      <NuxtPage />
    </NuxtLayout>
    <ClientOnly>
      <UiNotifications />
    </ClientOnly>
  </ToastProvider>
</template>

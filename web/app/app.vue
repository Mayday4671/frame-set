<script setup lang="ts">
const { load } = useFavorites()
onMounted(load)
</script>

<template>
  <NuxtLayout>
    <NuxtPage />
  </NuxtLayout>
  <ClientOnly>
    <GalleryDetailDialog />
  </ClientOnly>
</template>

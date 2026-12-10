<script setup lang="ts">
definePageMeta({ layout: 'admin', middleware: 'admin-auth' })
useSeoMeta({ title: referenceStudioLink.label, robots: 'noindex' })
const { sync } = useFavorites()
onMounted(sync)
</script>

<template>
  <CharacterStudio admin>
    <template #result-actions="{ result }">
      <AdminStudioCaseSave :entry="result" />
    </template>
  </CharacterStudio>
</template>

<script setup lang="ts">
definePageMeta({ layout: 'admin', middleware: 'admin-auth' })
useSeoMeta({ title: '案例管理', robots: 'noindex' })
const list = useTemplateRef('list')
</script>

<template>
  <AdminCaseList ref="list" />
  <NuxtPage v-slot="{ Component }">
    <component :is="Component" v-if="Component" @case-updated="list?.refresh()" />
  </NuxtPage>
</template>

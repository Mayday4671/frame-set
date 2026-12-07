<script setup lang="ts">
definePageMeta({ layout: 'admin', middleware: 'admin-auth' })
const route = useRoute()
const promptOnly = computed(() => route.path === '/admin/prompts' || route.path.startsWith('/admin/prompts/'))
useSeoMeta({ title: () => promptOnly.value ? '纯提示词管理' : '案例管理', robots: 'noindex' })
const list = useTemplateRef('list')
</script>

<template>
  <AdminCaseList :key="promptOnly ? 'prompts' : 'cases'" ref="list" :prompt-only="promptOnly" />
  <NuxtPage v-slot="{ Component }">
    <component :is="Component" v-if="Component" @case-updated="list?.refresh()" />
  </NuxtPage>
</template>

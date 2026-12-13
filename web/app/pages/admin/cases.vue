<script setup lang="ts">
/** 复用案例与纯提示词列表，在嵌套路由中保留列表状态。 */
import '~/assets/css/admin-cases.css'

definePageMeta({ layout: 'admin', middleware: 'admin-auth' })
const route = useRoute()
const promptOnly = computed(() => route.path === '/admin/prompts' || route.path.startsWith('/admin/prompts/'))
useSeoMeta({ title: () => promptOnly.value ? '纯提示词管理' : '案例管理', robots: 'noindex' })
const list = useTemplateRef('list')
const workbench = computed(() => route.query.from === 'workbench' && /^\/admin\/(cases|prompts)\/(new|\d+)$/.test(route.path))
</script>

<template>
  <AdminWorkbench v-if="workbench" />
  <AdminCaseList v-else :key="promptOnly ? 'prompts' : 'cases'" ref="list" :prompt-only="promptOnly" />
  <NuxtPage v-slot="{ Component }">
    <component :is="Component" v-if="Component" @case-updated="list?.refresh()" />
  </NuxtPage>
</template>

<script setup lang="ts">
/** 进入后台工作台并应用管理员访问限制。 */
definePageMeta({ layout: 'admin', middleware: 'admin-auth' })
useSeoMeta({ title: '运营工作台', robots: 'noindex' })
</script>

<template>
  <AdminWorkbench />
</template>

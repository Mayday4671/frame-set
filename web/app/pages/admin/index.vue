<script setup lang="ts">
definePageMeta({ layout: 'admin', middleware: 'admin-auth' })
useSeoMeta({ title: '运营工作台', robots: 'noindex' })
</script>

<template>
  <AdminWorkbench />
</template>

<script setup lang="ts">
/** 将旧图库入口重定向至首页，并保留查询条件与锚点。 */
const { query, hash } = useRoute()
await navigateTo({ path: '/', query, hash }, { replace: true, redirectCode: 301 })
</script>

<template><div /></template>

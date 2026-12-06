<script setup lang="ts">
const { query, hash } = useRoute()
await navigateTo({ path: '/', query, hash }, { replace: true, redirectCode: 301 })
</script>

<template><div /></template>

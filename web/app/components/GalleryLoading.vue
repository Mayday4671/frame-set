<template>
  <div class="gallery-loading" role="status">
    <span class="sr-only">正在加载作品</span>
    <div v-for="index in 4" :key="index" class="gallery-skeleton" aria-hidden="true" />
  </div>
</template>

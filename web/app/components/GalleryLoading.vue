<template>
  <div class="gallery-loading" role="status">
    <span class="sr-only">正在加载作品</span>
    <ShadcnSkeleton v-for="index in 4" :key="index" :animated="false"
                    class="gallery-skeleton rounded-xl" aria-hidden="true" />
  </div>
</template>

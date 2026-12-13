<script setup lang="ts">
/** 按后台列表、详情或图表的布局预留加载空间。 */
withDefaults(defineProps<{ label: string; variant?: 'table' | 'list' | 'grid' | 'detail' | 'chart'; rows?: number; columns?: number }>(), {
  variant: 'table', rows: 5, columns: 5,
})

const barHeights = [32, 52, 43, 69, 39, 80, 53, 63]
</script>

<template>
  <div role="status" class="admin-loading" data-admin-loading :data-variant="variant">
    <span class="sr-only">{{ label }}</span>
    <div class="admin-loading-shapes motion-safe:animate-pulse" aria-hidden="true">
      <div v-if="variant === 'chart'" class="admin-loading-bars">
        <ShadcnSkeleton v-for="(height, index) in barHeights" :key="index" :animated="false"
                        :style="{ height: `${height}%` }" />
      </div>
      <div v-else-if="variant === 'detail'" class="admin-loading-detail">
        <ShadcnSkeleton :animated="false" class="h-5 w-3/5" />
        <ShadcnSkeleton :animated="false" class="h-44 w-full" />
        <ShadcnSkeleton v-for="width in ['65%', '86%', '48%']" :key="width" :animated="false" class="h-3"
                        :style="{ width }" />
      </div>
      <div v-else-if="variant === 'grid'" class="admin-loading-grid">
        <div v-for="row in rows" :key="row">
          <ShadcnSkeleton :animated="false" class="aspect-[4/3] w-full" />
          <ShadcnSkeleton :animated="false" class="mt-3 h-3 w-2/3" />
        </div>
      </div>
      <template v-else>
        <div v-if="variant === 'table'" class="admin-loading-header" :style="{ '--loading-columns': columns }">
          <ShadcnSkeleton v-for="column in columns" :key="column" :animated="false" class="h-2 w-8" />
        </div>
        <div v-for="row in rows" :key="row" class="admin-loading-row" :style="{ '--loading-columns': columns }">
          <div class="admin-loading-identity">
            <ShadcnSkeleton :animated="false" class="size-8 shrink-0" />
            <ShadcnSkeleton :animated="false" class="h-3" :style="{ width: row % 2 === 0 ? '46%' : '66%' }" />
          </div>
          <ShadcnSkeleton v-for="column in columns - 1" :key="column" :animated="false" class="h-2.5 w-3/5" />
        </div>
      </template>
    </div>
  </div>
</template>

<style scoped>
.admin-loading { min-width: 0; overflow: hidden; }
.admin-loading-header, .admin-loading-row {
  display: grid;
  grid-template-columns: minmax(100px, 2fr) repeat(calc(var(--loading-columns) - 1), minmax(40px, 1fr));
  align-items: center;
  gap: 12px;
  padding: 10px 16px;
  border-bottom: 1px solid var(--border);
}
.admin-loading-header { min-height: 38px; background: var(--background); }
.admin-loading-identity { display: flex; align-items: center; gap: 10px; min-width: 0; }
.admin-loading-bars { display: flex; align-items: flex-end; justify-content: space-evenly; height: 120px; }
.admin-loading-bars > * { width: 5%; }
.admin-loading-detail { display: grid; gap: 15px; }
.admin-loading-grid { display: grid; grid-template-columns: repeat(auto-fit, minmax(min(100%, 140px), 1fr)); gap: 14px; padding: 15px; }
</style>

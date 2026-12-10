<script setup lang="ts">
const route = useRoute()
const links = referenceLibraries.map(item => ({ to: '/references/' + item.key, label: item.navLabel }))
</script>

<template>
  <div class="reference-toolbar">
    <nav aria-label="参考图库" class="reference-mobile-nav">
      <UiButton v-for="link in links" :key="link.to"
                :to="{ path: link.to, query: route.query.studio === 'admin' ? { studio: 'admin' } : undefined }" size="sm"
                :variant="route.path === link.to ? 'secondary' : 'ghost'"
                :aria-current="route.path === link.to ? 'page' : undefined">
        {{ link.label }}
      </UiButton>
    </nav>
    <div v-if="$slots.default || $slots.actions" class="reference-filter-top">
      <slot />
      <div v-if="$slots.actions" class="reference-nav-actions">
        <slot name="actions" />
      </div>
    </div>
  </div>
</template>

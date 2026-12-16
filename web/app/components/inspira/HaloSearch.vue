<!-- Adapted from https://registry.inspira-ui.com/halo-search.json. See LICENSE. -->
<script setup lang="ts">
/** 组合关键词输入、快捷键提示、清空与搜索提交。 */
import { Search } from '@lucide/vue'

const query = defineModel<string>({ default: '' })
defineProps<{
  label: string
  placeholder: string
  maxlength?: number
  appearance?: 'toolbar'
  keyShortcuts?: string
  hasAppliedQuery?: boolean
}>()
defineEmits<{ submit: []; clear: [] }>()
const field = useTemplateRef<{ focus: () => void }>('field')
defineExpose({ focus: () => field.value?.focus() })
</script>

<template>
  <form class="halo-search" :class="{ 'halo-search-toolbar': appearance === 'toolbar' }" role="search" @submit.prevent="$emit('submit')">
    <div class="aurora-glow" aria-hidden="true" />
    <div class="outer-ring" aria-hidden="true" />
    <div class="inner-glow" aria-hidden="true" />
    <div class="main-border" aria-hidden="true" />
    <div class="search-wrapper">
      <Search v-if="appearance === 'toolbar'" class="toolbar-search-icon" aria-hidden="true" />
      <UiSearchInput ref="field" v-model="query" name="q" class="flex-1" input-class="search-field" :has-applied-query="hasAppliedQuery"
                     :aria-label="label" :aria-keyshortcuts="keyShortcuts" :placeholder="placeholder" :maxlength="maxlength"
                     @clear="$emit('clear')" />
      <slot name="shortcut" />
      <UiButton type="submit" size="sm" class="halo-search-submit focus-visible:ring-0"
                :class="appearance === 'toolbar' ? 'rounded-md bg-[#202329] px-4 text-white hover:bg-[#333842] dark:bg-foreground dark:text-card dark:hover:bg-foreground/90' : undefined">
        <Search v-if="appearance !== 'toolbar'" aria-hidden="true" /> 搜索
      </UiButton>
    </div>
  </form>
</template>

<style scoped>
.halo-search {
  position: relative;
  isolation: isolate;
  padding: 2px;
  border-radius: 11px;
  background: var(--border);
}

.search-wrapper {
  position: relative;
  display: flex;
  width: 100%;
  align-items: center;
  padding: 3px;
  border-radius: 9px;
  background: var(--background);
}

:deep(.search-field) {
  flex: 1;
  min-width: 0;
  min-height: 34px;
  border-radius: 6px;
  padding-inline: 11px;
  background: transparent;
  color: var(--foreground);
}

:deep(.search-field)::placeholder { color: var(--muted-foreground); }
:deep(.search-field:focus-visible) {
  outline: none;
  background: var(--card);
}
.halo-search:has(:deep(.search-field:focus-visible)) {
  box-shadow: 0 0 0 1px color-mix(in srgb, var(--primary) 72%, var(--border));
}
.halo-search-submit { margin-left: 4px; }
.halo-search-submit:focus-visible {
  outline: 2px solid currentColor;
  outline-offset: -4px;
}

.halo-search-toolbar {
  padding: 1px;
  border-radius: 10px;
}
.halo-search-toolbar .search-wrapper { isolation: isolate; gap: 6px; border-radius: inherit; background: var(--card); }
.halo-search-toolbar :deep(.search-field) { padding-inline: 3px; }
.halo-search-toolbar .halo-search-submit { margin-left: 0; }
.halo-search-toolbar:has(:deep(.search-field:focus-visible)) { box-shadow: 0 0 0 1px color-mix(in srgb, var(--primary) 35%, var(--border)); }
.toolbar-search-icon { width: 16px; height: 16px; flex: none; margin-left: 9px; color: var(--muted-foreground); }

.aurora-glow, .outer-ring, .inner-glow, .main-border {
  position: absolute;
  z-index: -1;
  inset: 0;
  overflow: hidden;
  border-radius: inherit;
  pointer-events: none;
}

.aurora-glow::before, .outer-ring::before, .inner-glow::before, .main-border::before {
  position: absolute;
  top: 50%;
  left: 50%;
  width: 110%;
  aspect-ratio: 1;
  background: conic-gradient(
    transparent 0%,
    var(--primary) 14%,
    transparent 35%,
    transparent 48%,
    #c37bcb 64%,
    transparent 84%
  );
  content: '';
  transform: translate(-50%, -50%) rotate(var(--halo-angle, 0deg));
  transition: transform 1.6s ease;
}

.aurora-glow { inset: -8px; filter: blur(10px); opacity: 0.18; }
.outer-ring { inset: -2px; filter: blur(3px); opacity: 0.34; --halo-angle: 40deg; }
.inner-glow { filter: blur(1px); opacity: 0.65; --halo-angle: -30deg; }
.main-border { opacity: 0.74; --halo-angle: 30deg; }

.halo-search:hover :is(.outer-ring, .inner-glow, .main-border) { --halo-angle: -115deg; }
.halo-search:focus-within :is(.outer-ring, .inner-glow, .main-border) { --halo-angle: 220deg; }

.halo-search-toolbar :is(.aurora-glow, .outer-ring, .inner-glow, .main-border) {
  transition: opacity .18s ease-out;
}
.halo-search-toolbar:is(:hover, :focus-within) .main-border { opacity: .85; }

@media (forced-colors: active) {
  :deep(.search-field:focus-visible) {
    outline: 2px solid Highlight;
    outline-offset: -2px;
  }
  .halo-search-submit:focus-visible { outline-color: Highlight; }
}

@media (prefers-reduced-motion: reduce) {
  .aurora-glow::before, .outer-ring::before, .inner-glow::before, .main-border::before {
    transition: none;
  }
  .halo-search-toolbar :is(.aurora-glow, .outer-ring, .inner-glow, .main-border) { transition: none; }
}
</style>

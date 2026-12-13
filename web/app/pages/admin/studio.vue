<script setup lang="ts">
/** 在共享合成台中启用后台生图配置与案例入库操作。 */
definePageMeta({ layout: 'admin', middleware: 'admin-auth' })
useSeoMeta({ title: referenceStudioLink.label, robots: 'noindex' })
const { sync } = useFavorites()
onMounted(sync)
</script>

<template>
  <h1 class="sr-only">{{ referenceStudioLink.label }}</h1>
  <CharacterStudio admin>
    <template #result-actions="{ result, optimizingPrompt }">
      <AdminStudioCaseSave :entry="result" :optimizing-prompt="optimizingPrompt" />
    </template>
  </CharacterStudio>
</template>

<style scoped>
:global(.admin-content:has(.studio-workspace-admin)) {
  padding-block-end: var(--admin-padding-top);
}
.studio-workspace-admin {
  --studio-gap: clamp(6px, 2.5dvh - 11px, 20px);
  --studio-slot-height: clamp(6rem, 33dvh - 8.5rem, 18rem);
  --studio-toolbar-height: clamp(28px, 4dvh - 2px, var(--admin-control-height) - 6px);
  display: block;
  min-width: 0;
  height: 100%;
}
.studio-workspace-admin :deep(.studio-shell) {
  --studio-layout-height: max(34rem, 100dvh - var(--admin-top) - 2 * var(--admin-padding-top));
  --studio-preview-height: calc(var(--studio-layout-height) - 50px - var(--studio-stage-border));
  --studio-preview-min: clamp(26rem, 23vw, 30rem);
  --studio-image-inset: 10px;
  --studio-stage-border: calc(2px + 2 * var(--studio-image-inset));
  --studio-controls-min: 34rem;
  --studio-split-gap: var(--admin-gap);
  height: 100%;
  min-height: 34rem;
  grid-template-columns: var(--studio-columns);
  align-items: stretch;
}
.studio-workspace-admin :deep(.studio-controls) {
  min-width: 0;
  min-height: 0;
  gap: var(--studio-gap);
  overflow-y: auto;
  scrollbar-gutter: auto;
  padding-inline-end: var(--admin-gap);
  border-inline-end: 1px solid var(--border);
}
.studio-workspace-admin :deep(:is(.studio-section, .studio-sticky-cta)) {
  padding: 0;
  border: 0;
  border-radius: 0;
  box-shadow: none;
  background: var(--background);
}
.studio-workspace-admin :deep(.studio-section) { gap: var(--studio-gap); }
.studio-workspace-admin :deep(.studio-section:not(.studio-prompt-card)) {
  padding-block-end: var(--studio-gap);
  border-bottom: 1px solid var(--border);
  flex: none;
}
.studio-workspace-admin :deep(.studio-recipe) { column-gap: .7em; }
.studio-workspace-admin :deep(.studio-reference-slot) { border-radius: 12px; }
.studio-workspace-admin :deep(.studio-section-header) {
  grid-column: 1 / -1;
  min-height: var(--studio-toolbar-height);
  flex-wrap: wrap;
}
.studio-workspace-admin :deep(.studio-section-header .h-7) {
  font-size: var(--admin-small);
  line-height: 1.125rem;
  height: var(--studio-toolbar-height);
  padding-inline: .65em;
  border-radius: 7px;
}
.studio-workspace-admin :deep(.studio-section-header button[aria-pressed=true]) {
  color: var(--admin-green-fg);
  background: var(--admin-green-bg);
  border-color: color-mix(in srgb, currentColor 28%, transparent);
}
.studio-workspace-admin :deep(.studio-section-header button[aria-pressed=false]) {
  color: var(--admin-amber-fg);
  background: var(--admin-amber-bg);
  border-color: color-mix(in srgb, currentColor 28%, transparent);
}
.studio-workspace-admin :deep(.studio-section-header h2),
.studio-workspace-admin :deep(.studio-stage-header h2) { font-size: calc(var(--admin-base) + 3px); }
.studio-workspace-admin :deep(.studio-security-pill) {
  color: var(--admin-green-fg);
  background: var(--admin-green-bg);
}
.studio-workspace-admin :deep(.studio-params-grid) { gap: var(--studio-gap); }
@container controls (width < 66rem) {
  .studio-workspace-admin :deep(.studio-params-grid) { grid-template-columns: repeat(3, minmax(0, 1fr)); }
}
@container controls (width >= 66rem) {
  .studio-workspace-admin :deep(.studio-slot-media) { height: calc(var(--studio-slot-height) + 2.5rem); }
}
.studio-workspace-admin :deep(.studio-params-grid > div > span) { font-size: var(--admin-label); }
.studio-workspace-admin :deep(.studio-params-grid :is(button, .h-9)) {
  height: var(--admin-control-height);
  font-size: var(--admin-label);
  border-radius: 8px;
}
.studio-workspace-admin :deep(.studio-prompt-card) { flex: 1 0 auto; }
.studio-workspace-admin :deep(.studio-prompt-editor) {
  min-height: 6rem;
  height: 6rem;
  padding: .75em .9em;
  font-size: var(--admin-label);
  line-height: 1.7;
}
.studio-workspace-admin :deep(.studio-sticky-cta) { flex: none; }
.studio-workspace-admin :deep(.studio-generate-btn) {
  min-height: calc(var(--admin-control-height) + .7rem);
  font-size: var(--admin-base);
}
.studio-workspace-admin :deep(.studio-stage > .border-beam) {
  z-index: 3;
  border-radius: inherit;
}
.studio-workspace-admin :deep(.studio-stage-header) {
  --admin-control-height: var(--studio-toolbar-height);
  flex: none;
  padding: 9px 12px;
}
.studio-workspace-admin :deep(.studio-result-actions) {
  flex-wrap: nowrap;
  flex: 1 0 auto;
  max-width: 28rem;
}
.studio-workspace-admin :deep(.studio-result-actions > *) {
  flex: 1 0 auto;
}
.studio-workspace-admin :deep(.studio-drive-link) { width: 2em; height: 2em; color: var(--muted-foreground); }
.studio-workspace-admin :deep(.studio-target-size) {
  display: flex;
  align-items: center;
  gap: .75em;
  font-size: var(--admin-label);
  color: var(--muted-foreground);
  font-variant-numeric: tabular-nums;
}
.studio-workspace-admin :deep(.studio-target-size strong) { color: var(--foreground); }
.studio-workspace-admin :deep(.studio-stage-canvas) {
  background: color-mix(in srgb, var(--muted) 65%, var(--card));
}
.studio-workspace-admin :deep(.studio-frame:not(:has(img))) {
  background: radial-gradient(circle, var(--border) 1px, transparent 1px) center / 18px 18px, var(--muted);
  text-align: center;
}
.studio-workspace-admin :deep(.studio-frame-hint) { display: grid; justify-items: center; gap: .45em; }
.studio-workspace-admin :deep(.studio-frame-hint svg) { color: var(--primary); margin-bottom: .35em; }
.studio-workspace-admin :deep(.studio-frame-hint h3) { font-size: 1.15em; font-weight: 650; }
.studio-workspace-admin :deep(.studio-frame-hint p) { font-size: var(--admin-label); color: var(--muted-foreground); }
.studio-workspace-admin :deep(.studio-stage-footer) {
  flex: none;
  gap: .65em;
  padding: 7px 12px;
}
.studio-workspace-admin :deep(.studio-stage-footer > span) { flex: none; font-size: var(--admin-small); }
.studio-workspace-admin :deep(.studio-stage-footer > button) { width: 2em; height: 2em; }
.studio-workspace-admin :deep(.studio-history-strip) {
  padding: 3px;
  gap: .6em;
  overscroll-behavior-x: contain;
  scrollbar-width: none;
}
.studio-workspace-admin :deep(.studio-history-thumb) {
  width: clamp(44px, 5.5dvh, 64px);
  height: auto;
  aspect-ratio: 1;
  border: 0;
  box-shadow: none;
}
.studio-workspace-admin :deep(.studio-history-thumb img) { object-position: center 25%; }
@container preview (width < 42rem) {
  .studio-workspace-admin :deep(.studio-result-actions) {
    flex-basis: 100%;
    max-width: none;
  }
  .studio-workspace-admin :deep(.studio-stage-header:has(.studio-result-actions) > div:first-child) {
    width: 100%;
  }
  .studio-workspace-admin :deep(.studio-drive-link) { margin-inline-start: auto; }
}
@container preview (width < 26rem) {
  .studio-workspace-admin :deep(.studio-result-actions :is(button, a)) { padding-inline: .4em; gap: .25em; }
  .studio-workspace-admin :deep(.studio-stage-footer) { gap: .35em; }
}
@container preview (width < 23rem) {
  .studio-workspace-admin :deep(.studio-target-size > span:first-child) { display: none; }
  .studio-workspace-admin :deep(.studio-stage-header) { padding-inline: 7px; }
  .studio-workspace-admin :deep(.studio-result-actions) { gap: 4px; }
  .studio-workspace-admin :deep(.studio-result-actions :is(button, a):not([aria-label]) svg) { display: none; }
}
/* 超宽短屏沿用普通桌面的控件密度，避免导航和大号控件挤占编辑区。 */
@media (min-width: 2200px) and (height < 900px) {
  .studio-workspace-admin {
    --admin-base: 15px;
    --admin-label: 14px;
    --admin-small: 13px;
    --admin-control-height: 36px;
    --studio-slot-height: clamp(6rem, 33dvh - 10rem, 18rem);
  }
}
@container controls (width < 39rem) {
  .studio-workspace-admin :deep(.studio-section-header .h-7) { padding-inline: .4em; }
  .studio-workspace-admin :deep(.studio-recipe-actions) { gap: .18rem; }
  .studio-workspace-admin :deep(.studio-clear-label) { display: none; }
  .studio-workspace-admin :deep(.studio-params-grid button) { padding-inline: .55rem; }
}
@container controls (width < 31rem) {
  .studio-workspace-admin :deep(.studio-params-grid) { grid-template-columns: repeat(2, minmax(0, 1fr)); }
}
@container controls (width < 24rem) {
  .studio-workspace-admin :deep(.studio-params-grid button) { font-size: var(--admin-small); padding-inline: .4rem; gap: .2rem; }
  .studio-workspace-admin :deep(.studio-recipe-actions) { width: 100%; justify-content: space-between; }
  .studio-workspace-admin :deep(.studio-recipe-actions .h-7) { padding-inline: .3em; }
  .studio-workspace-admin :deep(.studio-recipe-actions .h-7:not(:last-child) svg) { display: none; }
}
@container controls (width < 18rem) {
  .studio-workspace-admin :deep(.studio-params-grid) { grid-template-columns: minmax(0, 1fr); }
}
@container workspace (width < 60rem) {
  .studio-workspace-admin { height: auto; }
  .studio-workspace-admin :deep(.studio-shell) { grid-template-columns: minmax(0, 1fr); height: auto; }
  .studio-workspace-admin :deep(.studio-controls) { border: 0; padding: 0; overflow: visible; }
  .studio-workspace-admin :deep(.studio-prompt-editor) { height: 12rem; }
  .studio-workspace-admin :deep(.studio-sticky-cta) { position: static; }
  .studio-workspace-admin :deep(.studio-stage) {
    height: auto;
    min-height: 0;
    max-height: var(--studio-layout-height);
  }
  .studio-workspace-admin :deep(.studio-stage-canvas) {
    flex: 0 1 auto;
    min-height: 0;
    aspect-ratio: var(--studio-aspect);
  }
  .studio-workspace-admin :deep(.studio-stage-canvas:has(.studio-stage-loading)) { min-height: 22rem; }
}
@container workspace (width < 28rem) {
  .studio-workspace-admin :deep(.studio-target-size > span:first-child) { display: none; }
}
</style>

<script setup lang="ts">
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
.studio-workspace-admin {
  --studio-gap: calc(var(--admin-gap) * .72);
  --studio-slot-height: clamp(6.75rem, 15dvh, 14rem);
  display: block;
  min-width: 0;
  height: 100%;
}
.studio-workspace-admin :deep(.studio-shell) {
  height: 100%;
  min-height: 37rem;
  gap: calc(var(--admin-gap) * 1.5);
  grid-template-columns: minmax(34rem, 40fr) minmax(0, 60fr);
  align-items: stretch;
}
.studio-workspace-admin :deep(.studio-controls) {
  min-width: 0;
  min-height: 0;
  gap: var(--studio-gap);
  overflow-y: auto;
  scrollbar-gutter: auto;
  padding-inline-end: calc(var(--admin-gap) * 1.5);
  border-inline-end: 1px solid var(--border);
  container: controls / inline-size;
}
.studio-workspace-admin :deep(:is(.studio-section, .studio-stage, .studio-sticky-cta)) {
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
.studio-workspace-admin :deep(.studio-section:first-child) {
  grid-template-columns: repeat(4, minmax(0, 1fr));
  column-gap: .7em;
}
.studio-workspace-admin :deep(.studio-section-header) { grid-column: 1 / -1; flex-wrap: wrap; }
.studio-workspace-admin :deep(.studio-section-header .h-7) {
  font-size: var(--admin-small);
  height: calc(var(--admin-control-height) - .4rem);
  padding-inline: .55em;
}
.studio-workspace-admin :deep(.studio-section-header button[aria-pressed=true]) {
  color: var(--admin-blue-fg);
  background: var(--admin-blue-bg);
  border-color: transparent;
}
.studio-workspace-admin :deep(.studio-section-header h2),
.studio-workspace-admin :deep(.studio-stage-header h2) { font-size: calc(var(--admin-base) + 3px); }
.studio-workspace-admin :deep(.studio-slots-grid) { display: contents; }
.studio-workspace-admin :deep(:is(.studio-base-drop, .studio-base-card, .studio-slot-card)) {
  display: flex;
  flex-direction: column;
  flex-wrap: nowrap;
  justify-content: space-between;
  align-items: stretch;
  min-width: 0;
  gap: 0;
  padding: 0;
  overflow: hidden;
  border-radius: .75rem;
  font-size: var(--admin-label);
}
.studio-workspace-admin :deep(.studio-slot-media) { aspect-ratio: auto; height: var(--studio-slot-height); }
.studio-workspace-admin :deep(.studio-slot-head),
.studio-workspace-admin :deep(.studio-slot-foot) {
  flex-wrap: wrap;
  justify-content: space-between;
  min-height: 2.4em;
  padding: .22em .42em;
}
.studio-workspace-admin :deep(.studio-slot-foot:has(.studio-slot-title)) {
  align-items: start;
  flex-direction: column;
  gap: .1em;
}
.studio-workspace-admin :deep(.studio-slot-name) { font-size: var(--admin-label); }
.studio-workspace-admin :deep(.studio-slot-title) { max-width: 100%; font-size: var(--admin-small); }
.studio-workspace-admin :deep(.studio-slot-foot-actions) {
  color: var(--muted-foreground);
  width: 100%;
  justify-content: space-around;
}
.studio-workspace-admin :deep(.studio-upload) {
  display: grid;
  align-content: center;
  justify-items: center;
  gap: .35em;
  width: 100%;
  height: 100%;
  color: var(--primary);
  font-size: var(--admin-label);
}
.studio-workspace-admin :deep(.studio-upload span) { font-size: var(--admin-small); color: var(--muted-foreground); }
.studio-workspace-admin :deep(.studio-upload:is(:hover, :focus-visible)) {
  background: var(--selected);
  outline-offset: -3px;
}
.studio-workspace-admin :deep(.studio-params-grid) {
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: var(--studio-gap) var(--admin-gap);
}
.studio-workspace-admin :deep(.studio-params-grid > div > span) { font-size: var(--admin-label); }
.studio-workspace-admin :deep(.studio-params-grid :is(button, .h-9)) {
  height: var(--admin-control-height);
  font-size: var(--admin-label);
  border-radius: .55rem;
}
.studio-workspace-admin :deep(.studio-prompt-card) { flex: 1 0 auto; }
.studio-workspace-admin :deep(.studio-prompt-editor) {
  min-height: 6.5rem;
  height: clamp(6.5rem, 12dvh, 12rem);
  padding: .75em .9em;
  font-size: var(--admin-label);
  line-height: 1.7;
}
.studio-workspace-admin :deep(.studio-sticky-cta) { flex: none; padding-block-start: .2em; }
.studio-workspace-admin :deep(.studio-generate-btn) {
  min-height: calc(var(--admin-control-height) + .7rem);
  font-size: var(--admin-base);
}
.studio-workspace-admin :deep(.studio-stage) { min-width: 0; gap: var(--studio-gap); }
.studio-workspace-admin :deep(.studio-stage-header) {
  padding: 0;
  min-height: var(--admin-control-height);
  border: 0;
  background: transparent;
}
.studio-workspace-admin :deep(.studio-stage-canvas) { background: var(--muted); border-radius: .9rem; }
.studio-workspace-admin :deep(.studio-stage-figure) { inset: var(--admin-gap); }
.studio-workspace-admin :deep(.studio-stage-figure img) { box-shadow: none; }
.studio-workspace-admin :deep(.studio-stage-empty) { max-width: 32em; gap: 1rem; }
.studio-workspace-admin :deep(.studio-stage-empty h3) { font-size: 1.25em; }
.studio-workspace-admin :deep(.studio-stage-empty p) { font-size: var(--admin-label); line-height: 1.75; }
.studio-workspace-admin :deep(.studio-stage-check) { font-size: var(--admin-small); }
.studio-workspace-admin :deep(.studio-output-info) {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: .7em 1.15em;
  overflow-wrap: anywhere;
  color: var(--muted-foreground);
  font-size: var(--admin-label);
}
.studio-workspace-admin :deep(.studio-output-info span + span) { border-inline-start: 1px solid var(--border); padding-inline-start: 1.15em; }
.studio-workspace-admin :deep(.studio-stage-footer) {
  display: grid;
  grid-template-columns: minmax(0, 1fr);
  gap: .6rem;
  padding: var(--studio-gap) 0 0;
  background: transparent;
}
.studio-workspace-admin :deep(.studio-stage-footer > span) { color: var(--foreground); font-weight: 600; font-size: var(--admin-base); }
.studio-workspace-admin :deep(.studio-history-strip) { padding: .2rem; gap: 1em; }
.studio-workspace-admin :deep(.studio-history-thumb) { width: 6.5em; height: 4.75em; }
@container controls (width < 35rem) {
  .studio-workspace-admin :deep(.studio-section:first-child) { grid-template-columns: repeat(2, minmax(0, 1fr)); }
}
@container controls (width < 24rem) {
  .studio-workspace-admin :deep(.studio-params-grid) { grid-template-columns: minmax(0, 1fr); }
}
@container workspace (width < 65rem) {
  .studio-workspace-admin { height: auto; }
  .studio-workspace-admin :deep(.studio-shell) { grid-template-columns: minmax(0, 1fr); height: auto; }
  .studio-workspace-admin :deep(.studio-controls) { border: 0; padding: 0; overflow: visible; }
  .studio-workspace-admin :deep(.studio-stage) { min-height: 33rem; height: auto; }
}
@media (height < 1050px) {
  .studio-workspace-admin { --studio-gap: .72rem; --studio-slot-height: 7rem; }
}
</style>

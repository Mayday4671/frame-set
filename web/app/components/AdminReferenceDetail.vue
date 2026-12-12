<script setup lang="ts">
import { Pencil } from '@lucide/vue'
import type { ReferenceItem } from '~/types/reference'

const props = defineProps<{ item: ReferenceItem }>()
const emit = defineEmits<{ edit: [ReferenceItem]; close: [] }>()
const groups = computed(() => referenceFacetGroups[props.item.library].map(group => ({
  label: group.label,
  tags: props.item.facets.filter(facet => facet.group === group.key).map(facet => facet.label),
})).filter(group => group.tags.length))
</script>

<template>
  <UiDialog :open="true" title="素材详情" panel-class="max-w-[min(70rem,94vw)]"
            @update:open="value => { if (!value) emit('close') }">
    <div class="reference-detail">
      <AdminReferenceImages :images="item.images" :title="item.title" />
      <article class="min-w-0">
        <div class="flex flex-wrap items-center gap-2">
          <h3 class="text-xl font-semibold">{{ item.title }}</h3>
          <UiBadge :variant="item.published ? 'success' : 'outline'">{{ item.published ? '已发布' : '未发布' }}</UiBadge>
          <UiBadge v-if="item.sensitive" variant="warning">敏感</UiBadge>
        </div>
        <dl>
          <dt>图库</dt><dd>{{ getReferenceLibrary(item.library).navLabel }}</dd>
          <dt>原站编号</dt><dd>{{ item.externalId }}</dd>
          <dt>来源</dt>
          <dd>
            <a v-if="/^https?:[/][/]/i.test(item.source.url)" :href="item.source.url" target="_blank" rel="noopener noreferrer"
               class="text-primary hover:underline">{{ item.source.name }}</a>
            <template v-else>{{ item.source.name }}</template>
          </dd>
          <template v-if="item.author"><dt>作者</dt><dd>{{ item.author }}</dd></template>
          <template v-if="item.license"><dt>授权</dt><dd>{{ item.license }}</dd></template>
          <template v-if="item.popularityRank"><dt>热榜名次</dt><dd>{{ item.popularityRank }}</dd></template>
          <template v-for="group in groups" :key="group.label">
            <dt>{{ group.label }}</dt><dd>{{ group.tags.join(' · ') }}</dd>
          </template>
          <dt>参考图片</dt><dd>{{ item.images.length }} 张</dd>
        </dl>
        <template v-if="item.description"><h4>说明</h4><p>{{ item.description }}</p></template>
        <template v-if="item.prompt"><h4>提示词</h4><p>{{ item.prompt }}</p></template>
      </article>
    </div>
    <template #footer>
      <UiButton type="button" variant="outline" @click="emit('close')">关闭</UiButton>
      <UiButton type="button" @click="emit('edit', item)"><Pencil aria-hidden="true" /> 编辑素材</UiButton>
    </template>
  </UiDialog>
</template>

<style scoped>
.reference-detail {
  display: grid;
  grid-template-columns: minmax(0, .95fr) minmax(0, 1fr);
  align-items: start;
  gap: clamp(1.5rem, 2vw, 2.5rem);
  padding-block-start: 1.25rem;
  overflow-wrap: anywhere;
}
dl { display: grid; grid-template-columns: 6em minmax(0, 1fr); gap: .9em; margin-block: 1.6em; }
dt, p { color: var(--muted-foreground); }
h4 { font-weight: 600; margin-block: 1.25em .5em; }
p { white-space: pre-wrap; line-height: 1.8; }
@media (width < 810px) { .reference-detail { grid-template-columns: minmax(0, 1fr); } }
</style>

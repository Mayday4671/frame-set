<script setup lang="ts">
/** 后台参考图库单条素材详情弹窗内容，支持多图切换、提示词复制与跳转编辑。 */
import { Copy, ExternalLink, Pencil } from '@lucide/vue'
import { useToastManager } from 'reka-ui'
import type { ReferenceItem } from '~/types/reference'

const props = defineProps<{ item: ReferenceItem; initialImage?: number }>()
const emit = defineEmits<{ edit: [ReferenceItem, number]; close: [] }>()
const activeImage = ref(props.initialImage ?? 0)
const { add: notify } = useToastManager()
const groups = computed(() => referenceFacetGroups[props.item.library].map(group => ({
  label: group.label,
  tags: props.item.facets.filter(facet => facet.group === group.key).map(facet => facet.label),
})).filter(group => group.tags.length))
const description = computed(() => {
  const { description, title, prompt } = props.item
  const text = description?.trim()
  return text && text !== title && !prompt?.includes(text) ? text : ''
})

async function copyPrompt() {
  if (!props.item.prompt) return
  try {
    await navigator.clipboard.writeText(props.item.prompt)
    notify({ status: 'success', title: '已复制提示词' })
  } catch {
    notify({ status: 'error', title: '复制失败，请手动选择文字' })
  }
}
</script>

<template>
  <AdminReferenceImages v-model="activeImage" :images="item.images" :title="item.title" dialog-title="素材详情" @close="emit('close')">
    <template #heading>
      <div class="reference-preview-badges">
        <UiBadge variant="secondary">{{ getReferenceLibrary(item.library).navLabel }}</UiBadge>
        <UiBadge :variant="item.published ? 'success' : 'outline'">{{ item.published ? '已发布' : '未发布' }}</UiBadge>
        <UiBadge v-if="item.sensitive" variant="warning">敏感</UiBadge>
        <UiBadge v-if="item.popularityRank" variant="outline">热门 #{{ item.popularityRank }}</UiBadge>
      </div>
      <h3 class="reference-preview-title">{{ item.title }}</h3>
    </template>

    <dl class="reference-preview-facts border-t border-border pt-3">
      <dt>原站编号</dt><dd>{{ item.externalId }}</dd>
      <dt>来源</dt>
      <dd>
        <a v-if="/^https?:[/][/]/i.test(item.source.url)" :href="item.source.url" target="_blank" rel="noopener noreferrer"
           class="hover:underline">{{ item.source.name }} <ExternalLink class="inline size-3" aria-hidden="true" /></a>
        <template v-else>{{ item.source.name }}</template>
      </dd>
      <template v-if="item.author"><dt>作者</dt><dd>{{ item.author }}</dd></template>
      <template v-if="item.license"><dt>授权</dt><dd>{{ item.license }}</dd></template>
      <template v-for="group in groups" :key="group.label">
        <dt>{{ group.label }}</dt><dd>{{ group.tags.join(' · ') }}</dd>
      </template>
    </dl>
    <p v-if="description" class="whitespace-pre-wrap text-sm leading-relaxed text-muted-foreground">{{ description }}</p>
    <div v-if="item.prompt" class="reference-preview-prompt">
      <div class="flex items-center justify-between gap-2">
        <h4 class="text-xs font-semibold">提示词</h4>
        <UiButton type="button" variant="outline" size="sm" @click="copyPrompt"><Copy aria-hidden="true" /> 复制</UiButton>
      </div>
      <p>{{ item.prompt }}</p>
    </div>
    <template #footer>
      <UiButton type="button" variant="outline" @click="emit('close')">关闭</UiButton>
      <UiButton type="button" @click="emit('edit', item, activeImage)"><Pencil aria-hidden="true" /> 编辑素材</UiButton>
    </template>
  </AdminReferenceImages>
</template>

<style scoped>
.reference-preview-facts { font-size: 13px; row-gap: 7px; }
.reference-preview-prompt p { line-height: 1.7; }
</style>

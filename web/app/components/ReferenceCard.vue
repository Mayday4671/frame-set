<script setup lang="ts">
/** 参考图库（动作/服装/人像）单条素材卡片，支持收藏、详情预览与一键加入角色配方。 */
import { Bookmark, Check, Plus } from '@lucide/vue'
import { useToastManager } from 'reka-ui'
import type { ReferenceImage, ReferenceItem } from '~/types/reference'

const props = defineProps<{ item: ReferenceItem; image: ReferenceImage; related: ReferenceImage[]; compact?: boolean; highlighted?: boolean }>()
defineEmits<{ preview: [ReferenceImage]; pick: [ReferenceImage] }>()
const { slots } = useReferenceRecipe()
const { isFavorited, ready: favReady, busy: favBusy, problem: favProblem, toggleReference } = useReferenceFavorites()
const { add: notify } = useToastManager()
const pickedImage = shallowRef<ReferenceImage>()
const current = computed(() => pickedImage.value && props.related.includes(pickedImage.value) ? pickedImage.value : props.image)
const picked = computed(() => slots.value[props.item.library]?.id === props.item.id
  && slots.value[props.item.library]?.imageUrl === current.value.url)
const favorited = computed(() => isFavorited(props.item.id))

async function toggleFavorite() {
  const result = await toggleReference(props.item, current.value.url)
  if (result === 'added') notify({ status: 'success', title: '已加入收藏' })
  else if (result === 'removed') notify({ status: 'default', title: '已取消收藏' })
  else if (favProblem.value) notify({ status: 'error', title: favProblem.value })
}
const facet = (group: string) => props.item.facets.find(value => value.group === group)?.label
const leftBadge = computed(() => {
  const { library, externalId, source } = props.item
  if (library === 'portrait') return facet('type')
  if (library === 'pose' && source.key === 'ai-pose-gallery') return externalId.match(/(?:^|_)(P\d+)$/)?.[1] ?? externalId
  return externalId
})
const rightBadge = computed(() => {
  if (props.item.library === 'portrait') return facet('hair-length')
  if (props.item.library === 'costume') return facet('category')
  return current.value.view ? referenceViewNames[current.value.view] : null
})
const meta = computed(() => {
  if (props.item.library === 'pose') return [facet('body'), facet('action')].filter(Boolean).join(' · ') || props.item.source.name
  if (props.item.library === 'portrait') return [props.item.externalId, props.item.license].filter(Boolean).join(' · ')
  return props.item.source.name
})
const tags = computed(() => props.item.library === 'costume'
  ? props.item.facets.filter(value => value.group === 'garment' || value.group === 'color').slice(0, 4) : [])
</script>

<template>
  <UiCard as="article" class="reference-card" :data-library="item.library" :data-highlighted="highlighted || undefined">
    <InspiraGlowBorder v-if="!compact" class="reference-card-glow" :border-radius="12" :border-width="1.5" :duration="3" randomize />
    <AdminMediaGlow v-else />
    <div class="reference-card-media">
      <button type="button" class="reference-card-image" :aria-label="(compact ? '选中 ' : '查看 ') + item.title"
              :aria-pressed="compact ? highlighted : undefined" @click="!compact && $emit('preview', current)">
        <UiImageReveal>
          <ReferencePicture :image="current" thumbnail :alt="current.alt || item.title"
                            :width="current.width ?? undefined" :height="current.height ?? undefined"
                            loading="lazy" decoding="async" class="text-xs">
            图片暂不可用
          </ReferencePicture>
        </UiImageReveal>
      </button>
      <UiBadge v-if="leftBadge" class="reference-media-badge reference-badge-start rounded-full border-white/15 bg-zinc-900/78 px-1.5 font-semibold text-white backdrop-blur-xs">{{ leftBadge }}</UiBadge>
      <UiBadge v-if="rightBadge" class="reference-media-badge reference-badge-end rounded-full border-border bg-card/90 px-1.5 font-semibold text-foreground shadow-xs backdrop-blur-xs">{{ rightBadge }}</UiBadge>
      <UiBadge v-if="item.popularityRank" class="reference-media-badge reference-rank bg-card/92 backdrop-blur-xs" variant="outline">热门 #{{ item.popularityRank }}</UiBadge>
      <div class="reference-card-actions" @click.stop @dblclick.stop>
        <UiButton type="button" variant="ghost" size="sm"
                  class="h-6 gap-1 rounded-full border border-white/15 bg-zinc-900/80 px-2.5 text-[11px] text-white shadow-sm backdrop-blur-xs hover:bg-zinc-900 hover:text-white aria-pressed:bg-primary aria-pressed:text-primary-foreground aria-pressed:hover:bg-primary/90 aria-pressed:hover:text-primary-foreground [&_svg]:size-3"
                  :aria-pressed="picked"
                  :aria-label="(picked ? '已加入配方 ' : '加入配方 ') + item.title" @click="$emit('pick', current)">
          <Check v-if="picked" aria-hidden="true" /><Plus v-else aria-hidden="true" /> {{ picked ? '已加入' : '加入配方' }}
        </UiButton>
        <UiButton type="button" variant="ghost" size="icon"
                  class="size-6 rounded-full border border-white/15 bg-zinc-900/80 text-white shadow-sm backdrop-blur-xs hover:bg-zinc-900 hover:text-white aria-pressed:bg-primary aria-pressed:text-primary-foreground aria-pressed:hover:bg-primary/90 aria-pressed:hover:text-primary-foreground [&_svg]:size-3"
                  :disabled="!favReady || favBusy" :aria-pressed="favorited"
                  :aria-label="(favorited ? '取消收藏 ' : '收藏 ') + item.title"
                  :title="favorited ? '取消收藏' : '收藏'" @click="toggleFavorite">
          <Bookmark :fill="favorited ? 'currentColor' : 'none'" aria-hidden="true" />
        </UiButton>
      </div>
    </div>
    <div class="reference-card-body">
      <button type="button" class="reference-card-title" :aria-pressed="compact ? highlighted : undefined"
              @click="!compact && $emit('preview', current)">{{ item.title }}</button>
      <p class="reference-card-meta">{{ meta }}</p>
      <button v-if="compact" type="button"
              class="w-fit text-xs text-primary hover:underline focus-visible:outline-2 focus-visible:outline-primary"
              :aria-label="(related.length > 1 ? '切换视角 ' : '预览 ') + item.title" @click.stop="$emit('preview', current)" @dblclick.stop>
        {{ related.length > 1 ? `切换视角（${related.length}）` : '预览' }}
      </button>
      <div v-else-if="related.length > 1" class="reference-card-angles" role="group" :aria-label="item.title + '的视角'">
        <UiButton v-for="(option, index) in related" :key="index" type="button" variant="ghost" size="sm"
                  :aria-label="referenceImageLabel(option)" :aria-pressed="option === current" @click="pickedImage = option">
          <ReferencePicture :image="option" thumbnail alt="" loading="lazy" decoding="async" class="h-[29px]" />
          <span>{{ option.view ? referenceViewNames[option.view] : referenceVariantNames[option.variant] }}</span>
        </UiButton>
      </div>
      <div v-if="tags.length" class="reference-card-tags">
        <UiBadge v-for="tag in tags" :key="tag.group + ':' + tag.key" variant="outline">{{ tag.label }}</UiBadge>
      </div>
    </div>
  </UiCard>
</template>

<style scoped>
.reference-card[data-highlighted] {
  --media-glow-idle-opacity: .84;
  background: var(--selected);
}
.reference-card-image :deep(.picture-unavailable) { width: 100%; min-height: 110px; aspect-ratio: 4 / 5; }
</style>

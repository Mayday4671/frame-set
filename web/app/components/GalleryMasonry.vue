<script setup lang="ts">
import type { CatalogCard } from '~/types/catalog'

const props = defineProps<{ items: CatalogCard[] }>()
const container = useTemplateRef<HTMLElement>('container')
const placement = shallowRef<{ height: number; cards: Record<string, { insetInlineStart: string; top: string }> }>()
let observer: ResizeObserver | undefined
let frame = 0
const observed = new Set<Element>()

function arrange() {
  const grid = container.value
  if (!grid?.clientWidth) return
  const style = getComputedStyle(grid)
  const count = Number(style.getPropertyValue('--gallery-columns'))
  const gap = Number.parseFloat(style.getPropertyValue('--gallery-gap'))
  if (!count || !Number.isFinite(gap)) return
  const step = (grid.getBoundingClientRect().width + gap) / count
  const heights = Array<number>(count).fill(0)
  const cards: NonNullable<typeof placement.value>['cards'] = {}
  for (const card of grid.querySelectorAll<HTMLElement>('[data-gallery-slug]')) {
    const slug = card.dataset.gallerySlug!
    const height = Math.ceil(card.getBoundingClientRect().height)
    const column = heights.indexOf(Math.min(...heights))
    const top = heights[column]!
    cards[slug] = { insetInlineStart: `${step * column}px`, top: `${top}px` }
    heights[column] = top + height + gap
  }
  const height = Math.max(0, Math.max(...heights) - gap)
  if (height !== placement.value?.height || Object.keys(cards).length !== Object.keys(placement.value.cards).length
      || Object.entries(cards).some(([slug, position]) => {
        const previous = placement.value?.cards[slug]
        return previous?.top !== position.top || previous.insetInlineStart !== position.insetInlineStart
      })) {
    placement.value = { height, cards }
  }
}

function scheduleLayout() {
  if (frame) return
  frame = requestAnimationFrame(() => {
    frame = 0
    arrange()
  })
}

function observeCards() {
  const grid = container.value
  if (!observer || !grid) return
  const cards = new Set(grid.querySelectorAll('[data-gallery-slug]'))
  for (const element of observed) {
    if (cards.has(element)) continue
    observer.unobserve(element)
    observed.delete(element)
  }
  for (const element of cards) {
    if (observed.has(element)) continue
    observer.observe(element)
    observed.add(element)
  }
  scheduleLayout()
}

onMounted(() => {
  if (!container.value || !('ResizeObserver' in window)) return
  observer = new ResizeObserver(scheduleLayout)
  observer.observe(container.value)
  observeCards()
})
watch(() => props.items, observeCards, { flush: 'post' })
onBeforeUnmount(() => {
  observer?.disconnect()
  if (frame) cancelAnimationFrame(frame)
})
</script>

<template>
  <div ref="container" class="gallery-grid gallery-stream" :class="{ 'gallery-stream-positioned': placement }"
       :style="placement ? { height: `${placement.height}px` } : undefined">
    <TransitionGroup name="gallery-card-entry">
      <GalleryCard v-for="(item, index) in items" :key="item.slug" :item="item"
                   :priority="index < 4" :data-gallery-slug="item.slug" :data-positioned="Boolean(placement?.cards[item.slug])"
                   :style="{ ...placement?.cards[item.slug], '--cover-ratio': item.cover.width / item.cover.height }" />
    </TransitionGroup>
  </div>
</template>

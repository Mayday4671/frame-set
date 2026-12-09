type CardPosition = { insetInlineStart: string; top: string }

/**
 * 响应式瀑布流绝对定位布局 Hook。
 * 读取容器 CSS 变量 `--gallery-columns` 与 `--gallery-gap`，配合 ResizeObserver + requestAnimationFrame 将每张卡片放入当前最矮列。
 */
export function useGalleryMasonry(container: Readonly<Ref<HTMLElement | null>>, entries: () => readonly unknown[]) {
  const placement = shallowRef<{ height: number; cards: Map<string, CardPosition> }>()
  const selector = ':scope > [data-gallery-card]'
  const observed = new Set<HTMLElement>()
  let observedGrid: HTMLElement | null = null
  let observer: ResizeObserver | undefined
  let frame = 0

  /** 按最短列贪心算法重新计算每张卡片的绝对坐标与容器总高度，仅在布局实际变化时更新响应式引用 */
  function arrange() {
    const grid = container.value
    if (!grid?.clientWidth) return
    const style = getComputedStyle(grid)
    const count = Number(style.getPropertyValue('--gallery-columns'))
    const gap = Number.parseFloat(style.getPropertyValue('--gallery-gap'))
    if (!count || !Number.isFinite(gap)) return

    const step = (grid.getBoundingClientRect().width + gap) / count
    const heights = Array<number>(count).fill(0)
    const cards = new Map<string, CardPosition>()
    for (const card of grid.querySelectorAll<HTMLElement>(selector)) {
      const column = heights.indexOf(Math.min(...heights))
      const top = heights[column]!
      cards.set(card.dataset.galleryCard!, { insetInlineStart: `${step * column}px`, top: `${top}px` })
      heights[column] = top + Math.ceil(card.getBoundingClientRect().height) + gap
    }

    const height = Math.max(0, Math.max(...heights) - gap)
    const previous = placement.value
    if (height !== previous?.height || cards.size !== previous.cards.size || [...cards].some(([key, position]) => {
      const old = previous.cards.get(key)
      return old?.top !== position.top || old.insetInlineStart !== position.insetInlineStart
    })) {
      placement.value = { height, cards }
    }
  }

  /** 合并同一帧内多次 ResizeObserver 回调，延后至下一动画帧统一重排 */
  function scheduleLayout() {
    if (frame) return
    frame = requestAnimationFrame(() => {
      frame = 0
      arrange()
    })
  }

  /** 增量同步 ResizeObserver 监听的卡片 DOM 集合并触发一次重排 */
  function observeCards() {
    if (!observer) return
    const grid = container.value
    if (grid !== observedGrid) {
      observer.disconnect()
      observed.clear()
      observedGrid = grid
      placement.value = undefined
      if (grid) observer.observe(grid)
    }
    if (!grid) return

    const cards = new Set(grid.querySelectorAll<HTMLElement>(selector))
    for (const card of observed) {
      if (cards.has(card)) continue
      observer.unobserve(card)
      observed.delete(card)
    }
    for (const card of cards) {
      if (observed.has(card)) continue
      observer.observe(card)
      observed.add(card)
    }
    scheduleLayout()
  }

  onMounted(() => {
    if (!('ResizeObserver' in window)) return
    observer = new ResizeObserver(scheduleLayout)
    observeCards()
  })
  watch([container, entries], observeCards, { flush: 'post' })
  onBeforeUnmount(() => {
    observer?.disconnect()
    if (frame) cancelAnimationFrame(frame)
  })

  return placement
}

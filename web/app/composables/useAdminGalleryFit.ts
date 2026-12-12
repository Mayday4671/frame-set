import { useResizeObserver } from '@vueuse/core'

/** 按实际可用高度排整行。切换每页条数时只增加行数，保持卡片尺寸。 */
export function useAdminGalleryFit(grid: Readonly<Ref<HTMLElement | null>>, options: {
  paused: () => boolean
  minHeight: (columnWidth: number) => number
  maxRows: number
  onFit: (size: number) => void
}) {
  const rowHeight = ref<number>()
  let rows = 0
  useResizeObserver(grid, ([entry]) => {
    if (!entry?.contentRect.width || !entry.contentRect.height) return
    const { width, height } = entry.contentRect
    const styles = getComputedStyle(entry.target)
    const columns = styles.gridTemplateColumns.split(' ').length
    const gap = Number.parseFloat(styles.rowGap)
    // 批量操作条出现时，保持已勾选的素材和当前页不变。
    if (!options.paused() || !rows) {
      const minHeight = options.minHeight(width / columns)
      rows = Math.max(1, Math.min(options.maxRows, Math.floor((height + gap) / (minHeight + gap))))
      options.onFit(columns * rows)
    }
    rowHeight.value = Math.max(155, Math.floor((height - (rows - 1) * gap) / rows))
  })
  return rowHeight
}

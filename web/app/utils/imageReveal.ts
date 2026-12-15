/** 共用一个视口观察器，按封面在当前屏幕中的位置安排首次显影。 */
const pending = new WeakMap<Element, (delay: number) => void>()
let observer: IntersectionObserver | undefined

export function observeImageReveal(element: HTMLElement, reveal: (delay: number) => void) {
  observer ??= new IntersectionObserver(entries => {
    const visible = entries.filter(entry => entry.isIntersecting)
      .sort((a, b) => a.boundingClientRect.top - b.boundingClientRect.top
        || a.boundingClientRect.left - b.boundingClientRect.left)

    // 只错开同批进入视口的图片，大批量加载时限制等待时间。
    visible.forEach(({ target }, index) => {
      observer?.unobserve(target)
      pending.get(target)?.(Math.min(index * 70, 350))
      pending.delete(target)
    })
  })
  pending.set(element, reveal)
  observer.observe(element)
  return () => {
    observer?.unobserve(element)
    pending.delete(element)
  }
}

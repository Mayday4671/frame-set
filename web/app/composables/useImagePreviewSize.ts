/** 图片载入前用记录中的尺寸预排，加载后按真实尺寸校准，兼容旧数据和更换链接。 */
export function useImagePreviewSize(active: () => {
  src?: string | null; width?: number | string | null; height?: number | string | null
} | undefined) {
  const measured = ref<{ width: number; height: number }>()
  watch(() => active()?.src, () => { measured.value = undefined }, { flush: 'sync' })
  function measure(width: number, height: number) {
    if (width && height) measured.value = { width, height }
  }
  const size = computed(() => {
    const image = active()
    const width = Number(image?.width)
    const height = Number(image?.height)
    return measured.value ?? (image?.src && width > 0 && height > 0 ? { width, height } : undefined)
  })
  const ratio = computed(() => size.value ? size.value.width / size.value.height : 1)
  const style = computed(() => ({ '--media-ratio': ratio.value }))
  return { measure, size, ratio, style }
}

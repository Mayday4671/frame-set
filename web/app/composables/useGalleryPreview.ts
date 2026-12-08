/** 控制图库页内作品详情弹窗当前打开的作品 slug */
export function useGalleryPreview() {
  return useState<string | null>('gallery-preview-slug', () => null)
}

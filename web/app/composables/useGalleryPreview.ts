export function useGalleryPreview() {
  return useState<string | null>('gallery-preview-slug', () => null)
}

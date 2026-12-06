import type { RouteLocationNormalizedLoaded } from 'vue-router'

export function queryValue(value: unknown, max = 120) {
  return typeof value === 'string' ? value.trim().slice(0, max) : ''
}

export function galleryReturn(value: unknown) {
  if (typeof value !== 'string' || !/^\/(?:explore|favorites)?(?:\?[^#]*)?$/.test(value)) return '/'
  return value.replace(/^\/explore(?=\?|$)/, '/')
}

export function isGalleryPath(path: string) {
  return isFilterableGalleryPath(path) || path === '/favorites'
}

export function isFilterableGalleryPath(path: string): path is '/' {
  return path === '/'
}

export function legacyGalleryPreviewSlug(route: RouteLocationNormalizedLoaded) {
  const slug = route.query.case
  return isGalleryPath(route.path) && typeof slug === 'string' && /^[a-z0-9-]{1,120}$/.test(slug)
    ? slug
    : null
}

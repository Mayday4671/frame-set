/** 在图库与详情间传递来源位置和返回路径。 */
import type { RouteLocationNormalizedLoaded } from 'vue-router'

/** 提取并截断单值路由查询参数 */
export function queryValue(value: unknown, max = 120) {
  return typeof value === 'string' ? value.trim().slice(0, max) : ''
}

/**
 * 校验并规范化详情页返回路径：仅允许跳回首页或收藏页，并将历史 `/explore` 路径重写为 `/`。
 */
export function galleryReturn(value: unknown) {
  if (typeof value !== 'string' || !/^\/(?:explore|favorites)?(?:\?[^#]*)?$/.test(value)) return '/'
  return value.replace(/^\/explore(?=\?|$)/, '/')
}

/** 判断路径是否属于支持作品预览弹窗的图库页（首页或收藏页） */
export function isGalleryPath(path: string) {
  return isFilterableGalleryPath(path) || path === '/favorites'
}

/** 判断路径是否属于可筛选的公开图库首页 */
export function isFilterableGalleryPath(path: string): path is '/' {
  return path === '/'
}

/** 解析旧版 `?case=<slug>` 弹窗分享链接中的合法作品 slug */
export function legacyGalleryPreviewSlug(route: RouteLocationNormalizedLoaded) {
  const slug = route.query.case
  return isGalleryPath(route.path) && typeof slug === 'string' && /^[a-z0-9-]{1,120}$/.test(slug)
    ? slug
    : null
}

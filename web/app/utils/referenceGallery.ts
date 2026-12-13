/** 定义参考图库入口、筛选分组、画面标签与图片回退顺序。 */
import type { ReferenceFacets, ReferenceImage, ReferenceLibrary, ReferenceVariant, ReferenceView } from '~/types/reference'

/** 三大参考图库元信息配置（导航、标题、引导文案共用） */
export const referenceLibraries = [
  { key: 'pose', name: '动作姿势', navLabel: '动作姿势库', short: '姿势', description: '按动作和镜头角度检索，查看参考图、白模和深度图。' },
  { key: 'costume', name: '服装穿搭', navLabel: '服装穿搭库', short: '服装', description: '按风格、场景、单品和配色挑选一套造型。' },
  { key: 'portrait', name: '人像发型', navLabel: '人像颜值库', short: '人像', description: '从正脸参考和造型人像中挑选发长与发型。' },
] as const

export const referenceStudioLink = { to: '/references/studio', label: 'AI 角色合成台' } as const

export const referenceFacetGroups = {
  pose: [{ key: 'body', label: '取景' }, { key: 'action', label: '动作' }],
  costume: [{ key: 'style', label: '风格' }, { key: 'category', label: '分类' }, { key: 'garment', label: '单品' }, { key: 'color', label: '颜色' }],
  portrait: [{ key: 'type', label: '类型' }, { key: 'hair-length', label: '发长' }, { key: 'hairstyle', label: '发型' }],
} as const

export const referenceVariantNames: Record<ReferenceVariant, string> = {
  reference: '参考图', mannequin: '素体白模', depth: '深度图',
}

export const referenceViewNames: Record<ReferenceView, string> = {
  front: '正面', top: '俯视', low: '仰视', side: '侧面', 'three-quarter': '斜侧', back: '背面',
}

export const referenceLibraryOptions = referenceLibraries.map(item => ({ value: item.key, label: item.name }))
export const referenceVariantOptions = Object.entries(referenceVariantNames).map(([value, label]) => ({ value, label }))
export const referenceViewOptions = Object.entries(referenceViewNames).map(([value, label]) => ({ value, label }))

/** 按图库标识查找对应的元信息配置 */
export function getReferenceLibrary(key: ReferenceLibrary) {
  return referenceLibraries.find(item => item.key === key)!
}

export function referenceSourceOptions(sources: ReferenceFacets['sources'] = []) {
  return [{ value: '_all', label: '全部来源' }, ...sources.map(({ sourceKey, name }) => ({ value: sourceKey, label: name }))]
}

/** 真人只合并现有的两类写实人像，同组取并集，不把未标注或新增类型自动归为真人。 */
export function portraitPhotoFilter(typeKeys: string[]) {
  if (!typeKeys.includes('front') || !typeKeys.includes('styled')) return
  return { value: 'type:front,type:styled', label: '真人' }
}

export function referenceCoverImage(library: ReferenceLibrary, images: ReferenceImage[]) {
  return (library === 'pose' ? images.find(image => image.variant === 'mannequin') : undefined) ?? images[0]
}

export function referenceImageSources(image?: Pick<ReferenceImage, 'url' | 'thumbnailUrl'>, thumbnail = false) {
  if (!image) return []
  const { url, thumbnailUrl } = image
  const urls = thumbnail ? [thumbnailUrl, url] : [url, thumbnailUrl]
  return [...new Set(urls.filter((src): src is string => !!src && /^(https?:\/\/|\/(?!\/))/i.test(src)))]
}

/** 拼接单张参考图的“变体 · 机位视角”展示标签 */
export function referenceImageLabel(image: ReferenceImage) {
  return [referenceVariantNames[image.variant], image.view && referenceViewNames[image.view]].filter(Boolean).join(' · ')
}

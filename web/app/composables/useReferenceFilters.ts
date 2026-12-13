/** 后台图库和合成台共用筛选选项、请求参数与姿势图匹配规则。 */
import type { ReferenceFacets, ReferenceImage, ReferenceLibrary } from '~/types/reference'

export function useReferenceFilters(library: ReferenceLibrary, facets: Ref<ReferenceFacets | undefined | null>, safe = () => false) {
  const selected = ref<Record<string, string>>({})
  const groups = computed(() => {
    const options = []
    const sources = referenceSourceOptions(facets.value?.sources)
    if (sources.length > 1) options.push({ key: 'source', label: '素材来源', options: sources })
    for (const group of referenceFacetGroups[library]) {
      const values = (facets.value?.values ?? []).filter(value =>
        value.groupKey === group.key && (!safe() || !value.contentSensitive))
      if (!values.length) continue
      const photos = group.key === 'type' && portraitPhotoFilter(values.map(value => value.valueKey))
      options.push({
        ...group,
        options: [
          { value: '_all', label: '全部' + group.label },
          ...(photos ? [photos] : []),
          ...values.map(value => ({ value: group.key + ':' + value.valueKey, label: value.label })),
        ],
      })
    }
    if (library === 'pose' && facets.value) {
      options.push(
        { key: 'view', label: '镜头视角', options: [{ value: '_all', label: '全部视角' }, ...referenceViewOptions] },
        { key: 'variant', label: '图像类型', options: [{ value: '_all', label: '全部图像' }, ...referenceVariantOptions] },
      )
    }
    return options
  })

  // 来源和图片属性是独立的查询字段，只有标签按组拼接为 facet。
  const query = computed(() => {
    const value = (key: string) => selected.value[key] === '_all' ? undefined : selected.value[key]
    const facet = referenceFacetGroups[library].map(group => value(group.key)).filter(Boolean).join(',')
    return { source: value('source'), view: value('view'), variant: value('variant'), facet: facet || undefined }
  })
  const active = computed(() => Object.values(query.value).some(Boolean))

  /** 与后端一致，类型与视角必须命中同一张图片。保留原数组顺序，避免改变编辑时的封面。 */
  function matchesImage(image: ReferenceImage) {
    const { variant, view } = query.value
    return (!variant || image.variant === variant) && (!view || image.view === view)
  }

  return { selected, groups, query, active, matchesImage }
}

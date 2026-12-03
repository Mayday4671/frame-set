import type { LocationQuery } from 'vue-router'

interface GalleryFilters {
  q: string
  category: string
  models: string[]
  tags: string[]
  sort: 'latest' | 'popular'
}

const defaults: GalleryFilters = { q: '', category: '', models: [], tags: [], sort: 'latest' }

function facetValues(input: LocationQuery[string] | undefined): string[] {
  const values = Array.isArray(input) ? input : [input]
  return [...new Set(values.flatMap(value => typeof value === 'string' ? value.split(',') : [])
    .map(value => queryValue(value, 80)).filter(Boolean))].sort()
}

export function useGalleryFilters() {
  const filters = useState<Partial<Record<'/' | '/explore', GalleryFilters>>>('gallery-filters', () => ({}))

  function get(path: '/' | '/explore', query?: LocationQuery): GalleryFilters {
    return filters.value[path] ?? (query ? {
      q: queryValue(query.q),
      category: queryValue(query.category, 80),
      models: facetValues(query.model),
      tags: facetValues(query.tag),
      sort: query.sort === 'popular' ? 'popular' : 'latest',
    } : defaults)
  }

  function update(path: '/' | '/explore', patch: Partial<GalleryFilters>, query?: LocationQuery) {
    const next = { ...get(path, query), ...patch }
    filters.value[path] = { ...next, models: facetValues(next.models), tags: facetValues(next.tags) }
  }

  function reset(path: '/' | '/explore') {
    filters.value[path] = { ...defaults }
  }

  return { get, update, reset }
}

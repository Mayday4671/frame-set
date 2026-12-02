import type { LocationQuery } from 'vue-router'

interface GalleryFilters {
  q: string
  category: string
  model: string
  tag: string
  sort: 'latest' | 'popular'
}

const defaults: GalleryFilters = { q: '', category: '', model: '', tag: '', sort: 'latest' }

export function useGalleryFilters() {
  const filters = useState<Partial<Record<'/' | '/explore', GalleryFilters>>>('gallery-filters', () => ({}))

  function get(path: '/' | '/explore', query?: LocationQuery): GalleryFilters {
    return filters.value[path] ?? (query ? {
      q: queryValue(query.q),
      category: queryValue(query.category, 80),
      model: queryValue(query.model, 80),
      tag: queryValue(query.tag, 80),
      sort: query.sort === 'popular' ? 'popular' : 'latest',
    } : defaults)
  }

  function update(path: '/' | '/explore', patch: Partial<GalleryFilters>, query?: LocationQuery) {
    filters.value[path] = { ...get(path, query), ...patch }
  }

  function reset(path: '/' | '/explore') {
    filters.value[path] = { ...defaults }
  }

  return { get, update, reset }
}

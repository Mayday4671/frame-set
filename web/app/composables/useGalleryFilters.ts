import type { LocationQuery } from 'vue-router'

interface GalleryFilters {
  q: string
  category: string
  models: string[]
  tags: string[]
  sort: 'latest' | 'popular'
}

function facetValues(input: LocationQuery[string] | undefined): string[] {
  const values = Array.isArray(input) ? input : [input]
  return [...new Set(values.flatMap(value => typeof value === 'string' ? value.split(',') : [])
    .map(value => queryValue(value, 80)).filter(Boolean))].sort()
}

function filtersFromQuery(query: LocationQuery = {}): GalleryFilters {
  return {
    q: queryValue(query.q),
    category: queryValue(query.category, 80),
    models: facetValues(query.model),
    tags: facetValues(query.tag),
    sort: query.sort === 'popular' ? 'popular' : 'latest',
  }
}

export function useGalleryFilters() {
  const filters = useState<{ queryKey: string; selection: GalleryFilters } | null>('gallery-filters', () => null)

  function get(query?: LocationQuery): GalleryFilters {
    const initial = filtersFromQuery(query)
    return filters.value?.queryKey === JSON.stringify(initial) ? filters.value.selection : initial
  }

  function update(patch: Partial<GalleryFilters>, query?: LocationQuery) {
    const next = { ...get(query), ...patch }
    filters.value = {
      queryKey: JSON.stringify(filtersFromQuery(query)),
      selection: { ...next, models: facetValues(next.models), tags: facetValues(next.tags) },
    }
  }

  function reset() {
    filters.value = null
  }

  return { get, update, reset }
}

/** 处理图库筛选条件的解析、规范化与路由同步。 */
import type { LocationQuery } from 'vue-router'

/** 公开图库筛选条件集合 */
interface GalleryFilters {
  /** 搜索关键词 */
  q: string
  /** 选中的分类 slug */
  category: string
  /** 多选的模型 slug 列表（有序去重） */
  models: string[]
  /** 多选的标签 slug 列表（有序去重） */
  tags: string[]
  /** 排序方式：最新或热门 */
  sort: 'latest' | 'popular'
}

/** 解析路由查询中的逗号分隔或多值筛选项，执行去重、截断与排序 */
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

/** 公开图库筛选条件状态（与 URL 查询参数保持同步，多选模型/标签去重并排序） */
export function useGalleryFilters() {
  const filters = useState<{ queryKey: string; selection: GalleryFilters } | null>('gallery-filters', () => null)

  /** 获取当前生效筛选条件（优先返回未落 URL 的局部暂存态，否则按路由 query 解析） */
  function get(query?: LocationQuery): GalleryFilters {
    const initial = filtersFromQuery(query)
    return filters.value?.queryKey === JSON.stringify(initial) ? filters.value.selection : initial
  }

  /** 合并局部筛选变更并记录对应查询快照 */
  function update(patch: Partial<GalleryFilters>, query?: LocationQuery) {
    const next = { ...get(query), ...patch }
    filters.value = {
      queryKey: JSON.stringify(filtersFromQuery(query)),
      selection: { ...next, models: facetValues(next.models), tags: facetValues(next.tags) },
    }
  }

  /** 清空内存中的暂存筛选状态 */
  function reset() {
    filters.value = null
  }

  return { get, update, reset }
}

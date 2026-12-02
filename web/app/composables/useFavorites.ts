const storageKey = 'frameset:favorites'
const legacyKey = 'frame-set-favorites'
const validSlug = /^[a-z0-9-]{1,120}$/

export function useFavorites() {
  const slugs = useState<string[]>('favorite-slugs', () => [])
  const ready = useState('favorites-ready', () => false)

  function load() {
    if (ready.value) return
    try {
      const stored = localStorage.getItem(storageKey) ?? localStorage.getItem(legacyKey)
      const storedSlugs: unknown = JSON.parse(stored ?? '[]')
      if (Array.isArray(storedSlugs)) {
        slugs.value = [...new Set(storedSlugs.filter(
          (slug): slug is string => typeof slug === 'string' && validSlug.test(slug),
        ))]
      }
    } catch {
      // 收藏仍可在当前页面使用。
    }
    ready.value = true
  }

  function update(next: string[]) {
    load()
    slugs.value = next
    try {
      localStorage.setItem(storageKey, JSON.stringify(next))
    } catch {
      // 存储不可用时保留本次访问中的收藏。
    }
  }

  function toggle(slug: string) {
    load()
    update(slugs.value.includes(slug) ? slugs.value.filter(item => item !== slug) : [slug, ...slugs.value])
  }

  return { slugs, ready, load, toggle, clear: () => update([]) }
}

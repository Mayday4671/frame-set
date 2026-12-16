/**
 * 前台收藏同步 Composable。
 * 前台只展示账号收藏，登录后按每批 100 条合并旧版本地收藏并清理已入库的本地项。
 * 通过 `resyncNeeded` 排队标记避免并发切号/登录时丢弃同步请求造成属主锁死。
 */
const storageKey = 'frameset:favorites'
const legacyKey = 'frame-set-favorites'
const validSlug = /^[a-z0-9-]{1,120}$/

export function useFavorites() {
  const slugs = useState<string[]>('favorite-slugs', () => [])
  const guestSlugs = useState<string[]>('guest-favorite-slugs', () => [])
  const owner = useState<number | null>('favorite-owner', () => null)
  const ready = useState('favorites-ready', () => false)
  const busy = useState('favorites-busy', () => false)
  const resyncNeeded = useState('favorites-resync-needed', () => false)
  const problem = useState('favorites-problem', () => '')
  const { user, sessionKnown, check, mutate } = useUserAuth()
  const { canAccess, requireFavoriteAccess, favoriteError } = useFavoriteAccess()
  const { sync: syncReferences } = useReferenceFavorites()

  /** 从 localStorage 读取访客本地作品收藏（兼容历史 key 并校验 slug 格式） */
  function readGuest() {
    try {
      const stored = localStorage.getItem(storageKey) ?? localStorage.getItem(legacyKey)
      if (stored == null) return guestSlugs.value
      const storedSlugs: unknown = JSON.parse(stored)
      if (Array.isArray(storedSlugs)) {
        guestSlugs.value = [...new Set(storedSlugs.filter(
          (slug): slug is string => typeof slug === 'string' && validSlug.test(slug),
        ))]
      }
    } catch {
      // 浏览器本地存储不可用时，保留访客内存中的收藏列表。
    }
    return guestSlugs.value
  }

  /** 将访客本地作品收藏写回 localStorage */
  function writeGuest(next: string[]) {
    guestSlugs.value = next
    try {
      localStorage.setItem(storageKey, JSON.stringify(next))
    } catch {
      // 浏览器本地存储不可用时，保留访客内存中的收藏列表。
    }
  }

  /**
   * 同步当前会话与收藏列表：切换登录账号或退出时自动重置内存态并执行访客收藏合并。
   * 若同步进行中再次触发，会标记并在本轮结束后自动补跑一轮。
   */
  async function sync() {
    if (busy.value) {
      resyncNeeded.value = true
      return
    }
    busy.value = true
    ready.value = false
    problem.value = ''
    try {
      await check()
      const id = user.value?.id ?? null
      if (owner.value !== id) slugs.value = []
      owner.value = id
      if (id === null) {
        slugs.value = canAccess.value ? readGuest() : []
      } else {
        const local = readGuest()
        const endpoint = `/api/account/${id}/favorites`
        for (let offset = 0; offset < local.length; offset += 100) {
          await mutate(`${endpoint}/merge`, 'POST', { slugs: local.slice(offset, offset + 100) })
        }
        const saved = await $fetch<string[]>(endpoint, { retry: 0 })
        slugs.value = saved
        if (local.length) {
          const savedSlugs = new Set(saved)
          const merged = new Set(local.filter(slug => savedSlugs.has(slug)))
          writeGuest(readGuest().filter(slug => !merged.has(slug)))
        }
      }
      void syncReferences(false)
    } catch {
      if (owner.value !== (user.value?.id ?? null)) slugs.value = []
      if (user.value === null) slugs.value = canAccess.value ? readGuest() : []
      problem.value = '收藏暂时无法同步，请重试。'
    } finally {
      ready.value = sessionKnown.value
      busy.value = false
      if (resyncNeeded.value) {
        resyncNeeded.value = false
        void sync()
      }
    }
  }

  /**
   * 切换单件作品收藏状态，或不传 slug 时清空全部收藏。
   */
  async function update(slug?: string) {
    if (busy.value) return false
    if (!ready.value || (user.value?.id ?? null) !== owner.value) {
      await sync()
    }
    const id = user.value?.id ?? null
    if (!requireFavoriteAccess() || !ready.value || busy.value || id !== owner.value) return false
    const current = slugs.value
    const removing = slug === undefined || current.includes(slug)
    const next = slug === undefined ? [] : removing ? current.filter(item => item !== slug) : [slug, ...current]
    busy.value = true
    problem.value = ''
    try {
      if (id === null) {
        writeGuest(next)
      } else {
        const endpoint = `/api/account/${id}/favorites`
        await mutate(slug === undefined ? endpoint : `${endpoint}/${slug}`, removing ? 'DELETE' : 'PUT')
      }
      slugs.value = next
      return true
    } catch (error) {
      problem.value = await favoriteError(error, '收藏更新失败，请重试。')
      return false
    } finally {
      busy.value = false
      if (resyncNeeded.value) {
        resyncNeeded.value = false
        void sync()
      }
    }
  }

  const visibleSlugs = computed(() => canAccess.value && owner.value === (user.value?.id ?? null) ? slugs.value : [])
  return { slugs: visibleSlugs, ready, busy, problem, sync, toggle: (slug: string) => update(slug), clear: () => update() }
}

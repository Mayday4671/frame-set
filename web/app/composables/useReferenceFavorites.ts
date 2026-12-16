/** 管理参考图收藏，在本地存储与已登录账号间同步选图。 */
import type { ReferenceFavorite, ReferenceItem, ReferenceLibrary, SaveCharacterRecipeInput, SavedCharacterRecipe } from '~/types/reference'

const referenceStorageKey = 'frameset:reference-favorites'
const recipeStorageKey = 'frameset:character-recipes'
const validLibraries = new Set<ReferenceLibrary>(['pose', 'costume', 'portrait'])
const validStyleKeys = new Set(['realistic', 'cinematic', 'anime', 'render-3d', 'watercolor'])

/** 运行时类型守卫：校验值是否为合法的参考图库标识 */
function isValidLibrary(value: unknown): value is ReferenceLibrary {
  return typeof value === 'string' && validLibraries.has(value as ReferenceLibrary)
}

/** 将未知槽位 ID 规范化为正整数或 null */
function sanitizeSlotId(value: unknown): number | null {
  const id = Number(value)
  return Number.isInteger(id) && id >= 1 ? id : null
}

/** 清洗并截断可选字符串字段，空串返回 null */
function sanitizeOptionalText(value: unknown, maxLength: number): string | null {
  if (typeof value !== 'string') return null
  const trimmed = value.trim()
  return trimmed ? trimmed.slice(0, maxLength) : null
}

/**
 * 参考图库（人像 / 服装 / 姿势）与角色合成组合收藏 Composable。
 * 前台登录后合并旧版本地记录，后台合成台保留本地收藏能力。
 */
export function useReferenceFavorites() {
  const items = useState<ReferenceFavorite[]>('reference-favorite-items', () => [])
  const recipes = useState<SavedCharacterRecipe[]>('saved-character-recipes', () => [])
  const guestItems = useState<ReferenceFavorite[]>('guest-reference-favorite-items', () => [])
  const guestRecipes = useState<SavedCharacterRecipe[]>('guest-character-recipes', () => [])
  const owner = useState<number | null>('reference-favorite-owner', () => null)
  const ready = useState('reference-favorites-ready', () => false)
  const busy = useState('reference-favorites-busy', () => false)
  const resyncNeeded = useState('reference-favorites-resync-needed', () => false)
  const resyncCheckSession = useState('reference-favorites-resync-check', () => false)
  const problem = useState('reference-favorites-problem', () => '')
  const { user, sessionKnown, check, mutate } = useUserAuth()
  const { canAccess, requireFavoriteAccess, favoriteError } = useFavoriteAccess()

  /** 从 localStorage 读取并清洗访客本地收藏的参考素材列表（按 itemId 去重） */
  function readGuestItems(): ReferenceFavorite[] {
    if (!import.meta.client) return guestItems.value
    try {
      const raw = localStorage.getItem(referenceStorageKey)
      if (!raw) return guestItems.value
      const parsed: unknown = JSON.parse(raw)
      if (Array.isArray(parsed)) {
        const seen = new Set<number>()
        const next: ReferenceFavorite[] = []
        for (const entry of parsed) {
          if (!entry || typeof entry !== 'object') continue
          const candidate = entry as Record<string, unknown>
          const itemId = Number(candidate.itemId)
          if (!Number.isInteger(itemId) || itemId < 1 || !isValidLibrary(candidate.library) || seen.has(itemId)) continue
          seen.add(itemId)
          next.push({
            itemId,
            library: candidate.library,
            imageUrl: typeof candidate.imageUrl === 'string' && candidate.imageUrl.trim() ? candidate.imageUrl.trim() : null,
            savedAt: typeof candidate.savedAt === 'string' ? candidate.savedAt : undefined,
          })
        }
        guestItems.value = next
      }
    } catch {
      // 浏览器禁用存储时保留内存态。
    }
    return guestItems.value
  }

  /** 将访客本地参考素材收藏写回 localStorage */
  function writeGuestItems(next: ReferenceFavorite[]) {
    guestItems.value = next
    if (!import.meta.client) return
    try {
      localStorage.setItem(referenceStorageKey, JSON.stringify(next))
    } catch {
      // 忽略存储写入异常。
    }
  }

  /** 从 localStorage 读取并清洗访客本地保存的角色合成组合（剔除空名称、无效槽位与非法画风，防止合并触发 400） */
  function readGuestRecipes(): SavedCharacterRecipe[] {
    if (!import.meta.client) return guestRecipes.value
    try {
      const raw = localStorage.getItem(recipeStorageKey)
      if (!raw) return guestRecipes.value
      const parsed: unknown = JSON.parse(raw)
      if (Array.isArray(parsed)) {
        const next: SavedCharacterRecipe[] = []
        const seenIds = new Set<number>()
        for (const entry of parsed) {
          if (!entry || typeof entry !== 'object') continue
          const candidate = entry as Record<string, unknown>
          const id = sanitizeSlotId(candidate.id)
          const name = sanitizeOptionalText(candidate.name, 120)
          const portraitItemId = sanitizeSlotId(candidate.portraitItemId)
          const costumeItemId = sanitizeSlotId(candidate.costumeItemId)
          const poseItemId = sanitizeSlotId(candidate.poseItemId)
          if (!id || seenIds.has(id) || !name || (!portraitItemId && !costumeItemId && !poseItemId)) continue
          seenIds.add(id)
          const styleKey = typeof candidate.styleKey === 'string' && validStyleKeys.has(candidate.styleKey)
            ? candidate.styleKey
            : 'realistic'
          const now = new Date().toISOString()
          next.push({
            id,
            name,
            portraitItemId,
            portraitImageUrl: portraitItemId ? sanitizeOptionalText(candidate.portraitImageUrl, 2048) : null,
            costumeItemId,
            costumeImageUrl: costumeItemId ? sanitizeOptionalText(candidate.costumeImageUrl, 2048) : null,
            poseItemId,
            poseImageUrl: poseItemId ? sanitizeOptionalText(candidate.poseImageUrl, 2048) : null,
            styleKey,
            customPrompt: sanitizeOptionalText(candidate.customPrompt, 16000),
            createdAt: typeof candidate.createdAt === 'string' ? candidate.createdAt : now,
            updatedAt: typeof candidate.updatedAt === 'string' ? candidate.updatedAt : now,
          })
        }
        guestRecipes.value = next.slice(0, 100)
      }
    } catch {
      // 忽略读取异常。
    }
    return guestRecipes.value
  }

  /** 将访客本地角色合成组合写回 localStorage */
  function writeGuestRecipes(next: SavedCharacterRecipe[]) {
    guestRecipes.value = next
    if (!import.meta.client) return
    try {
      localStorage.setItem(recipeStorageKey, JSON.stringify(next))
    } catch {
      // 忽略写入异常。
    }
  }

  /** 若同步期间曾触发切号或登录刷新，释放锁后立即补跑最新同步 */
  function flushPendingResync() {
    if (!resyncNeeded.value) return
    const shouldCheck = resyncCheckSession.value
    resyncNeeded.value = false
    resyncCheckSession.value = false
    void sync(shouldCheck)
  }

  /** 同步后固定本次写入的属主，只有后台允许用 null 写本地，undefined 表示中止。 */
  async function getWriteOwner() {
    if (busy.value) return
    if (!ready.value || (user.value?.id ?? null) !== owner.value) {
      await sync(false)
    }
    if (!requireFavoriteAccess()) {
      problem.value = ''
      return
    }
    if (ready.value && !busy.value && (user.value?.id ?? null) === owner.value) return owner.value
  }

  /**
   * 登录后分批合并本地记录至云端并拉取最新账号数据，前台游客不读取本地收藏。
   * 若同步进行中再次触发，会记录并在本轮结束后自动补跑，避免切号后属主错位锁死。
   * @param checkSession 是否在同步前先刷新一次登录态（默认 true）
   */
  async function sync(checkSession = true) {
    if (busy.value) {
      resyncNeeded.value = true
      resyncCheckSession.value = resyncCheckSession.value || checkSession
      return
    }
    busy.value = true
    ready.value = false
    problem.value = ''
    try {
      if (checkSession) await check()
      const id = user.value?.id ?? null
      if (owner.value !== id) {
        items.value = []
        recipes.value = []
      }
      owner.value = id
      if (id === null) {
        items.value = canAccess.value ? readGuestItems() : []
        recipes.value = canAccess.value ? readGuestRecipes() : []
      } else {
        const localItems = readGuestItems()
        const localRecipes = readGuestRecipes()
        const refEndpoint = `/api/account/${id}/reference-favorites`
        for (let offset = 0; offset < localItems.length; offset += 100) {
          await mutate(`${refEndpoint}/merge`, 'POST', {
            items: localItems.slice(offset, offset + 100).map(item => ({
              itemId: item.itemId,
              imageUrl: item.imageUrl ?? null,
            })),
          })
        }
        const recipeEndpoint = `/api/account/${id}/recipes`
        for (let offset = 0; offset < localRecipes.length; offset += 50) {
          await mutate(`${recipeEndpoint}/merge`, 'POST', {
            recipes: localRecipes.slice(offset, offset + 50).map(recipe => ({
              name: recipe.name,
              portraitItemId: recipe.portraitItemId,
              portraitImageUrl: recipe.portraitImageUrl,
              costumeItemId: recipe.costumeItemId,
              costumeImageUrl: recipe.costumeImageUrl,
              poseItemId: recipe.poseItemId,
              poseImageUrl: recipe.poseImageUrl,
              styleKey: recipe.styleKey || 'realistic',
              customPrompt: recipe.customPrompt,
            })),
          })
        }
        const [savedItems, savedRecipes] = await Promise.all([
          $fetch<ReferenceFavorite[]>(refEndpoint, { retry: 0 }),
          $fetch<SavedCharacterRecipe[]>(recipeEndpoint, { retry: 0 }),
        ])
        items.value = savedItems
        recipes.value = savedRecipes
        if (localItems.length) {
          const savedIds = new Set(savedItems.map(item => item.itemId))
          writeGuestItems(readGuestItems().filter(item => !savedIds.has(item.itemId)))
        }
        if (localRecipes.length) {
          writeGuestRecipes([])
        }
      }
    } catch {
      if (owner.value !== (user.value?.id ?? null)) {
        items.value = []
        recipes.value = []
      }
      if (user.value === null) {
        items.value = canAccess.value ? readGuestItems() : []
        recipes.value = canAccess.value ? readGuestRecipes() : []
      }
      problem.value = '参考收藏暂时无法同步，请重试。'
    } finally {
      ready.value = sessionKnown.value
      busy.value = false
      flushPendingResync()
    }
  }

  const visible = computed(() => canAccess.value && owner.value === (user.value?.id ?? null))
  const visibleItems = computed(() => visible.value ? items.value : [])
  const visibleRecipes = computed(() => visible.value ? recipes.value : [])
  const itemMap = computed(() => new Map(visibleItems.value.map(item => [item.itemId, item])))

  /** 判断指定参考素材 ID 是否已被收藏 */
  function isFavorited(itemId: number) {
    return itemMap.value.has(itemId)
  }

  /** 获取指定参考素材在收藏时记录的具体视角图片 URL */
  function favoriteImageUrl(itemId: number) {
    return itemMap.value.get(itemId)?.imageUrl ?? null
  }

  /** 按图库类型筛选已收藏的参考素材列表 */
  function itemsByLibrary(library: ReferenceLibrary) {
    return visibleItems.value.filter(item => item.library === library)
  }

  /**
   * 收藏或取消收藏单条参考素材（支持记录当前预览的视角图 URL）。
   * @returns `'added'` 表示新增收藏，`'removed'` 表示取消收藏，`false` 表示未登录、当前忙或请求失败
   */
  async function toggleReference(item: Pick<ReferenceItem, 'id' | 'library'>, imageUrl?: string | null): Promise<'added' | 'removed' | false> {
    const id = await getWriteOwner()
    if (id === undefined) return false
    const current = id === null ? readGuestItems() : items.value
    const removing = current.some(entry => entry.itemId === item.id)
    const entry: ReferenceFavorite = {
      itemId: item.id,
      library: item.library,
      imageUrl: imageUrl ?? null,
      savedAt: new Date().toISOString(),
    }
    const next = removing
      ? current.filter(existing => existing.itemId !== item.id)
      : [entry, ...current.filter(existing => existing.itemId !== item.id)]
    busy.value = true
    problem.value = ''
    try {
      if (id === null) {
        writeGuestItems(next)
      } else {
        const endpoint = `/api/account/${id}/reference-favorites/${item.id}`
        if (removing) await mutate(endpoint, 'DELETE')
        else await mutate(endpoint, 'PUT', { imageUrl: entry.imageUrl })
      }
      items.value = next
      return removing ? 'removed' : 'added'
    } catch (error) {
      problem.value = await favoriteError(error, '参考收藏更新失败，请重试。')
      return false
    } finally {
      busy.value = false
      flushPendingResync()
    }
  }

  /** 清空指定参考图库（或不传参数清空全部）的参考素材收藏 */
  async function clearReferences(library?: ReferenceLibrary) {
    const id = await getWriteOwner()
    if (id === undefined) return false
    const current = id === null ? readGuestItems() : items.value
    const next = library ? current.filter(item => item.library !== library) : []
    busy.value = true
    problem.value = ''
    try {
      if (id === null) {
        writeGuestItems(next)
      } else {
        const query = library ? `?library=${encodeURIComponent(library)}` : ''
        await mutate(`/api/account/${id}/reference-favorites${query}`, 'DELETE')
      }
      items.value = next
      return true
    } catch (error) {
      problem.value = await favoriteError(error, '清空参考收藏失败，请重试。')
      return false
    } finally {
      busy.value = false
      flushPendingResync()
    }
  }

  /** 保存当前角色合成组合（至少需包含 1 个参考槽位，上限保留最近 100 条） */
  async function saveRecipe(input: SaveCharacterRecipeInput): Promise<SavedCharacterRecipe | null> {
    const id = await getWriteOwner()
    if (id === undefined) return null
    const name = input.name.trim().slice(0, 120)
    if (!name || (!input.portraitItemId && !input.costumeItemId && !input.poseItemId)) return null
    const payload = {
      name,
      portraitItemId: input.portraitItemId ?? null,
      portraitImageUrl: input.portraitItemId ? (input.portraitImageUrl ?? null) : null,
      costumeItemId: input.costumeItemId ?? null,
      costumeImageUrl: input.costumeItemId ? (input.costumeImageUrl ?? null) : null,
      poseItemId: input.poseItemId ?? null,
      poseImageUrl: input.poseItemId ? (input.poseImageUrl ?? null) : null,
      styleKey: input.styleKey || 'realistic',
      customPrompt: input.customPrompt?.trim() ? input.customPrompt.trim() : null,
    }
    busy.value = true
    problem.value = ''
    try {
      let created: SavedCharacterRecipe
      if (id === null) {
        const now = new Date().toISOString()
        const existing = readGuestRecipes()
        const nextId = Math.max(Date.now(), ...existing.map(entry => entry.id + 1))
        created = { id: nextId, ...payload, createdAt: now, updatedAt: now }
        const next = [created, ...existing].slice(0, 100)
        writeGuestRecipes(next)
        recipes.value = next
      } else {
        created = await mutate<SavedCharacterRecipe>(`/api/account/${id}/recipes`, 'POST', payload)
        recipes.value = [created, ...recipes.value.filter(entry => entry.id !== created.id)].slice(0, 100)
      }
      return created
    } catch (error) {
      problem.value = await favoriteError(error, '保存角色组合失败，请重试。')
      return null
    } finally {
      busy.value = false
      flushPendingResync()
    }
  }

  /** 删除单条已保存的角色合成组合 */
  async function deleteRecipe(recipeId: number) {
    const id = await getWriteOwner()
    if (id === undefined) return false
    const next = (id === null ? readGuestRecipes() : recipes.value).filter(entry => entry.id !== recipeId)
    busy.value = true
    problem.value = ''
    try {
      if (id === null) {
        writeGuestRecipes(next)
      } else {
        await mutate(`/api/account/${id}/recipes/${recipeId}`, 'DELETE')
      }
      recipes.value = next
      return true
    } catch (error) {
      problem.value = await favoriteError(error, '删除角色组合失败，请重试。')
      return false
    } finally {
      busy.value = false
      flushPendingResync()
    }
  }

  /** 清空全部已保存的角色合成组合 */
  async function clearRecipes() {
    const id = await getWriteOwner()
    if (id === undefined) return false
    busy.value = true
    problem.value = ''
    try {
      if (id === null) {
        writeGuestRecipes([])
      } else {
        await mutate(`/api/account/${id}/recipes`, 'DELETE')
      }
      recipes.value = []
      return true
    } catch (error) {
      problem.value = await favoriteError(error, '清空角色组合失败，请重试。')
      return false
    } finally {
      busy.value = false
      flushPendingResync()
    }
  }

  return {
    items: visibleItems,
    recipes: visibleRecipes,
    requireFavoriteAccess,
    ready,
    busy,
    problem,
    sync,
    isFavorited,
    favoriteImageUrl,
    itemsByLibrary,
    toggleReference,
    clearReferences,
    saveRecipe,
    deleteRecipe,
    clearRecipes,
  }
}

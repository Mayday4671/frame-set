import type { ReferenceFavorite, ReferenceItem, ReferenceLibrary, SaveCharacterRecipeInput, SavedCharacterRecipe } from '~/types/reference'

const referenceStorageKey = 'frameset:reference-favorites'
const recipeStorageKey = 'frameset:character-recipes'
const validLibraries = new Set<ReferenceLibrary>(['pose', 'costume', 'portrait'])

function isValidLibrary(value: unknown): value is ReferenceLibrary {
  return typeof value === 'string' && validLibraries.has(value as ReferenceLibrary)
}

/**
 * 参考图库（人像 / 服装 / 姿势）与角色合成组合收藏 Composable。
 * 未登录时读写 localStorage，登录后自动把访客本地收藏合并入账号并跨设备云端同步。
 */
export function useReferenceFavorites() {
  const items = useState<ReferenceFavorite[]>('reference-favorite-items', () => [])
  const recipes = useState<SavedCharacterRecipe[]>('saved-character-recipes', () => [])
  const guestItems = useState<ReferenceFavorite[]>('guest-reference-favorite-items', () => [])
  const guestRecipes = useState<SavedCharacterRecipe[]>('guest-character-recipes', () => [])
  const owner = useState<number | null>('reference-favorite-owner', () => null)
  const ready = useState('reference-favorites-ready', () => false)
  const busy = useState('reference-favorites-busy', () => false)
  const problem = useState('reference-favorites-problem', () => '')
  const { user, sessionKnown, check, mutate } = useUserAuth()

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

  function writeGuestItems(next: ReferenceFavorite[]) {
    guestItems.value = next
    if (!import.meta.client) return
    try {
      localStorage.setItem(referenceStorageKey, JSON.stringify(next))
    } catch {
      // 忽略存储写入异常。
    }
  }

  function readGuestRecipes(): SavedCharacterRecipe[] {
    if (!import.meta.client) return guestRecipes.value
    try {
      const raw = localStorage.getItem(recipeStorageKey)
      if (!raw) return guestRecipes.value
      const parsed: unknown = JSON.parse(raw)
      if (Array.isArray(parsed)) {
        guestRecipes.value = parsed.filter((entry): entry is SavedCharacterRecipe =>
          Boolean(entry && typeof entry === 'object'
            && typeof (entry as SavedCharacterRecipe).id === 'number'
            && typeof (entry as SavedCharacterRecipe).name === 'string'
            && ((entry as SavedCharacterRecipe).portraitItemId
              || (entry as SavedCharacterRecipe).costumeItemId
              || (entry as SavedCharacterRecipe).poseItemId)))
      }
    } catch {
      // 忽略读取异常。
    }
    return guestRecipes.value
  }

  function writeGuestRecipes(next: SavedCharacterRecipe[]) {
    guestRecipes.value = next
    if (!import.meta.client) return
    try {
      localStorage.setItem(recipeStorageKey, JSON.stringify(next))
    } catch {
      // 忽略写入异常。
    }
  }

  async function sync(checkSession = true) {
    if (busy.value) return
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
      const localItems = readGuestItems()
      const localRecipes = readGuestRecipes()
      if (id === null) {
        items.value = localItems
        recipes.value = localRecipes
      } else {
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
        items.value = readGuestItems()
        recipes.value = readGuestRecipes()
      }
      problem.value = '参考收藏暂时无法同步，请重试。'
    } finally {
      ready.value = sessionKnown.value
      busy.value = false
    }
  }

  const itemMap = computed(() => new Map(items.value.map(item => [item.itemId, item])))

  function isFavorited(itemId: number) {
    return itemMap.value.has(itemId)
  }

  function favoriteImageUrl(itemId: number) {
    return itemMap.value.get(itemId)?.imageUrl ?? null
  }

  function itemsByLibrary(library: ReferenceLibrary) {
    return items.value.filter(item => item.library === library)
  }

  async function toggleReference(item: Pick<ReferenceItem, 'id' | 'library'>, imageUrl?: string | null): Promise<'added' | 'removed' | false> {
    if (!ready.value || busy.value) return false
    const id = user.value?.id ?? null
    if (id !== owner.value) return false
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
      const status = (error as { status?: number }).status
      problem.value = status === 401 || status === 403 ? '登录状态已变化，请刷新后重试。' : '参考收藏更新失败，请重试。'
      return false
    } finally {
      busy.value = false
    }
  }

  async function clearReferences(library?: ReferenceLibrary) {
    if (!ready.value || busy.value) return false
    const id = user.value?.id ?? null
    if (id !== owner.value) return false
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
    } catch {
      problem.value = '清空参考收藏失败，请重试。'
      return false
    } finally {
      busy.value = false
    }
  }

  async function saveRecipe(input: SaveCharacterRecipeInput): Promise<SavedCharacterRecipe | null> {
    if (!ready.value || busy.value) return null
    const id = user.value?.id ?? null
    if (id !== owner.value) return null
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
        created = { id: Date.now(), ...payload, createdAt: now, updatedAt: now }
        const next = [created, ...readGuestRecipes()].slice(0, 100)
        writeGuestRecipes(next)
        recipes.value = next
      } else {
        created = await mutate<SavedCharacterRecipe>(`/api/account/${id}/recipes`, 'POST', payload)
        recipes.value = [created, ...recipes.value.filter(entry => entry.id !== created.id)].slice(0, 100)
      }
      return created
    } catch (error) {
      const status = (error as { status?: number }).status
      problem.value = status === 401 || status === 403 ? '登录状态已变化，请刷新后重试。' : '保存角色组合失败，请重试。'
      return null
    } finally {
      busy.value = false
    }
  }

  async function deleteRecipe(recipeId: number) {
    if (!ready.value || busy.value) return false
    const id = user.value?.id ?? null
    if (id !== owner.value) return false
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
    } catch {
      problem.value = '删除角色组合失败，请重试。'
      return false
    } finally {
      busy.value = false
    }
  }

  async function clearRecipes() {
    if (!ready.value || busy.value) return false
    const id = user.value?.id ?? null
    if (id !== owner.value) return false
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
    } catch {
      problem.value = '清空角色组合失败，请重试。'
      return false
    } finally {
      busy.value = false
    }
  }

  return {
    items,
    recipes,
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

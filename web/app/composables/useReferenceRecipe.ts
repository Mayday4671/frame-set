import type { ReferenceItem, ReferenceLibrary, SavedCharacterRecipe } from '~/types/reference'
import type { CharacterStyle } from '~/utils/characterPrompt'
import type { LocalReferenceUpload } from '~/utils/localReferenceImage'

interface Selection {
  id: number
  imageUrl: string
  sensitive: boolean
  local?: LocalReferenceUpload
}
type Recipe = Partial<Record<ReferenceLibrary, Selection>>

/**
 * 三大参考图库“角色配方”与安全模式状态管理。
 * 切换为安全模式时会自动剔除配方槽位中已选的敏感素材，并忽略竞态返回的旧随机结果。
 */
export function useReferenceRecipe() {
  const safe = useCookie<boolean>('frameset-reference-safe', { default: () => true, sameSite: 'lax', maxAge: 31_536_000 })
  const slots = useState<Recipe>('reference-recipe', () => ({}))
  const baseImage = useState<LocalReferenceUpload | null>('reference-recipe-base-image', () => null)
  const itemCache = useState<Record<number, ReferenceItem>>('reference-recipe-cache', () => ({}))
  const randomizing = useState('reference-recipe-randomizing', () => false)
  const pendingCustomPrompt = useState<string | null>('reference-recipe-pending-prompt', () => null)

  /** 缓存完整参考素材对象，供合成台同步读取避免切换槽位时回退空态闪烁 */
  function remember(item: ReferenceItem) {
    if (itemCache.value[item.id] !== item) {
      itemCache.value = { ...itemCache.value, [item.id]: item }
    }
  }

  /** 将指定参考素材及当前选中视角图放入对应图库槽位（安全模式下忽略敏感素材） */
  function add(item: ReferenceItem, imageUrl: string) {
    if (safe.value && item.sensitive) return
    remember(item)
    slots.value = { ...slots.value, [item.library]: { id: item.id, imageUrl, sensitive: item.sensitive } }
  }

  /** 将本地上传图片放入指定槽位（人像 / 服装 / 姿势），仅驻留浏览器内存不上传站点服务器 */
  function setLocalSlot(library: ReferenceLibrary, upload: LocalReferenceUpload) {
    slots.value = {
      ...slots.value,
      [library]: { id: -Date.now(), imageUrl: upload.dataUrl, sensitive: false, local: upload },
    }
  }

  /** 设置或清除用户自传的主图 / 底图（用于保留原图主体与场景，按槽位做局部替换） */
  function setBaseImage(upload: LocalReferenceUpload | null) {
    baseImage.value = upload
  }

  /** 从当前角色配方中移除指定图库的槽位 */
  function remove(library: ReferenceLibrary) {
    const next = { ...slots.value }
    delete next[library]
    slots.value = next
  }

  /** 清空当前角色配方的全部槽位与主图 */
  function clear() {
    slots.value = {}
    baseImage.value = null
  }

  /** 将已收藏的角色组合一键应用到当前合成台（同步恢复画风预设与自定义提示词） */
  function applySavedRecipe(recipe: SavedCharacterRecipe) {
    const next: Recipe = {}
    if (recipe.portraitItemId) next.portrait = { id: recipe.portraitItemId, imageUrl: recipe.portraitImageUrl ?? '', sensitive: false }
    if (recipe.costumeItemId) next.costume = { id: recipe.costumeItemId, imageUrl: recipe.costumeImageUrl ?? '', sensitive: false }
    if (recipe.poseItemId) next.pose = { id: recipe.poseItemId, imageUrl: recipe.poseImageUrl ?? '', sensitive: false }
    slots.value = next
    const validStyle = characterStylePresets.find(preset => preset.value === recipe.styleKey)
    if (validStyle) {
      useState<CharacterStyle['value']>('reference-studio-style', () => characterStylePresets[0].value).value = validStyle.value
    }
    pendingCustomPrompt.value = recipe.customPrompt?.trim() || null
  }

  /** 切换安全模式开关；切回安全模式时自动清理槽位中的敏感素材 */
  function setSafe(value: boolean) {
    safe.value = value
    if (value) {
      for (const library of referenceLibraries) {
        if (slots.value[library.key]?.sensitive) remove(library.key)
      }
    }
  }

  /**
   * 为指定图库（或全部三大图库）随机抽取公开素材并填入配方槽位。
   * 若抽取期间用户切换了安全模式则丢弃过期结果。
   */
  async function randomize(library?: ReferenceLibrary) {
    if (randomizing.value) return 0
    randomizing.value = true
    const initialSafety = safe.value
    const choices = library ? [library] : referenceLibraries.map(item => item.key)
    try {
      const responses = await Promise.allSettled(choices.map(key => $fetch<ReferenceItem>('/api/v1/references/random', {
        query: { library: key, safe: initialSafety },
      })))
      if (safe.value !== initialSafety) return 0
      let count = 0
      const nextSlots: Recipe = { ...slots.value }
      const nextCache: Record<number, ReferenceItem> = { ...itemCache.value }
      for (const response of responses) {
        if (response.status === 'fulfilled') {
          const item = response.value
          const cover = item.images[0]
          if (!cover || (safe.value && item.sensitive)) continue
          nextCache[item.id] = item
          nextSlots[item.library] = { id: item.id, imageUrl: cover.url, sensitive: item.sensitive }
          count++
        }
      }
      if (count > 0) {
        itemCache.value = nextCache
        slots.value = nextSlots
      }
      return count
    } finally {
      randomizing.value = false
    }
  }

  return {
    safe, slots, baseImage, itemCache, remember, pendingCustomPrompt,
    setSafe, add, setLocalSlot, setBaseImage, remove, clear, applySavedRecipe, randomizing, randomize,
  }
}

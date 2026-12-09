import type { ReferenceItem, ReferenceLibrary, SavedCharacterRecipe } from '~/types/reference'
import type { CharacterStyle } from '~/utils/characterPrompt'

interface Selection { id: number; imageUrl: string; sensitive: boolean }
type Recipe = Partial<Record<ReferenceLibrary, Selection>>

/**
 * 三大参考图库“角色配方”与安全模式状态管理。
 * 切换为安全模式时会自动剔除配方槽位中已选的敏感素材，并忽略竞态返回的旧随机结果。
 */
export function useReferenceRecipe() {
  const safe = useCookie<boolean>('frameset-reference-safe', { default: () => true, sameSite: 'lax', maxAge: 31_536_000 })
  const slots = useState<Recipe>('reference-recipe', () => ({}))
  const randomizing = useState('reference-recipe-randomizing', () => false)
  const pendingCustomPrompt = useState<string | null>('reference-recipe-pending-prompt', () => null)

  /** 将指定参考素材及当前选中视角图放入对应图库槽位（安全模式下忽略敏感素材） */
  function add(item: ReferenceItem, imageUrl: string) {
    if (safe.value && item.sensitive) return
    slots.value = { ...slots.value, [item.library]: { id: item.id, imageUrl, sensitive: item.sensitive } }
  }

  /** 从当前角色配方中移除指定图库的槽位 */
  function remove(library: ReferenceLibrary) {
    const next = { ...slots.value }
    delete next[library]
    slots.value = next
  }

  /** 清空当前角色配方的全部槽位 */
  function clear() {
    slots.value = {}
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
      for (const response of responses) {
        if (response.status === 'fulfilled' && response.value.images[0]) {
          add(response.value, response.value.images[0].url)
          count++
        }
      }
      return count
    } finally {
      randomizing.value = false
    }
  }

  return { safe, slots, pendingCustomPrompt, setSafe, add, remove, clear, applySavedRecipe, randomizing, randomize }
}

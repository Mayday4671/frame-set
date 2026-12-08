import type { ReferenceItem, ReferenceLibrary } from '~/types/reference'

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

  function add(item: ReferenceItem, imageUrl: string) {
    if (safe.value && item.sensitive) return
    slots.value = { ...slots.value, [item.library]: { id: item.id, imageUrl, sensitive: item.sensitive } }
  }

  function remove(library: ReferenceLibrary) {
    const next = { ...slots.value }
    delete next[library]
    slots.value = next
  }

  function setSafe(value: boolean) {
    safe.value = value
    if (value) {
      for (const library of referenceLibraries) {
        if (slots.value[library.key]?.sensitive) remove(library.key)
      }
    }
  }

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

  return { safe, slots, setSafe, add, remove, randomizing, randomize }
}

/** 前台收藏统一要求登录，后台合成台沿用独立的管理员鉴权。 */
export function useFavoriteAccess() {
  const route = useRoute()
  const { user, check } = useUserAuth()
  const { show } = useAccountDialog()
  const canAccess = computed(() => Boolean(user.value) || route.meta.layout === 'admin')

  function requireFavoriteAccess() {
    if (canAccess.value) return true
    show()
    return false
  }

  /** 会话过期和权限不足都可能返回 403，复核会话后再决定是否弹出登录。 */
  async function favoriteError(error: unknown, fallback: string) {
    const status = (error as { status?: number })?.status
    if (status !== 401 && status !== 403) return fallback
    try {
      await check()
    } catch {
      return '暂时无法确认登录状态，请重试。'
    }
    return requireFavoriteAccess() ? '登录状态已变化，请刷新收藏后重试。' : ''
  }

  return { canAccess, requireFavoriteAccess, favoriteError }
}

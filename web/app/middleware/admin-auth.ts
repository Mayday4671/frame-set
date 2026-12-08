/**
 * 管理后台全局路由鉴权中间件。
 * SSR 阶段优先结合 adminSession 中间件的续期结果决定是否跳转登录或展示 503；
 * 客户端已有身份时先放行渲染并在后台静默复核，避免切换菜单出现闪烁。
 */
export default defineNuxtRouteMiddleware(async () => {
  // Nuxt 在服务端渲染错误页时会再次执行页面中间件，此处直接放行避免死循环。
  if (import.meta.server && useError().value) return
  const renewal = import.meta.server ? useRequestEvent()?.context.adminRenewal : undefined
  if (renewal === 'rejected') return navigateTo('/admin/login', { replace: true })

  const { identity, check } = useAdminAuth()
  if (import.meta.client && identity.value) {
    const router = useRouter()
    void check(true).catch((error) => {
      const path = router.currentRoute.value.path
      if (adminRequestStatus(error) === 401 && path.startsWith('/admin') && path !== '/admin/login') {
        void router.replace('/admin/login')
      }
    })
    return
  }
  try {
    if (renewal !== 'unavailable') {
      await check()
      return
    }
  } catch (error) {
    if (adminRequestStatus(error) === 401) {
      return navigateTo('/admin/login', { replace: true })
    }
  }
  return abortNavigation(createError({ statusCode: 503, statusMessage: 'Admin sign-in unavailable', fatal: true }))
})

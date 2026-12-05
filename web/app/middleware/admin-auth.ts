export default defineNuxtRouteMiddleware(async () => {
  // Nuxt runs page middleware again while rendering the error page on the server.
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

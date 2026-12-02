export default defineNuxtRouteMiddleware(async () => {
  try {
    await useAdminAuth().check()
  } catch (error) {
    if (adminRequestStatus(error) === 401) {
      return navigateTo('/admin/login', { replace: true })
    }
    return abortNavigation(createError({ statusCode: 503, statusMessage: 'Admin sign-in unavailable', fatal: true }))
  }
})

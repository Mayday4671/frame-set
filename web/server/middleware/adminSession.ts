import { renewAdminCookies } from '../utils/adminSessionRenewal'

export default defineEventHandler(async (event) => {
  if (event.method !== 'GET' && event.method !== 'HEAD') return
  const pathname = getRequestURL(event).pathname.replace(/\/+$/, '')
  if (!(pathname === '/admin' || pathname.startsWith('/admin/')) || pathname === '/admin/login') return
  setResponseHeader(event, 'cache-control', 'no-store')
  try {
    await renewAdminCookies(event, useRuntimeConfig(event).catalogApiBase)
  } catch (error) {
    if (!isError(error) || error.statusCode !== 503) throw error
    event.context.adminRenewal = 'unavailable'
  }
})

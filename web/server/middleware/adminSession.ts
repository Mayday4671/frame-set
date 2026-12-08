import { renewAdminCookies } from '../utils/adminSessionRenewal'

/**
 * 后台页面 SSR 前置中间件。
 * 在渲染 /admin/** 页面前优先刷新临期 Access Token Cookie，并将续期失败状态挂入 event.context 供路由守卫感知。
 */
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

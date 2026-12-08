import { preserveAdminRenewalCookies, renewAdminCookies } from '../../utils/adminSessionRenewal'

/** 显式认证端点自身负责 Cookie 签发/销毁，不走前置自动续期 */
const explicitAuthEndpoints = new Set(['csrf', 'login', 'refresh', 'logout'].map(action => `/api/admin/auth/${action}`))

/**
 * 管理后台接口同源代理（/api/admin/**）。
 * 在转发请求体前预先触发 Access Token 静默续期，确保大文件导入等写请求只需提交一次。
 */
export default defineEventHandler(async (event) => {
  const { pathname, search } = getRequestURL(event)
  const { catalogApiBase } = useRuntimeConfig(event)
  const upstream = new URL(catalogApiBase)
  upstream.pathname = pathname
  upstream.search = search
  setResponseHeader(event, 'cache-control', 'no-store')
  // 在转发请求体之前完成续期，避免流式上传或写操作因 401 重放失败。
  const issued = explicitAuthEndpoints.has(pathname.replace(/\/+$/, '')) ? [] : await renewAdminCookies(event, catalogApiBase)
  return proxyRequest(event, upstream.toString(), {
    fetchOptions: { redirect: 'manual' },
    onResponse: (event, response) => {
      setResponseHeader(event, 'cache-control', 'no-store')
      preserveAdminRenewalCookies(event, response, issued)
    },
  })
})

/** 转发后台接口请求，区分显式认证与自动续期并同步认证响应头。 */
import { preserveAdminRenewalCookies, renewAdminCookies } from '../../utils/adminSessionRenewal'
import { prepareTrustedProxyHeaders, resolveUpstreamUrl } from '../../utils/upstreamProxy'

/** 显式认证端点自身负责 Cookie 签发/销毁，不走前置自动续期 */
const explicitAuthEndpoints = new Set(['csrf', 'login', 'refresh', 'logout'].map(action => `/api/admin/auth/${action}`))

/**
 * 管理后台接口同源代理（/api/admin/**）。
 * 阻断路径穿越、覆写可信客户端 IP，并在转发请求体前预先触发 Access Token 静默续期。
 */
export default defineEventHandler(async (event) => {
  const { url, pathname } = resolveUpstreamUrl(event, '/api/admin')
  const headers = prepareTrustedProxyHeaders(event)
  const { catalogApiBase } = useRuntimeConfig(event)
  setResponseHeader(event, 'cache-control', 'no-store')
  // 在转发请求体之前完成续期，避免流式上传或写操作因 401 重放失败。
  const issued = explicitAuthEndpoints.has(pathname.replace(/\/+$/, '')) ? [] : await renewAdminCookies(event, catalogApiBase)
  return proxyRequest(event, url, {
    headers,
    fetchOptions: { redirect: 'manual' },
    onResponse: (event, response) => {
      setResponseHeader(event, 'cache-control', 'no-store')
      preserveAdminRenewalCookies(event, response, issued)
    },
  })
})

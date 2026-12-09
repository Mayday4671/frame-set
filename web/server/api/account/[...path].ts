import { prepareTrustedProxyHeaders, resolveUpstreamUrl } from '../../utils/upstreamProxy'

/**
 * 前台账号接口同源代理（/api/account/**）。
 * 阻断路径穿越、覆写可信客户端 IP，并禁用自动跟随重定向（由浏览器直接处理 Google OAuth2 302 跳转）。
 */
export default defineEventHandler((event) => {
  const { url } = resolveUpstreamUrl(event, '/api/account')
  const headers = prepareTrustedProxyHeaders(event)
  setResponseHeader(event, 'cache-control', 'no-store')
  return proxyRequest(event, url, {
    headers,
    fetchOptions: { redirect: 'manual' },
  })
})

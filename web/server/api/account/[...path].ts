import { prepareTrustedProxyHeaders, resolveUpstreamUrl } from '../../utils/upstreamProxy'

/**
 * 前台账号接口同源代理（/api/account/**）。
 * 阻断路径穿越、覆写可信客户端 IP、禁用自动跟随重定向，并在 onResponse 中强制 no-store（头像读取除外）。
 */
export default defineEventHandler((event) => {
  const { url, pathname } = resolveUpstreamUrl(event, '/api/account')
  const headers = prepareTrustedProxyHeaders(event)
  const isAvatarGet = event.method === 'GET' && /\/avatar$/.test(pathname)
  if (!isAvatarGet) setResponseHeader(event, 'cache-control', 'no-store')
  return proxyRequest(event, url, {
    headers,
    fetchOptions: { redirect: 'manual' },
    onResponse: (event) => {
      if (!isAvatarGet) setResponseHeader(event, 'cache-control', 'no-store')
    },
  })
})

import { prepareTrustedProxyHeaders, resolveUpstreamUrl } from '../../utils/upstreamProxy'

/**
 * 公开图库、纯提示词与参考图库只读接口代理（GET /api/v1/**）。
 */
export default defineEventHandler((event) => {
  const { url } = resolveUpstreamUrl(event, '/api/v1')
  const headers = prepareTrustedProxyHeaders(event)
  return proxyRequest(event, url, {
    headers,
    fetchOptions: { redirect: 'manual' },
  })
})

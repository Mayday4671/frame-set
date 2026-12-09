import { prepareTrustedProxyHeaders } from '../../utils/upstreamProxy'

/**
 * 前台问题反馈提交代理（POST /api/v1/feedback）。
 */
export default defineEventHandler((event) => {
  const headers = prepareTrustedProxyHeaders(event)
  const config = useRuntimeConfig(event)
  const upstream = new URL('/api/v1/feedback', config.catalogApiBase)
  return proxyRequest(event, upstream.toString(), {
    headers,
    fetchOptions: { redirect: 'manual' },
  })
})

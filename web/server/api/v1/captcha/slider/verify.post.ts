import { prepareTrustedProxyHeaders } from '../../../../utils/upstreamProxy'

/**
 * 滑块人机验证校验代理（POST /api/v1/captcha/slider/verify）。
 * 覆写可信客户端 IP 并在 onResponse 中强制 no-store 避免缓存一次性校验凭证。
 */
export default defineEventHandler((event) => {
  const headers = prepareTrustedProxyHeaders(event)
  const config = useRuntimeConfig(event)
  const upstream = new URL('/api/v1/captcha/slider/verify', config.catalogApiBase)
  setResponseHeader(event, 'cache-control', 'no-store')
  return proxyRequest(event, upstream.toString(), {
    headers,
    fetchOptions: { redirect: 'manual' },
    onResponse: (event) => {
      setResponseHeader(event, 'cache-control', 'no-store')
    },
  })
})

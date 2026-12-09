/**
 * 滑块人机验证校验代理（POST /api/v1/captcha/slider/verify）。
 * 强制 no-store 避免缓存一次性校验凭证。
 */
export default defineEventHandler((event) => {
  const config = useRuntimeConfig(event)
  const upstream = new URL('/api/v1/captcha/slider/verify', config.catalogApiBase)
  setResponseHeader(event, 'cache-control', 'no-store')
  return proxyRequest(event, upstream.toString(), { fetchOptions: { redirect: 'manual' } })
})

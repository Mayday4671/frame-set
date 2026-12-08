/**
 * 前台账号接口同源代理（/api/account/**）。
 * 禁用自动跟随重定向（由浏览器直接处理 Google OAuth2 302 跳转），并强制 no-store 避免缓存会话态。
 */
export default defineEventHandler((event) => {
  const { pathname, search } = getRequestURL(event)
  const { catalogApiBase } = useRuntimeConfig(event)
  const upstream = new URL(catalogApiBase)
  upstream.pathname = pathname
  upstream.search = search
  setResponseHeader(event, 'cache-control', 'no-store')
  return proxyRequest(event, upstream.toString(), { fetchOptions: { redirect: 'manual' } })
})

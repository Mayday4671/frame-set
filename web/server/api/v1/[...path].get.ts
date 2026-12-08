/**
 * 公开图库、纯提示词与参考图库只读接口代理（GET /api/v1/**）。
 */
export default defineEventHandler((event) => {
  const { pathname, search } = getRequestURL(event)
  const { catalogApiBase } = useRuntimeConfig(event)
  const upstream = new URL(catalogApiBase)
  upstream.pathname = pathname
  upstream.search = search
  return proxyRequest(event, upstream.toString(), { fetchOptions: { redirect: 'manual' } })
})

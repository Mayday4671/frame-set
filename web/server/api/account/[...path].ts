export default defineEventHandler((event) => {
  const { pathname, search } = getRequestURL(event)
  const { catalogApiBase } = useRuntimeConfig(event)
  const upstream = new URL(catalogApiBase)
  upstream.pathname = pathname
  upstream.search = search
  setResponseHeader(event, 'cache-control', 'no-store')
  return proxyRequest(event, upstream.toString(), { fetchOptions: { redirect: 'manual' } })
})

export default defineEventHandler((event) => {
  const config = useRuntimeConfig(event)
  const upstream = new URL('/api/v1/feedback', config.catalogApiBase)
  return proxyRequest(event, upstream.toString())
})

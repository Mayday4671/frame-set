import { prepareTrustedProxyHeaders } from '../../../utils/upstreamProxy'

/**
 * AI 角色合成台提示词智能优化代理（POST /api/v1/studio/optimize-prompt）。
 * 转发至 Spring Boot 后端读取管理员后台配置的 AI 厂家、模型与密钥完成优化，
 * 透传可信客户端 IP 供限流使用，并强制禁止缓存。
 */
export default defineEventHandler((event) => {
  const headers = prepareTrustedProxyHeaders(event)
  const config = useRuntimeConfig(event)
  const upstream = new URL('/api/v1/studio/optimize-prompt', config.catalogApiBase)
  setResponseHeader(event, 'cache-control', 'no-store')
  return proxyRequest(event, upstream.toString(), {
    headers,
    fetchOptions: { redirect: 'manual' },
    onResponse: (resEvent) => {
      setResponseHeader(resEvent, 'cache-control', 'no-store')
    },
  })
})

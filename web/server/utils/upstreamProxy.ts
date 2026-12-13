/** 规范代理路径与来源地址，避免越过允许的上游路径前缀。 */
import type { H3Event } from 'h3'

const IP_TOKEN = /^[0-9a-fA-F:.]{2,45}$/

/** 清洗 IP 字符串（去除 IPv4-mapped IPv6 前缀 `::ffff:` 并校验基本格式） */
function normalizeIp(raw: string | undefined | null): string {
  if (!raw) return ''
  const trimmed = raw.trim().replace(/^::ffff:/i, '')
  return IP_TOKEN.test(trimmed) ? trimmed : ''
}

/**
 * 解析可信客户端 IP：
 * - 默认 `trustedProxyHops = 0`（无受信任前置反代）：直接取 TCP 连接对端 `socket.remoteAddress`，完全忽略客户端伪造的 `X-Forwarded-For`；
 * - 配置 `NUXT_TRUSTED_PROXY_HOPS >= 1`（例如经本机 Nginx 转发）：从 `X-Forwarded-For` 右侧跳过受信任反代跳数取真实客户端 IP。
 */
export function resolveClientIp(event: H3Event): string {
  const hops = Math.max(0, Number(useRuntimeConfig(event).trustedProxyHops) || 0)
  if (hops > 0) {
    const xff = getRequestHeader(event, 'x-forwarded-for')
    if (xff) {
      const parts = xff.split(',').map(normalizeIp).filter(Boolean)
      if (parts.length) {
        const index = Math.max(0, parts.length - hops)
        const picked = parts[index]
        if (picked) return picked
      }
    }
  }
  return normalizeIp(event.node.req.socket?.remoteAddress) || 'unknown'
}

/**
 * 安全构造后端代理上游 URL，彻底阻断 `[...path]` 通配路由上的 `..` 路径穿越与前缀逃逸。
 */
export function resolveUpstreamUrl(event: H3Event, expectedPrefix: string): { url: string; pathname: string } {
  const rawUrl = event.node.req.url ?? event.path ?? ''
  const rawPath = rawUrl.split(/[?#]/, 1)[0] ?? ''
  if (/(?:^|\/)\.\.(?:\/|$)|%2e|\\|;|\0|%00/i.test(rawPath)) {
    throw createError({ statusCode: 400, statusMessage: 'Invalid request path' })
  }
  const { pathname, search } = getRequestURL(event)
  if (pathname !== expectedPrefix && !pathname.startsWith(`${expectedPrefix}/`)) {
    throw createError({ statusCode: 400, statusMessage: 'Request path escapes allowed prefix' })
  }
  const { catalogApiBase } = useRuntimeConfig(event)
  const upstream = new URL(catalogApiBase)
  upstream.pathname = pathname
  upstream.search = search
  return { url: upstream.toString(), pathname }
}

/**
 * 剥离客户端可伪造的转发头并覆写为唯一可信 `x-forwarded-for`，确保下游 Spring Boot 限流器获得真实客户端 IP。
 */
export function prepareTrustedProxyHeaders(event: H3Event): Record<string, string> {
  const clientIp = resolveClientIp(event)
  const reqHeaders = event.node.req.headers
  delete reqHeaders.forwarded
  delete reqHeaders['x-forwarded-host']
  delete reqHeaders['x-forwarded-proto']
  delete reqHeaders['x-forwarded-for']
  return { 'x-forwarded-for': clientIp }
}

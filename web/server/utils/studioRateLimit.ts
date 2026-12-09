import type { H3Event } from 'h3'

interface Bucket {
  windowStart: number
  count: number
}

const WINDOW_MS = 60_000
const MAX_BUCKETS = 4000
const buckets = new Map<string, Bucket>()

/**
 * Nuxt 服务端代理轻量化按 IP 限流器（用于保护匿名 AI 生图代理与参考图中转接口）。
 */
export function enforceStudioRateLimit(event: H3Event, scope: string, maxPerMinute: number) {
  const ip = getRequestIP(event, { xForwardedFor: true }) || 'unknown'
  const now = Date.now()
  if (buckets.size >= MAX_BUCKETS) {
    for (const [key, bucket] of buckets) {
      if (now - bucket.windowStart >= WINDOW_MS) buckets.delete(key)
    }
    if (buckets.size >= MAX_BUCKETS) buckets.clear()
  }
  const key = `${scope}:${ip}`
  const existing = buckets.get(key)
  if (!existing || now - existing.windowStart >= WINDOW_MS) {
    buckets.set(key, { windowStart: now, count: 1 })
    return
  }
  existing.count += 1
  if (existing.count > maxPerMinute) {
    setResponseHeader(event, 'retry-after', '60')
    throw createError({ statusCode: 429, statusMessage: '请求过于频繁，请稍后再试' })
  }
}

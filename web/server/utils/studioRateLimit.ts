import type { H3Event } from 'h3'
import { resolveClientIp } from './upstreamProxy'

interface Bucket {
  windowStart: number
  count: number
}

const WINDOW_MS = 60_000
const MAX_BUCKETS = 4000
const buckets = new Map<string, Bucket>()

/**
 * Nuxt 服务端代理轻量化按 IP 限流器（用于保护匿名 AI 生图代理与参考图中转接口）。
 * 采用可信 IP 解析与满容 Fail-Closed 保护，防止通过伪造请求头绕过限流或触发清桶攻击。
 */
export function enforceStudioRateLimit(event: H3Event, scope: string, maxPerMinute: number) {
  const ip = resolveClientIp(event)
  const now = Date.now()
  const key = `${scope}:${ip}`
  const existing = buckets.get(key)

  if (!existing || now - existing.windowStart >= WINDOW_MS) {
    if (!existing && buckets.size >= MAX_BUCKETS) {
      for (const [entryKey, bucket] of buckets) {
        if (now - bucket.windowStart >= WINDOW_MS) buckets.delete(entryKey)
      }
      if (buckets.size >= MAX_BUCKETS) {
        setResponseHeader(event, 'retry-after', '60')
        throw createError({ statusCode: 429, statusMessage: '当前请求繁忙，请稍后再试' })
      }
    }
    buckets.set(key, { windowStart: now, count: 1 })
    return
  }

  existing.count += 1
  if (existing.count > maxPerMinute) {
    const retryAfter = Math.max(1, Math.ceil((WINDOW_MS - (now - existing.windowStart)) / 1000))
    setResponseHeader(event, 'retry-after', String(retryAfter))
    throw createError({ statusCode: 429, statusMessage: '请求过于频繁，请稍后再试' })
  }
}

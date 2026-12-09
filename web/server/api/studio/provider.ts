import { allowsImageApiProxy, isImageProvider } from '#shared/utils/imageProviders'
import { enforceStudioRateLimit } from '../../utils/studioRateLimit'

/**
 * 脱敏可能包含在错误日志或上游回显中的 API Key 与鉴权凭证片段，确保服务端日志绝不落盘用户密钥。
 */
function redactSecrets(text: string, requestKey?: string): string {
  let sanitized = text
  const trimmedKey = requestKey?.trim()
  if (trimmedKey && trimmedKey.length >= 6) {
    sanitized = sanitized.split(trimmedKey).join('[REDACTED]')
    // 部分服务商在 401/403 错误中会回显密钥前 8 位或截断片段（如 sk-proj-xxxx...xxxx）
    if (trimmedKey.length >= 12) {
      sanitized = sanitized.split(trimmedKey.slice(0, 8)).join('[REDACTED]')
      sanitized = sanitized.split(trimmedKey.slice(-6)).join('[REDACTED]')
    }
  }
  return sanitized
    .replace(/\bBearer\s+[A-Za-z0-9._~+/=-]{6,}\b/gi, 'Bearer [REDACTED]')
    .replace(/\bsk-[A-Za-z0-9_-]{8,}\b/g, '[REDACTED]')
    .replace(/\bAIza[A-Za-z0-9_-]{12,}\b/g, '[REDACTED]')
    .replace(/(x-(?:goog|image)-api-key|api[_-]?key)(["'=:\s]+)([A-Za-z0-9._~+/=-]{8,})/gi, '$1$2[REDACTED]')
}

/**
 * AI 合成台服务商同源代理（/api/studio/provider）。
 * <p>用于绕开浏览器 CORS 限制将用户自备密钥转发到受支持生图服务商：
 * 严格校验目标主机与路径白名单、禁用重定向防 SSRF、限制请求体上限 64 MB、
 * 错误日志严格脱敏密钥，且响应禁止任何中间缓存。</p>
 */
export default defineEventHandler(async (event) => {
  enforceStudioRateLimit(event, 'studio-provider', 30)
  const { provider, target } = getQuery(event)
  const method = getMethod(event)
  if (typeof provider !== 'string' || !isImageProvider(provider) || typeof target !== 'string'
    || (method !== 'GET' && method !== 'POST')) {
    throw createError({ statusCode: 400, statusMessage: 'Invalid image provider request' })
  }

  let url: URL
  try { url = new URL(target) } catch { throw createError({ statusCode: 400, statusMessage: 'Invalid endpoint' }) }
  if (!allowsImageApiProxy(provider, url, method)) {
    throw createError({ statusCode: 403, statusMessage: 'Image provider endpoint is not allowed' })
  }

  const headers = new Headers({ Accept: 'application/json' })
  const key = getHeader(event, 'x-image-api-key')?.trim()
  if (key) {
    if (!/^[\x21-\x7E]{1,512}$/.test(key)) {
      throw createError({ statusCode: 400, statusMessage: 'Invalid API key format' })
    }
    headers.set(provider === 'gemini' ? 'x-goog-api-key' : 'Authorization', provider === 'gemini' ? key : 'Bearer ' + key)
  }

  let body: Uint8Array<ArrayBuffer> | undefined
  if (method === 'POST') {
    const maxBytes = 64 * 1024 * 1024
    const length = Number(getHeader(event, 'content-length'))
    if (!Number.isSafeInteger(length) || length <= 0) throw createError({ statusCode: 411 })
    if (length > maxBytes) throw createError({ statusCode: 413 })
    const type = getHeader(event, 'content-type') ?? ''
    const mediaType = type.split(';', 1)[0]?.trim().toLowerCase() ?? ''
    const allowedType = mediaType === 'application/json'
      || (provider === 'openai' && mediaType === 'multipart/form-data' && /;\s*boundary=/i.test(type))
      || (provider === 'pixai' && url.pathname === '/v1/media/upload' && /^image\/(png|webp|jpeg)$/.test(mediaType))
    if (!allowedType) throw createError({ statusCode: 415 })
    if (!/^[\x20-\x7E]{1,256}$/.test(type)) throw createError({ statusCode: 400 })
    headers.set('Content-Type', type)
    const raw = await readRawBody(event, false)
    if (!raw) throw createError({ statusCode: 400, statusMessage: 'Image request body is required' })
    if (raw.byteLength > maxBytes) throw createError({ statusCode: 413 })
    // 零拷贝切片，避免 64 MB 请求体在内存中产生双倍副本。
    body = new Uint8Array(raw.buffer as ArrayBuffer, raw.byteOffset, raw.byteLength)
  }

  let response: Response
  try {
    response = await fetch(url, { method, headers, body, redirect: 'error', signal: AbortSignal.timeout(180_000) })
  } catch (error) {
    const reason = redactSecrets(error instanceof Error ? error.message : String(error), key)
    console.error(`[studio/provider] fetch failed (${provider} ${method} ${url.origin}${url.pathname}):`, reason)
    throw createError({ statusCode: 502, statusMessage: 'Failed to reach image provider' })
  }
  const contentType = (response.headers.get('content-type') ?? '').toLowerCase()
  if (!contentType.includes('json')) {
    const snippet = redactSecrets((await response.text().catch(() => '')).slice(0, 300), key)
    console.error(`[studio/provider] non-JSON response (${provider} ${response.status} ${url.origin}${url.pathname}):`, snippet)
    throw createError({ statusCode: response.ok ? 502 : response.status, statusMessage: 'Unexpected image provider response' })
  }
  let payload: unknown
  try {
    payload = await response.json()
  } catch (error) {
    const reason = redactSecrets(error instanceof Error ? error.message : String(error), key)
    console.error(`[studio/provider] malformed JSON (${provider} ${response.status} ${url.origin}${url.pathname}):`, reason)
    throw createError({ statusCode: response.ok ? 502 : response.status, statusMessage: 'Malformed JSON from image provider' })
  }
  if (!response.ok) {
    const snippet = redactSecrets(JSON.stringify(payload).slice(0, 500), key)
    console.error(`[studio/provider] upstream HTTP ${response.status} (${provider} ${url.origin}${url.pathname}):`, snippet)
  }
  setResponseStatus(event, response.status)
  setHeader(event, 'cache-control', 'no-store, private')
  setHeader(event, 'pragma', 'no-cache')
  setHeader(event, 'vary', 'x-image-api-key')
  return payload
})

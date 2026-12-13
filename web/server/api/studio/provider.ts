/** 将浏览器自备凭据转发至允许的生图服务商，禁止跨域重定向。 */
import { imageProviderError } from '#shared/utils/imageProviderError'
import { allowsImageApiProxy, isImageProvider } from '#shared/utils/imageProviders'
import { enforceStudioRateLimit } from '../../utils/studioRateLimit'

/**
 * AI 合成台服务商同源代理（/api/studio/provider）。
 * <p>用于绕开浏览器 CORS 限制将用户自备密钥转发到受支持生图服务商：
 * 严格校验目标主机与路径白名单、禁用重定向防 SSRF、限制请求体上限 64 MB、
 * 错误响应只使用本地文案，且响应禁止任何中间缓存。</p>
 */
export default defineEventHandler(async (event) => {
  enforceStudioRateLimit(event, 'studio-provider', 30)
  const { provider, target } = getQuery(event)
  const method = getMethod(event)
  if (typeof provider !== 'string' || !isImageProvider(provider) || typeof target !== 'string'
    || (method !== 'GET' && method !== 'POST')) {
    throw createError({ statusCode: 400, message: '请检查生图服务商及请求方式。' })
  }

  let url: URL
  try { url = new URL(target) } catch { throw createError({ statusCode: 400, message: '生图接口地址无效。' }) }
  if (!allowsImageApiProxy(provider, url, method)) {
    throw createError({ statusCode: 403, message: '该接口不支持代理，请检查服务商地址。' })
  }

  const headers = new Headers({ Accept: 'application/json' })
  const key = getHeader(event, 'x-image-api-key')?.trim()
  if (key) {
    if (!/^[\x21-\x7E]{1,512}$/.test(key)) {
      throw createError({ statusCode: 400, message: '请检查 API Key 格式。' })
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
    if (!raw) throw createError({ statusCode: 400, message: '生图请求缺少内容。' })
    if (raw.byteLength > maxBytes) throw createError({ statusCode: 413 })
    // 零拷贝切片，避免 64 MB 请求体在内存中产生双倍副本。
    body = new Uint8Array(raw.buffer as ArrayBuffer, raw.byteOffset, raw.byteLength)
  }

  let response: Response
  try {
    response = await fetch(url, { method, headers, body, redirect: 'error', signal: AbortSignal.timeout(180_000) })
  } catch {
    // 不记录目标路径、请求密钥及异常原文，避免带签名的地址进入日志。
    console.warn('[studio/provider] 连接失败', provider, method)
    throw createError({ statusCode: 502, message: '无法连接生图服务商，请稍后重试。' })
  }
  setHeader(event, 'cache-control', 'no-store, private')
  setHeader(event, 'pragma', 'no-cache')
  setHeader(event, 'vary', 'x-image-api-key')
  const status = response.ok ? 502 : response.status
  if (!response.headers.get('content-type')?.toLowerCase().includes('json')) {
    await response.body?.cancel().catch(() => {})
    throw createError({ statusCode: status, message: '服务商响应格式异常，请检查接口地址。' })
  }
  let payload: unknown
  try {
    payload = await response.json()
  } catch {
    throw createError({ statusCode: status, message: '无法解析生图结果，请稍后重试。' })
  }
  setResponseStatus(event, response.status)
  if (!response.ok) {
    // 服务商错误可能回显原始请求。只传递识别出的错误类型，不转发任意响应字段。
    console.warn('[studio/provider] 请求失败', provider, response.status)
    const data = payload as { error?: { message?: unknown; code?: unknown; moderation_details?: { moderation_stage?: unknown } }; message?: unknown } | null
    const detail = data?.error?.message ?? data?.message
    const code = data?.error?.code
    const stage = data?.error?.moderation_details?.moderation_stage
    return { message: imageProviderError(status, typeof detail === 'string' ? detail.slice(0, 1000) : '',
      typeof code === 'string' ? code.slice(0, 80) : '', typeof stage === 'string' ? stage : '') }
  }
  return payload
})

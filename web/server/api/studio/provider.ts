import { allowsImageApiProxy, isImageProvider } from '#shared/utils/imageProviders'

export default defineEventHandler(async (event) => {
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
  const key = getHeader(event, 'x-image-api-key')
  if (key) headers.set(provider === 'gemini' ? 'x-goog-api-key' : 'Authorization', provider === 'gemini' ? key : 'Bearer ' + key)

  let body: Uint8Array<ArrayBuffer> | undefined
  if (method === 'POST') {
    const length = Number(getHeader(event, 'content-length'))
    if (!Number.isSafeInteger(length) || length <= 0) throw createError({ statusCode: 411 })
    if (length > 64 * 1024 * 1024) throw createError({ statusCode: 413 })
    const type = getHeader(event, 'content-type') ?? ''
    const allowedType = type === 'application/json'
      || (provider === 'openai' && type.startsWith('multipart/form-data; boundary='))
      || (provider === 'pixai' && url.pathname === '/v1/media/upload' && /^image\/(png|webp|jpeg)$/.test(type))
    if (!allowedType) throw createError({ statusCode: 415 })
    headers.set('Content-Type', type)
    const raw = await readRawBody(event, false)
    if (!raw) throw createError({ statusCode: 400, statusMessage: 'Image request body is required' })
    body = new Uint8Array(raw)
  }

  const response = await fetch(url, { method, headers, body, redirect: 'error', signal: AbortSignal.timeout(180_000) })
  if (!response.headers.get('content-type')?.includes('json')) {
    throw createError({ statusCode: response.ok ? 502 : response.status, statusMessage: 'Unexpected image provider response' })
  }
  setResponseStatus(event, response.status)
  setHeader(event, 'cache-control', 'no-store')
  return await response.json()
})

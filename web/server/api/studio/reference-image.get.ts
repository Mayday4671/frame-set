import { isHostedReferenceImage } from '#shared/utils/imageProviders'
import { enforceStudioRateLimit } from '../../utils/studioRateLimit'

const catalogImageOrigins = new Set([
  'https://img.opennana.com', 'https://img1.aiart.pics', 'https://r2.qqsrc.com', 'https://pbs.twimg.com',
])

/**
 * 同源读取托管参考图或已发布的图库图片，供合成台生成前读取原图。
 */
export default defineEventHandler(async (event) => {
  enforceStudioRateLimit(event, 'studio-ref-image', 120)
  const { url: value, slug, position } = getQuery(event)
  const signal = AbortSignal.timeout(15_000)
  if (typeof value === 'string') {
    let url: URL
    try { url = new URL(value) } catch { throw createError({ statusCode: 400 }) }
    if (!isHostedReferenceImage(url)) throw createError({ statusCode: 403 })
    return readImage(await fetchImage(url, signal), url)
  }

  if (typeof slug !== 'string' || !/^[a-z0-9-]{1,120}$/.test(slug)
      || typeof position !== 'string' || !/^[1-9]\d{0,8}$/.test(position)) {
    throw createError({ statusCode: 400 })
  }
  const url = new URL(`/api/v1/media/${slug}/${position}`, useRuntimeConfig(event).catalogApiBase)
  const response = await fetchImage(url, signal, 'manual')
  if (response.status === 404) throw createError({ statusCode: 404 })
  if (response.status !== 307) return readImage(response, url)

  // Only follow a published case's media redirect, and only to a known image host.
  const location = response.headers.get('location')
  await response.body?.cancel().catch(() => {})
  let remote: URL
  try { remote = new URL(location ?? '') } catch { throw createError({ statusCode: 502 }) }
  if (!catalogImageOrigins.has(remote.origin) || remote.username || remote.password || remote.hash) {
    throw createError({ statusCode: 403 })
  }
  return readImage(await fetchImage(remote, signal), remote)
})

async function fetchImage(url: URL, signal: AbortSignal, redirect: RequestRedirect = 'error') {
  try {
    return await fetch(url, { redirect, signal })
  } catch (error) {
    const timedOut = error instanceof DOMException && error.name === 'TimeoutError'
    console.error(`[studio/reference-image] fetch failed (${url.href}):`, error instanceof Error ? error.message : String(error))
    throw createError({ statusCode: timedOut ? 504 : 502 })
  }
}

async function readImage(response: Response, url: URL) {
  const rawType = response.headers.get('content-type') ?? ''
  const mediaType = rawType.split(';', 1)[0]?.trim().toLowerCase() ?? ''
  const limit = 15 * 1024 * 1024
  if (!response.ok || !response.body || !/^image\/(png|webp|jpeg)$/.test(mediaType)) {
    console.error(`[studio/reference-image] invalid response (${url.href}): status=${response.status} content-type=${rawType}`)
    await response.body?.cancel().catch(() => {})
    throw createError({ statusCode: 502 })
  }
  if (Number(response.headers.get('content-length')) > limit) {
    await response.body.cancel().catch(() => {})
    throw createError({ statusCode: 413 })
  }
  const chunks: Uint8Array[] = []
  let length = 0
  const reader = response.body.getReader()
  try {
    while (true) {
      const { done, value } = await reader.read()
      if (done) break
      length += value.byteLength
      if (length > limit) {
        await reader.cancel().catch(() => {})
        throw createError({ statusCode: 413 })
      }
      chunks.push(value)
    }
  } catch (error) {
    if (isError(error)) throw error
    await reader.cancel().catch(() => {})
    const timedOut = error instanceof DOMException && error.name === 'TimeoutError'
    console.error(`[studio/reference-image] stream read failed (${url.href}):`, error instanceof Error ? error.message : String(error))
    throw createError({ statusCode: timedOut ? 504 : 502 })
  } finally {
    reader.releaseLock()
  }
  const bytes = new Uint8Array(length)
  let offset = 0
  for (const chunk of chunks) {
    bytes.set(chunk, offset)
    offset += chunk.byteLength
  }
  return new Response(bytes, { headers: { 'content-type': mediaType, 'x-content-type-options': 'nosniff' } })
}

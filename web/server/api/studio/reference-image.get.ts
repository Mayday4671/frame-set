import { isHostedReferenceImage } from '#shared/utils/imageProviders'
import { enforceStudioRateLimit } from '../../utils/studioRateLimit'

/**
 * 托管参考图同源中转接口（/api/studio/reference-image）。
 * 仅允许拉取白名单域名下的 PNG/WebP/JPEG 参考图（禁用重定向、流式限流 15 MB），
 * 供前端合成台将远程参考图转为 Blob / Base64 传给各生图模型接口。
 */
export default defineEventHandler(async (event) => {
  enforceStudioRateLimit(event, 'studio-ref-image', 120)
  const value = getQuery(event).url
  if (typeof value !== 'string') throw createError({ statusCode: 400 })
  let url: URL
  try { url = new URL(value) } catch { throw createError({ statusCode: 400 }) }
  if (!isHostedReferenceImage(url)) throw createError({ statusCode: 403 })

  let response: Response
  try {
    response = await fetch(url, { redirect: 'error', signal: AbortSignal.timeout(15_000) })
  } catch (error) {
    const timedOut = error instanceof DOMException && error.name === 'TimeoutError'
    console.error(`[studio/reference-image] fetch failed (${url.href}):`, error instanceof Error ? error.message : String(error))
    throw createError({ statusCode: timedOut ? 504 : 502 })
  }
  const rawType = response.headers.get('content-type') ?? ''
  const mediaType = rawType.split(';', 1)[0]?.trim().toLowerCase() ?? ''
  const limit = 15 * 1024 * 1024
  if (!response.ok || !response.body || !/^image\/(png|webp|jpeg)$/.test(mediaType)) {
    console.error(`[studio/reference-image] invalid response (${url.href}): status=${response.status} content-type=${rawType}`)
    throw createError({ statusCode: 502 })
  }
  if (Number(response.headers.get('content-length')) > limit) throw createError({ statusCode: 413 })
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
  const bytes = Buffer.concat(chunks, length)
  return new Response(bytes, { headers: { 'content-type': mediaType, 'x-content-type-options': 'nosniff' } })
})

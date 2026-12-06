import { isHostedReferenceImage } from '#shared/utils/imageProviders'

export default defineEventHandler(async (event) => {
  const value = getQuery(event).url
  if (typeof value !== 'string') throw createError({ statusCode: 400 })
  let url: URL
  try { url = new URL(value) } catch { throw createError({ statusCode: 400 }) }
  if (!isHostedReferenceImage(url)) throw createError({ statusCode: 403 })

  const response = await fetch(url, { redirect: 'error', signal: AbortSignal.timeout(15_000) })
  const type = response.headers.get('content-type') ?? ''
  const limit = 15 * 1024 * 1024
  if (!response.ok || !response.body || !/^image\/(png|webp|jpeg)$/.test(type)) throw createError({ statusCode: 502 })
  if (Number(response.headers.get('content-length')) > limit) throw createError({ statusCode: 413 })
  const chunks: Uint8Array[] = []
  let length = 0
  const reader = response.body.getReader()
  while (true) {
    const { done, value } = await reader.read()
    if (done) break
    length += value.byteLength
    if (length > limit) {
      await reader.cancel()
      throw createError({ statusCode: 413 })
    }
    chunks.push(value)
  }
  const bytes = new Uint8Array(length)
  let offset = 0
  for (const chunk of chunks) {
    bytes.set(chunk, offset)
    offset += chunk.byteLength
  }
  return new Response(bytes, { headers: { 'content-type': type, 'x-content-type-options': 'nosniff' } })
})

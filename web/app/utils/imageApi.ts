import { allowsImageApiProxy, isHostedReferenceImage, type ImageProvider } from '#shared/utils/imageProviders'

function isLoopback(url: URL) {
  return ['localhost', '127.0.0.1', '[::1]'].includes(url.hostname)
}

export function normalizeImageApiEndpoint(value: string) {
  try {
    const url = new URL(value.trim())
    if ((url.protocol === 'https:' || (url.protocol === 'http:' && isLoopback(url)))
      && !url.username && !url.password && !url.search && !url.hash) return url.href.replace(/\/+$/, '')
  } catch {
    return ''
  }
  return ''
}

function imageUrl(value: string) {
  const url = new URL(value, window.location.origin)
  if (!['http:', 'https:'].includes(url.protocol) || url.username || url.password) {
    throw new Error('图片地址格式无效')
  }
  return url
}

export async function referenceImageBlob(value: string, signal: AbortSignal) {
  const url = imageUrl(value)
  const current = new URL(window.location.href)
  const sameLocalApp = isLoopback(url) && isLoopback(current) && url.port === current.port
  const source = isHostedReferenceImage(url) ? '/api/studio/reference-image?' + new URLSearchParams({ url: url.href })
    : sameLocalApp ? current.origin + url.pathname + url.search : url.href

  const response = await fetch(source, { signal, credentials: 'omit', redirect: 'error' })
  if (!response.ok) throw new Error('参考图读取失败')
  const blob = await response.blob()
  if (!['image/png', 'image/jpeg', 'image/webp'].includes(blob.type) || blob.size > 15 * 1024 * 1024) {
    throw new Error('请选择小于 15 MB 的 PNG、JPEG 或 WebP 参考图')
  }
  return blob
}

export async function referenceImageInput(value: string, signal: AbortSignal, useFile = false) {
  const url = imageUrl(value)
  if (!useFile && url.origin !== window.location.origin && !isLoopback(url)) return url.href
  const blob = await referenceImageBlob(value, signal)
  return new Promise<string>((resolve, reject) => {
    const reader = new FileReader()
    reader.onload = () => resolve(String(reader.result))
    reader.onerror = () => reject(new Error('参考图读取失败'))
    reader.readAsDataURL(blob)
  })
}

export interface GeneratedRoleImage { src: string; download?: string }

export function imageFromBase64(data: string, mime = 'image/png'): GeneratedRoleImage {
  const type = ['image/png', 'image/jpeg', 'image/webp'].includes(mime) ? mime : 'image/png'
  const extension = type === 'image/jpeg' ? 'jpg' : type.slice(6)
  return { src: 'data:' + type + ';base64,' + data, download: '帧集-角色图.' + extension }
}

export function imageEditResult(value: { data?: { b64_json?: unknown; url?: unknown }[] } | null): GeneratedRoleImage {
  const image = Array.isArray(value?.data) ? value.data[0] : undefined
  if (typeof image?.b64_json === 'string' && image.b64_json) {
    return imageFromBase64(image.b64_json)
  }
  if (typeof image?.url === 'string' && image.url) return { src: imageUrl(image.url).href }
  throw new Error('接口没有返回可显示的角色图')
}
export interface ImageApiTransport {
  provider: ImageProvider
  key: string
  proxy: boolean
  signal: AbortSignal
}

export async function requestImageApi<T>(connection: ImageApiTransport, address: string, body?: BodyInit) {
  const { provider, key, proxy, signal } = connection
  const headers = new Headers()
  const method = body === undefined ? 'GET' : 'POST'
  if (typeof body === 'string') headers.set('Content-Type', 'application/json')
  if (body instanceof Blob) headers.set('Content-Type', body.type)

  let target = address
  if (proxy && allowsImageApiProxy(provider, new URL(address), method)) {
    target = '/api/studio/provider?' + new URLSearchParams({ provider, target: address })
    if (key) headers.set('x-image-api-key', key)
  } else if (key) {
    headers.set(provider === 'gemini' ? 'x-goog-api-key' : 'Authorization', provider === 'gemini' ? key : 'Bearer ' + key)
  }

  const response = await fetch(target, { method, headers, body, credentials: 'omit', redirect: 'error', referrerPolicy: 'no-referrer', signal })
  if (response.status === 401 || response.status === 403) throw new Error('接口鉴权失败，请检查服务商和已保存的密钥。')
  if (!response.ok) throw new Error(`接口返回 HTTP ${response.status}，请检查接口地址与模型配置。`)
  return await response.json() as T
}

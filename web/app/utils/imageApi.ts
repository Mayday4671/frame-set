import { allowsImageApiProxy, isHostedReferenceImage, type ImageProvider } from '#shared/utils/imageProviders'
import { adminImageErrorMessage } from './imageProviderError'

function isLoopback(url: URL) {
  return ['localhost', '127.0.0.1', '[::1]'].includes(url.hostname)
}

/**
 * 规范化生图接口地址：仅允许 HTTPS 或本机回环 HTTP（如本地 ComfyUI），剔除末尾斜杠并拒绝凭据/查询串。
 */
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

const LOCAL_DATA_URL_RE = /^data:(image\/(?:png|jpeg|webp));base64,([A-Za-z0-9+/=\s]+)$/i
const MAX_REFERENCE_IMAGE_BYTES = 15 * 1024 * 1024

/** 判断参考图地址是否为浏览器本地上传的受支持图片 Data URL */
export function isLocalImageDataUrl(value: string) {
  return LOCAL_DATA_URL_RE.test(value)
}

export function decodeLocalImageBlob(value: string, maxBytes = MAX_REFERENCE_IMAGE_BYTES): Blob {
  const match = LOCAL_DATA_URL_RE.exec(value)
  if (!match) throw new Error('请选择 PNG、JPEG 或 WebP 格式的本地图片')
  const mime = match[1]!.toLowerCase()
  const base64 = match[2]!.replace(/\s+/g, '')
  const binary = atob(base64)
  if (binary.length > maxBytes) {
    throw new Error(`图片大小最多为 ${maxBytes / (1024 * 1024)} MiB`)
  }
  const bytes = new Uint8Array(binary.length)
  for (let i = 0; i < binary.length; i++) bytes[i] = binary.charCodeAt(i)
  return new Blob([bytes], { type: mime })
}

/**
 * 读取图片为 Blob（支持本地 Data URL 和托管图），并校验格式和大小。
 */
export async function referenceImageBlob(value: string, signal: AbortSignal, maxBytes = MAX_REFERENCE_IMAGE_BYTES) {
  if (isLocalImageDataUrl(value)) return decodeLocalImageBlob(value, maxBytes)
  const url = imageUrl(value)
  const current = new URL(window.location.href)
  const sameLocalApp = isLoopback(url) && isLoopback(current) && url.port === current.port
  const source = isHostedReferenceImage(url) ? '/api/studio/reference-image?' + new URLSearchParams({ url: url.href })
    : sameLocalApp ? current.origin + url.pathname + url.search : url.href

  // 与 ReferencePicture 的预览请求一致，避免外部图床因页面来源拒绝原图读取。
  const response = await fetch(source, { signal, credentials: 'omit', redirect: 'error', referrerPolicy: 'no-referrer' })
  if (!response.ok) {
    if (response.status === 429) throw new Error('图片服务访问过于频繁，请稍后重试或更换素材。')
    if (response.status === 403 || response.status === 401) throw new Error('没有原图访问权限，请更换素材或上传本地图片。')
    if (response.status === 404 || response.status === 410) throw new Error('原图已失效，请更换素材。')
    if (response.status === 413) throw new Error(`图片大小超过 ${maxBytes / (1024 * 1024)} MiB，请压缩后上传。`)
    if (response.status === 504) throw new Error('获取原图超时，请稍后重试。')
    throw new Error('图片服务暂时无法提供原图，请稍后重试或更换素材。')
  }
  const blob = await response.blob()
  if (!blob.size || !['image/png', 'image/jpeg', 'image/webp'].includes(blob.type)) {
    throw new Error('未获取到有效的 PNG、JPEG 或 WebP 图片，请更换素材。')
  }
  if (blob.size > maxBytes) throw new Error(`图片大小超过 ${maxBytes / (1024 * 1024)} MiB，请压缩后上传。`)
  return blob
}

/**
 * 将参考图转为模型可消费的输入格式：本地 Data URL 直接返回，允许直传公网 URL 时原样返回，否则读取为 Data URL（Base64）。
 */
export async function referenceImageInput(value: string, signal: AbortSignal, useFile = false) {
  if (isLocalImageDataUrl(value)) {
    decodeLocalImageBlob(value)
    return value
  }
  const url = imageUrl(value)
  if (!useFile && url.origin !== window.location.origin && !isLoopback(url)) return url.href
  const blob = await referenceImageBlob(value, signal)
  return new Promise<string>((resolve, reject) => {
    const reader = new FileReader()
    reader.onload = () => resolve(String(reader.result))
    reader.onerror = () => reject(new Error('浏览器无法读取图片文件，请重新选择素材。'))
    reader.readAsDataURL(blob)
  })
}

/** 合成台生成的单张角色图展示与下载数据 */
export interface GeneratedRoleImage {
  /** 图片展示地址（Data URL 或远程 URL） */
  src: string
  /** 支持直接触发浏览器下载时的默认文件名 */
  download?: string
}

/** 将服务商返回的 Base64 图片载荷封装为带默认文件名的 Data URL 结果 */
export function imageFromBase64(data: string, mime = 'image/png'): GeneratedRoleImage {
  const type = ['image/png', 'image/jpeg', 'image/webp'].includes(mime) ? mime : 'image/png'
  const extension = type === 'image/jpeg' ? 'jpg' : type.slice(6)
  return { src: 'data:' + type + ';base64,' + data, download: '帧集-角色图.' + extension }
}

/** 解析标准 OpenAI/兼容格式的生图响应（优先取 b64_json，其次取公网 HTTPS 或本机 ComfyUI 回环 URL） */
export function imageEditResult(value: { data?: { b64_json?: unknown; url?: unknown }[] } | null): GeneratedRoleImage {
  const image = Array.isArray(value?.data) ? value.data[0] : undefined
  if (typeof image?.b64_json === 'string' && image.b64_json) {
    const mime = image.b64_json.startsWith('/9j/') ? 'image/jpeg'
      : image.b64_json.startsWith('UklGR') ? 'image/webp' : 'image/png'
    return imageFromBase64(image.b64_json, mime)
  }
  if (typeof image?.url === 'string' && image.url) {
    const parsed = new URL(image.url)
    const allowed = (parsed.protocol === 'https:' || (parsed.protocol === 'http:' && isLoopback(parsed)))
      && !parsed.username && !parsed.password
    if (!allowed) throw new Error('接口返回的图片地址协议不受支持')
    return { src: parsed.href }
  }
  throw new Error('接口没有返回可显示的角色图')
}

/** 生图请求传输配置（服务商、密钥、代理开关及中止信号） */
export interface ImageApiTransport {
  /** 目标生图服务商标识 */
  provider: ImageProvider
  /** 当前会话密钥 */
  key: string
  /** 是否优先经由 Nuxt 同源代理转发 */
  proxy: boolean
  /** 当前后台生成任务共用的 CSRF 令牌，用于提交服务端生图请求 */
  adminCsrf?: { headerName: string; token: string }
  /** 请求中止/超时信号 */
  signal: AbortSignal
}

/**
 * 发起生图服务商 HTTP 请求：启用代理且命中白名单时经由 `/api/studio/provider` 转发，否则浏览器直连。
 */
export async function requestImageApi<T>(connection: ImageApiTransport, address: string, body?: BodyInit) {
  const { provider, key, proxy, adminCsrf, signal } = connection
  let headers = new Headers()
  let method: 'GET' | 'POST' = body === undefined ? 'GET' : 'POST'
  if (typeof body === 'string') headers.set('Content-Type', 'application/json')
  if (body instanceof Blob) headers.set('Content-Type', body.type)

  let target = address
  if (adminCsrf) {
    const encoded = body === undefined ? undefined : new Request(address, { method, headers, body })
    const originalType = encoded?.headers.get('Content-Type')
    target = '/api/admin/studio/provider?' + new URLSearchParams({ provider, target: address, method })
    method = 'POST'
    headers = new Headers({ 'Content-Type': 'application/octet-stream', [adminCsrf.headerName]: adminCsrf.token })
    if (originalType) headers.set('X-Studio-Content-Type', originalType)
    body = encoded ? await encoded.blob() : undefined
  } else if (proxy && allowsImageApiProxy(provider, new URL(address), method)) {
    target = '/api/studio/provider?' + new URLSearchParams({ provider, target: address })
    if (key) headers.set('x-image-api-key', key)
  } else if (key) {
    headers.set(provider === 'gemini' ? 'x-goog-api-key' : 'Authorization', provider === 'gemini' ? key : 'Bearer ' + key)
  }

  const response = await fetch(target, { method, headers, body, credentials: adminCsrf ? 'same-origin' : 'omit', redirect: 'error', referrerPolicy: 'no-referrer', signal })
  if (!response.ok) {
    let detail = ''
    let code = ''
    let moderationStage = ''
    try {
      const data = await response.json() as {
        error?: { message?: unknown; code?: unknown; moderation_details?: { moderation_stage?: unknown } }
        message?: unknown
        msg?: unknown
        detail?: unknown
        code?: unknown
      }
      const raw = data?.error?.message ?? (adminCsrf ? data?.detail : undefined) ?? data?.message ?? data?.msg ?? data?.detail
      if (typeof raw === 'string' && raw.trim()) detail = adminCsrf ? raw.trim() : raw.trim().slice(0, 240)
      const rawCode = data?.error?.code ?? data?.code
      if (typeof rawCode === 'string') code = rawCode.trim()
      const rawStage = data?.error?.moderation_details?.moderation_stage
      if (typeof rawStage === 'string') moderationStage = rawStage.trim().toLowerCase()
    } catch {
      // 忽略非 JSON 错误体，回退到通用状态提示。
    }
    if (adminCsrf) throw new Error(adminImageErrorMessage(response.status, detail, code, moderationStage))
    if (response.status === 401 || response.status === 403) {
      throw new Error(detail ? `接口鉴权失败（HTTP ${response.status}）：${detail}` : '接口鉴权失败，请检查服务商和已保存的密钥。')
    }
    if (code === 'moderation_blocked' || /safety system|safety_violations/i.test(detail)) {
      const stageHint = moderationStage === 'input' ? '（输入阶段）'
        : moderationStage === 'output' ? '（输出阶段）' : ''
      throw new Error(`服务商安全审核拦截了本次生成${stageHint}，建议更换参考姿势或穿搭、微调提示词或切换画风后重试。`)
    }
    throw new Error(detail ? `接口返回 HTTP ${response.status}：${detail}` : `接口返回 HTTP ${response.status}，请检查接口地址与模型配置。`)
  }
  return await response.json() as T
}

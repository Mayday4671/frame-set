import { allowsImageApiProxy, isHostedReferenceImage, type ImageProvider } from '#shared/utils/imageProviders'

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

/** 判断参考图地址是否为浏览器本地上传的受支持图片 Data URL */
export function isLocalImageDataUrl(value: string) {
  return LOCAL_DATA_URL_RE.test(value)
}

function decodeLocalImageBlob(value: string): Blob {
  const match = LOCAL_DATA_URL_RE.exec(value)
  if (!match) throw new Error('请选择 PNG、JPEG 或 WebP 格式的本地图片')
  const mime = match[1]!.toLowerCase()
  const base64 = match[2]!.replace(/\s+/g, '')
  const binary = atob(base64)
  if (binary.length > 15 * 1024 * 1024) {
    throw new Error('请选择小于 15 MB 的 PNG、JPEG 或 WebP 参考图')
  }
  const bytes = new Uint8Array(binary.length)
  for (let i = 0; i < binary.length; i++) bytes[i] = binary.charCodeAt(i)
  return new Blob([bytes], { type: mime })
}

/**
 * 读取参考图为 Blob（支持本地上传 Data URL，托管外链自动经由同源代理绕过 CORS），并校验图片类型与 15 MB 体积上限。
 */
export async function referenceImageBlob(value: string, signal: AbortSignal) {
  if (isLocalImageDataUrl(value)) return decodeLocalImageBlob(value)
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
    reader.onerror = () => reject(new Error('参考图读取失败'))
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
    return imageFromBase64(image.b64_json)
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
      const raw = data?.error?.message ?? data?.message ?? data?.msg ?? data?.detail
      if (typeof raw === 'string' && raw.trim()) detail = raw.trim().slice(0, 240)
      const rawCode = data?.error?.code ?? data?.code
      if (typeof rawCode === 'string') code = rawCode.trim()
      const rawStage = data?.error?.moderation_details?.moderation_stage
      if (typeof rawStage === 'string') moderationStage = rawStage.trim().toLowerCase()
    } catch {
      // 忽略非 JSON 错误体，回退到通用状态提示。
    }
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

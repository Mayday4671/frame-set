/**
 * 支持的生图服务商默认配置表（客户端设置页与 Nuxt 服务端代理共享此定义）。
 */
export const imageProviders = {
  gemini: {
    label: 'Google Gemini',
    endpoint: 'https://generativelanguage.googleapis.com/v1beta',
    models: [
      'gemini-nano-banana-2.1',
      'gemini-3-pro-image',
      'gemini-3.1-flash-image',
      'gemini-3.1-flash-lite-image',
      'gemini-2.5-flash-image',
    ],
    docs: 'https://aistudio.google.com/docs/image-generation',
  },
  openai: {
    label: 'OpenAI GPT Image',
    endpoint: 'https://api.openai.com/v1',
    models: [
      'gpt-image-2.6-flare',
      'gpt-image-2.6-sunburst',
      'gpt-image-2.5-flare',
      'gpt-image-2.5-flare-2026-09-08',
      'gpt-image-2.5-sunburst',
      'gpt-image-2.5-sunburst-2026-09-08',
      'gpt-image-2',
      'gpt-image-2-2026-04-21',
    ],
    docs: 'https://developers.openai.com/api/reference/resources/images/methods/edit',
  },
  qwen: {
    label: '阿里云百炼 Qwen',
    endpoint: 'https://dashscope.aliyuncs.com/api/v1',
    models: [
      'qwen-image-3.0-pro',
      'qwen-image-3.0',
      'qwen-image-2.1-pro',
      'qwen-image-2.1-turbo',
      'qwen-image-2.0-pro',
      'qwen-image-2.0-pro-2026-06-22',
      'qwen-image-2.0-pro-2026-04-22',
      'qwen-image-2.0-pro-2026-03-03',
      'qwen-image-2.0',
      'qwen-image-2.0-2026-03-03',
    ],
    docs: 'https://help.aliyun.com/zh/model-studio/qwen-image-edit-guide',
  },
  doubao: {
    label: '字节火山方舟 Doubao',
    endpoint: 'https://ark.cn-beijing.volces.com/api/v3',
    models: [
      'doubao-seedream-5-5-261028',
      'doubao-seedream-5-0-pro-260628',
      'doubao-seedream-5-0-flash-260915',
      'doubao-seedream-4-0-260415',
      'doubao-seedream-4-0-20260415',
    ],
    docs: 'https://docs.volcengine.com/docs/ark/image-generation-tutorial?lang=zh',
  },
  pixai: {
    label: 'PixAI',
    endpoint: 'https://api.pixai.art/v2',
    models: ['2024383379556065549'],
    docs: 'https://platform.pixai.art/en/docs/quick-start/examples/consistent-characters',
  },
  comfy: {
    label: '本地 ComfyUI',
    endpoint: 'http://127.0.0.1:8188',
    models: [],
    docs: 'https://docs.comfy.org/development/comfyui-server/comms_routes',
  },
} as const

export type ImageProvider = keyof typeof imageProviders
export type ImageTransfer = 'url' | 'file'
export interface ImageApiProfile { endpoint: string; model: string; workflow?: string }

/** 返回指定服务商的默认端点与首选模型 */
export function imageProviderDefault(provider: ImageProvider): ImageApiProfile {
  const { endpoint, models } = imageProviders[provider]
  return { endpoint, model: [...models][0] ?? '' }
}

/** 返回指定服务商内置模型列表对应的下拉选项（为 PixAI 附加可读别名） */
export function imageProviderModelOptions(provider: ImageProvider) {
  return imageProviders[provider].models.map(value => ({ value, label: provider === 'pixai' ? `Tsubaki.3 · ${value}` : value }))
}

/** 运行时类型守卫：校验字符串是否为受支持的生图服务商标识 */
export function isImageProvider(value: string): value is ImageProvider {
  return Object.hasOwn(imageProviders, value)
}

/** 允许 Nuxt 服务端代理转发的各服务商接口路径白名单（按 HTTP 方法精确匹配） */
const routes: Partial<Record<ImageProvider, { GET: RegExp; POST: RegExp }>> = {
  gemini: { GET: /^\/v1beta\/models(?:\/[\w.-]+)?$/, POST: /^\/v1beta\/models\/[\w.-]+:generateContent$/ },
  openai: { GET: /^\/v1\/models$/, POST: /^\/v1\/images\/edits$/ },
  qwen: { GET: /^\/(?:compatible-mode\/v1|api\/v1)\/models$/, POST: /^\/api\/v1\/services\/aigc\/multimodal-generation\/generation$/ },
  doubao: { GET: /^\/api\/v3\/models$/, POST: /^\/api\/v3\/images\/generations$/ },
  pixai: { GET: /^\/v2\/(?:generation-model\/[\w-]+\/size-config|task\/[\w-]+)$/, POST: /^\/(?:v1\/media\/upload|v2\/image\/create)$/ },
}

/**
 * SSRF 防护校验：仅放行官方 HTTPS 域名（含百炼国际/区域域名）及白名单 API 路径，禁止携带端口、查询串与凭据。
 */
export function allowsImageApiProxy(provider: ImageProvider, url: URL, method: 'GET' | 'POST') {
  if (url.protocol !== 'https:' || url.username || url.password || url.search || url.hash || url.port) return false
  const official = url.origin === new URL(imageProviders[provider].endpoint).origin
  const qwenRegion = provider === 'qwen' && /^(?:dashscope-intl\.aliyuncs\.com|[\w-]+\.(?:cn-beijing|ap-southeast-1)\.maas\.aliyuncs\.com)$/.test(url.hostname)
  return (official || qwenRegion) && !!routes[provider]?.[method].test(url.pathname)
}

/**
 * 校验参考图 URL 是否属于受信任的托管参考图库图片路径，用于限制服务端中转接口的抓取范围。
 */
export function isHostedReferenceImage(url: URL) {
  const validPath = !url.pathname.includes('..')
    && !url.username && !url.password && !url.search && !url.hash
  if (!validPath) return false
  if (url.origin === 'https://ai-pose-gallery.anhao.app') {
    return /^\/(?:img|thumbs)\/[A-Za-z0-9/_\-.]+\.(?:png|jpe?g|webp)$/i.test(url.pathname)
  }
  if (url.origin === 'https://media.genderswapai.com') {
    return /^\/(?:downloads\/)?public-media\/v1\/[A-Za-z0-9/_\-.]+\.(?:png|jpe?g|webp)$/i.test(url.pathname)
  }
  return false
}

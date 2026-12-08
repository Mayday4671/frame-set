import { useLocalStorage } from '@vueuse/core'
import { imageProviderDefault, type ImageApiProfile, type ImageProvider, type ImageTransfer } from '#shared/utils/imageProviders'

interface ImageApiSettings {
  provider?: ImageProvider
  profiles?: Partial<Record<ImageProvider, ImageApiProfile>>
  transfer?: ImageTransfer
  proxy?: boolean
  endpoint?: string
  model?: string
}

/**
 * AI 生图接口配置管理。
 * 服务商、接口地址与模型偏好持久化在 localStorage；API 密钥仅保留在内存会话态（不落盘 localStorage），且按 endpoint 绑定。
 */
export function useImageApiConfig() {
  const stored = useLocalStorage<ImageApiSettings>('frameset-api-settings', {}, { initOnMounted: true, writeDefaults: false })
  const keys = useState<Partial<Record<ImageProvider, { endpoint: string; key: string }>>>('frameset-image-api-keys', () => ({}))
  const provider = computed(() => stored.value.provider ?? (stored.value.endpoint ? 'openai' : 'gemini'))
  const profiles = computed(() => stored.value.profiles ?? (stored.value.endpoint
    ? { openai: { endpoint: stored.value.endpoint, model: stored.value.model ?? '' } } : {}))
  const transfer = computed(() => stored.value.transfer ?? 'url')
  const proxy = computed(() => stored.value.proxy ?? false)

  function keyFor(type: ImageProvider, endpoint: string) {
    const config = keys.value[type]
    return config?.endpoint === endpoint ? config.key : ''
  }

  function profileFor(type: ImageProvider) {
    return { ...imageProviderDefault(type), ...profiles.value[type] }
  }

  function save(type: ImageProvider, profile: ImageApiProfile, key: string, imageTransfer: ImageTransfer, useProxy: boolean) {
    stored.value = { provider: type, profiles: { ...profiles.value, [type]: profile }, transfer: imageTransfer, proxy: useProxy }
    if (key) keys.value[type] = { endpoint: profile.endpoint, key }
    else delete keys.value[type]
  }

  const saved = computed(() => ({
    ...profileFor(provider.value),
    provider: provider.value,
    transfer: transfer.value,
    proxy: proxy.value,
    configured: !!profiles.value[provider.value],
  }))

  return { saved, provider, transfer, proxy, profiles, keyFor, profileFor, save }
}

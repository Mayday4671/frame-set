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
 * 服务商、接口地址与模型偏好持久化在 localStorage；API 密钥保存在当前标签页的 sessionStorage（刷新不丢、关闭标签页销毁），且按 endpoint 绑定。
 */
const SESSION_KEYS_STORAGE = 'frameset-image-api-keys'
type StoredKeys = Partial<Record<ImageProvider, { endpoint: string; key: string }>>

/** 从当前标签页 sessionStorage 恢复各服务商已保存的 API 密钥 */
function readSessionKeys(): StoredKeys {
  if (!import.meta.client) return {}
  try {
    const raw = window.sessionStorage.getItem(SESSION_KEYS_STORAGE)
    if (!raw) return {}
    const parsed = JSON.parse(raw)
    return parsed && typeof parsed === 'object' ? parsed as StoredKeys : {}
  } catch {
    return {}
  }
}

/** 将各服务商 API 密钥同步写入当前标签页 sessionStorage（空表时自动移除键） */
function writeSessionKeys(keys: StoredKeys) {
  if (!import.meta.client) return
  try {
    if (Object.keys(keys).length) window.sessionStorage.setItem(SESSION_KEYS_STORAGE, JSON.stringify(keys))
    else window.sessionStorage.removeItem(SESSION_KEYS_STORAGE)
  } catch {
    // 忽略无痕模式或受限环境下的 sessionStorage 写入失败，继续回退到内存态。
  }
}

export function useImageApiConfig() {
  const stored = useLocalStorage<ImageApiSettings>('frameset-api-settings', {}, { initOnMounted: true, writeDefaults: false })
  const keys = useState<StoredKeys>('frameset-image-api-keys', () => ({}))
  const keysHydrated = useState('frameset-image-api-keys-hydrated', () => false)
  if (import.meta.client && !keysHydrated.value) {
    keysHydrated.value = true
    const restored = readSessionKeys()
    if (Object.keys(restored).length) keys.value = { ...restored, ...keys.value }
    else if (Object.keys(keys.value).length) writeSessionKeys(keys.value)
  }
  const provider = computed(() => stored.value.provider ?? (stored.value.endpoint ? 'openai' : 'gemini'))
  const profiles = computed(() => stored.value.profiles ?? (stored.value.endpoint
    ? { openai: { endpoint: stored.value.endpoint, model: stored.value.model ?? '' } } : {}))
  const transfer = computed(() => stored.value.transfer ?? 'url')
  const proxy = computed(() => stored.value.proxy ?? false)

  /** 按服务商与接口地址匹配读取当前会话内的 API 密钥（切换地址后不会误用旧密钥） */
  function keyFor(type: ImageProvider, endpoint: string) {
    const config = keys.value[type]
    return config?.endpoint === endpoint ? config.key : ''
  }

  /** 读取指定服务商的合并配置（用户自定义值覆盖内置默认值） */
  function profileFor(type: ImageProvider) {
    return { ...imageProviderDefault(type), ...profiles.value[type] }
  }

  /** 保存当前服务商配置到 localStorage，并将密钥单独写入 sessionStorage */
  function save(type: ImageProvider, profile: ImageApiProfile, key: string, imageTransfer: ImageTransfer, useProxy: boolean) {
    stored.value = { provider: type, profiles: { ...profiles.value, [type]: profile }, transfer: imageTransfer, proxy: useProxy }
    const nextKeys: StoredKeys = { ...keys.value }
    if (key) nextKeys[type] = { endpoint: profile.endpoint, key }
    else delete nextKeys[type]
    keys.value = nextKeys
    writeSessionKeys(nextKeys)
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

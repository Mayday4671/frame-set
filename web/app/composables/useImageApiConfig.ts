/** 管理生图服务商配置与用户选择的浏览器密钥保留策略。 */
import { useLocalStorage } from '@vueuse/core'
import { imageProviderDefault, isImageProvider, type ImageApiProfile, type ImageProvider, type ImageTransfer } from '#shared/utils/imageProviders'

/**
 * 前端 API Key 暂存策略：
 * - `session`：保存在当前标签页 `sessionStorage`（刷新不丢、关闭标签页自动销毁，默认）
 * - `memory`：仅驻留页面 JS 内存，绝不写入任何浏览器存储（刷新或关页即刻销毁，适合公用设备）
 */
export type ImageApiKeyPersistence = 'session' | 'memory'

interface ImageApiSettings {
  provider?: ImageProvider
  profiles?: Partial<Record<ImageProvider, ImageApiProfile>>
  transfer?: ImageTransfer
  proxy?: boolean
  keyPersistence?: ImageApiKeyPersistence
  endpoint?: string
  model?: string
}

/**
 * AI 生图接口配置管理。
 * 服务商、接口地址与模型偏好持久化在 localStorage（不含任何密钥）；
 * API 密钥按用户选择的暂存策略保存在当前标签页 sessionStorage 或纯内存中，且与 endpoint 强绑定，绝不上传至站点数据库。
 */
const SESSION_KEYS_STORAGE = 'frameset-image-api-keys'
type StoredKeys = Partial<Record<ImageProvider, { endpoint: string; key: string }>>

/** 从当前标签页 sessionStorage 恢复各服务商已保存的 API 密钥（严格校验结构防损坏数据崩溃） */
function readSessionKeys(): StoredKeys {
  if (!import.meta.client) return {}
  try {
    const raw = window.sessionStorage.getItem(SESSION_KEYS_STORAGE)
    if (!raw) return {}
    const parsed: unknown = JSON.parse(raw)
    if (!parsed || typeof parsed !== 'object' || Array.isArray(parsed)) return {}
    const safe: StoredKeys = {}
    for (const [key, entry] of Object.entries(parsed as Record<string, unknown>)) {
      if (!isImageProvider(key) || !entry || typeof entry !== 'object') continue
      const record = entry as { endpoint?: unknown; key?: unknown }
      if (typeof record.endpoint === 'string' && typeof record.key === 'string') {
        safe[key] = { endpoint: record.endpoint, key: record.key }
      }
    }
    return safe
  } catch {
    return {}
  }
}

/** 将各服务商 API 密钥同步写入或彻底清除出当前标签页 sessionStorage */
function writeSessionKeys(keys: StoredKeys, mode: ImageApiKeyPersistence) {
  if (!import.meta.client) return
  try {
    if (mode === 'session' && Object.keys(keys).length) {
      window.sessionStorage.setItem(SESSION_KEYS_STORAGE, JSON.stringify(keys))
    } else {
      window.sessionStorage.removeItem(SESSION_KEYS_STORAGE)
    }
  } catch {
    // 忽略无痕模式或受限环境下的 sessionStorage 写入失败，继续回退到纯内存态。
  }
}

/** 读取本地已保存的密钥暂存策略（默认 `session`） */
function readInitialPersistence(): ImageApiKeyPersistence {
  if (!import.meta.client) return 'session'
  try {
    const raw = window.localStorage.getItem('frameset-api-settings')
    if (!raw) return 'session'
    const parsed = JSON.parse(raw) as { keyPersistence?: unknown }
    return parsed?.keyPersistence === 'memory' ? 'memory' : 'session'
  } catch {
    return 'session'
  }
}

export function useImageApiConfig() {
  const stored = useLocalStorage<ImageApiSettings>('frameset-api-settings', {}, { initOnMounted: true, writeDefaults: false })
  const keys = useState<StoredKeys>('frameset-image-api-keys', () => ({}))
  const keysHydrated = useState('frameset-image-api-keys-hydrated', () => false)

  const provider = computed<ImageProvider>(() => {
    const raw = stored.value.provider
    if (typeof raw === 'string' && isImageProvider(raw)) return raw
    return stored.value.endpoint ? 'openai' : 'gemini'
  })
  const profiles = computed(() => stored.value.profiles ?? (stored.value.endpoint
    ? { openai: { endpoint: stored.value.endpoint, model: stored.value.model ?? '' } } : {}))
  const transfer = computed(() => stored.value.transfer ?? 'url')
  const proxy = computed(() => stored.value.proxy ?? false)
  const keyPersistence = computed<ImageApiKeyPersistence>(() => stored.value.keyPersistence === 'memory' ? 'memory' : 'session')

  // 与 useLocalStorage({ initOnMounted: true }) 保持水合时序一致，避免 SSR 与首屏客户端水合不匹配。
  onMounted(() => {
    if (keysHydrated.value) return
    keysHydrated.value = true
    const initialMode = readInitialPersistence()
    if (initialMode === 'memory') {
      writeSessionKeys({}, 'memory')
    } else {
      const restored = readSessionKeys()
      if (Object.keys(restored).length) keys.value = { ...restored, ...keys.value }
      else if (Object.keys(keys.value).length) writeSessionKeys(keys.value, 'session')
    }
  })

  /** 当前会话内已填写密钥的服务商数量 */
  const savedKeyCount = computed(() =>
    Object.values(keys.value).filter(entry => typeof entry?.key === 'string' && Boolean(entry.key.trim())).length,
  )

  /** 按服务商与接口地址匹配读取当前会话内的 API 密钥（切换地址后不会误用旧密钥） */
  function keyFor(type: ImageProvider, endpoint: string) {
    const config = keys.value[type]
    return config?.endpoint === endpoint && typeof config.key === 'string' ? config.key : ''
  }

  /** 读取指定服务商的合并配置（用户自定义值覆盖内置默认值） */
  function profileFor(type: ImageProvider) {
    const fallback = isImageProvider(type) ? type : 'gemini'
    return { ...imageProviderDefault(fallback), ...profiles.value[fallback] }
  }

  /** 切换密钥暂存策略：切为纯内存模式时立即清除 sessionStorage 中的残留副本 */
  function setKeyPersistence(mode: ImageApiKeyPersistence) {
    stored.value = { ...stored.value, keyPersistence: mode }
    writeSessionKeys(keys.value, mode)
  }

  /** 清除指定服务商的已存 API 密钥 */
  function clearKey(type: ImageProvider) {
    if (!keys.value[type]) return
    const nextKeys: StoredKeys = { ...keys.value }
    delete nextKeys[type]
    keys.value = nextKeys
    writeSessionKeys(nextKeys, keyPersistence.value)
  }

  /** 一键彻底清空当前标签页内存与 sessionStorage 中的全部 API 密钥 */
  function clearAllKeys() {
    keys.value = {}
    writeSessionKeys({}, 'memory')
  }

  /** 保存当前服务商配置到 localStorage，并按暂存策略保存密钥（绝不写入 localStorage） */
  function save(
    type: ImageProvider,
    profile: ImageApiProfile,
    key: string,
    imageTransfer: ImageTransfer,
    useProxy: boolean,
    persistence?: ImageApiKeyPersistence,
  ) {
    const mode = persistence ?? keyPersistence.value
    stored.value = {
      provider: type,
      profiles: { ...profiles.value, [type]: profile },
      transfer: imageTransfer,
      proxy: useProxy,
      keyPersistence: mode,
    }
    const nextKeys: StoredKeys = { ...keys.value }
    if (key) nextKeys[type] = { endpoint: profile.endpoint, key }
    else delete nextKeys[type]
    keys.value = nextKeys
    writeSessionKeys(nextKeys, mode)
  }

  const saved = computed(() => ({
    ...profileFor(provider.value),
    provider: provider.value,
    transfer: transfer.value,
    proxy: proxy.value,
    keyPersistence: keyPersistence.value,
    configured: !!profiles.value[provider.value],
  }))

  return {
    saved,
    provider,
    transfer,
    proxy,
    keyPersistence,
    profiles,
    savedKeyCount,
    keyFor,
    profileFor,
    setKeyPersistence,
    clearKey,
    clearAllKeys,
    save,
  }
}

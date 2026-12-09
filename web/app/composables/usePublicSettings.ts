import type { PublicSystemSettings } from '~/types/settings'

const defaultPublicSettings: PublicSystemSettings = {
  loginCaptchaAdmin: false,
  loginCaptchaUser: false,
  feedbackEnabled: true,
  promptOptimizeEnabled: false,
}

/**
 * 公开系统配置开关 Composable。
 * 读取 `/api/v1/settings/public` 供前后台登录页滑块开关与问题反馈入口实时响应后台全局配置变更。
 */
export function usePublicSettings() {
  const settings = useState<PublicSystemSettings>('public-system-settings', () => ({ ...defaultPublicSettings }))
  const loaded = useState('public-system-settings-loaded', () => false)
  const loading = useState('public-system-settings-loading', () => false)

  /** 从后端拉取最新公开系统配置开关（禁止缓存，确保后台修改即刻生效） */
  async function refresh() {
    if (loading.value) return settings.value
    loading.value = true
    try {
      const data = await $fetch<PublicSystemSettings>('/api/v1/settings/public', { retry: 0, cache: 'no-store' })
      settings.value = {
        loginCaptchaAdmin: data.loginCaptchaAdmin === true,
        loginCaptchaUser: data.loginCaptchaUser === true,
        feedbackEnabled: data.feedbackEnabled !== false,
        promptOptimizeEnabled: data.promptOptimizeEnabled === true,
      }
      loaded.value = true
    } catch {
      // 兜底保留上次或默认开关，避免网络抖动阻断页面渲染。
    } finally {
      loading.value = false
    }
    return settings.value
  }

  /** 若尚未加载过则触发一次拉取 */
  function ensureLoaded() {
    if (!loaded.value && !loading.value) return refresh()
    return Promise.resolve(settings.value)
  }

  return {
    settings: readonly(settings),
    loaded: readonly(loaded),
    loading: readonly(loading),
    refresh,
    ensureLoaded,
  }
}

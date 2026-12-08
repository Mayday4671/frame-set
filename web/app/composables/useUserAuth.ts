export interface UserIdentity {
  id: number
  email: string
  passwordLogin: boolean
  googleLogin: boolean
  displayName: string
  bio: string
  avatarUrl: string | null
}

interface UserSession {
  user: UserIdentity | null
  googleEnabled: boolean
}

/**
 * 前台用户会话与认证操作 Composable（邮箱密码登录/注册、个人资料更新、CSRF 写请求封装）。
 */
export function useUserAuth() {
  const session = useState<UserSession | null>('user-session', () => null)
  const checkFailed = useState('user-session-check-failed', () => false)
  const sessionKnown = computed(() => session.value !== null)
  const user = computed(() => session.value?.user ?? null)
  const googleEnabled = computed(() => session.value?.googleEnabled === true)

  async function check() {
    checkFailed.value = false
    try {
      session.value = await $fetch<UserSession>('/api/account/session', { retry: 1, retryDelay: 250, timeout: 5000 })
    } catch (error) {
      checkFailed.value = true
      throw error
    }
  }

  async function mutate<T>(path: string, method: 'POST' | 'PUT' | 'DELETE', body?: object) {
    const { headerName, token } = await $fetch<{ headerName: string; token: string }>('/api/account/csrf', { retry: 0 })
    return await $fetch<T>(path, { method, body, headers: { [headerName]: token }, retry: 0 })
  }

  async function authenticate(mode: 'login' | 'register', email: string, password: string) {
    const identity = await mutate<UserIdentity>(`/api/account/${mode}`, 'POST', { email: email.trim(), password })
    session.value = { user: identity, googleEnabled: googleEnabled.value }
  }

  async function logout() {
    await mutate('/api/account/logout', 'POST')
    session.value = { user: null, googleEnabled: googleEnabled.value }
  }

  async function updateProfile(id: number, body: FormData) {
    const identity = await mutate<UserIdentity>(`/api/account/${id}/profile`, 'PUT', body)
    if (session.value?.user?.id === identity.id) {
      session.value = { ...session.value, user: identity }
    }
    return identity
  }

  return { user, sessionKnown, checkFailed: readonly(checkFailed), googleEnabled, check, mutate, authenticate, logout, updateProfile }
}

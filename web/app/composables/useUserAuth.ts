/** 当前已登录前台用户的公开资料与登录方式摘要 */
export interface UserIdentity {
  /** 用户主键 ID */
  id: number
  /** 归一化后的登录邮箱 */
  email: string
  /** 是否支持邮箱密码登录 */
  passwordLogin: boolean
  /** 是否已绑定 Google 账号 */
  googleLogin: boolean
  /** 展示昵称（未自定义时回退邮箱前缀） */
  displayName: string
  /** 个人简介 */
  bio: string
  /** 头像地址（自定义头像优先于 Google 头像） */
  avatarUrl: string | null
}

interface UserSession {
  user: UserIdentity | null
  googleEnabled: boolean
}

let pendingSessionCheck: Promise<void> | null = null

/**
 * 前台用户会话与认证操作 Composable（邮箱密码登录/注册、个人资料更新、CSRF 写请求封装）。
 * 通过递增代际号 `sessionEpoch` 防止慢速首屏探测响应覆盖已完成的登录/退出状态。
 */
export function useUserAuth() {
  const session = useState<UserSession | null>('user-session', () => null)
  const sessionEpoch = useState<number>('user-session-epoch', () => 0)
  const checkFailed = useState('user-session-check-failed', () => false)
  const sessionKnown = computed(() => session.value !== null)
  const user = computed(() => session.value?.user ?? null)
  const googleEnabled = computed(() => session.value?.googleEnabled === true)

  /** 拉取当前前台用户会话态及 Google 登录可用状态（并发去重且防过期响应覆盖新登录态） */
  async function check() {
    if (import.meta.client && pendingSessionCheck) return pendingSessionCheck
    const epoch = sessionEpoch.value
    checkFailed.value = false
    const run = (async () => {
      try {
        const fetched = await $fetch<UserSession>('/api/account/session', { retry: 1, retryDelay: 250, timeout: 5000 })
        if (sessionEpoch.value === epoch) {
          session.value = fetched
        }
      } catch (error) {
        if (sessionEpoch.value === epoch) {
          checkFailed.value = true
        }
        throw error
      } finally {
        if (import.meta.client && pendingSessionCheck === run) {
          pendingSessionCheck = null
        }
      }
    })()
    if (import.meta.client) pendingSessionCheck = run
    return run
  }

  /** 先获取前台 CSRF Token 再发送写请求 */
  async function mutate<T>(
    path: string,
    method: 'POST' | 'PUT' | 'DELETE',
    body?: object,
    extraHeaders?: Record<string, string>,
  ) {
    const { headerName, token } = await $fetch<{ headerName: string; token: string }>('/api/account/csrf', { retry: 0 })
    return await $fetch<T>(path, { method, body, headers: { [headerName]: token, ...extraHeaders }, retry: 0 })
  }

  /** 执行邮箱密码登录或注册（可选附带滑块一次性验证凭证）并更新本地会话态 */
  async function authenticate(mode: 'login' | 'register', email: string, password: string, captchaTicket?: string) {
    const payload = captchaTicket ? { email: email.trim(), password, captchaTicket } : { email: email.trim(), password }
    const headers = captchaTicket ? { 'X-Captcha-Ticket': captchaTicket } : undefined
    const identity = await mutate<UserIdentity>(`/api/account/${mode}`, 'POST', payload, headers)
    sessionEpoch.value += 1
    checkFailed.value = false
    session.value = { user: identity, googleEnabled: googleEnabled.value }
  }

  /** 退出前台登录并清空会话态 */
  async function logout() {
    await mutate('/api/account/logout', 'POST')
    sessionEpoch.value += 1
    checkFailed.value = false
    session.value = { user: null, googleEnabled: googleEnabled.value }
  }

  /** 提交个人资料（昵称、简介、头像文件或移除标记）并刷新会话中的用户视图 */
  async function updateProfile(id: number, body: FormData) {
    const identity = await mutate<UserIdentity>(`/api/account/${id}/profile`, 'PUT', body)
    sessionEpoch.value += 1
    if (session.value?.user?.id === identity.id) {
      session.value = { ...session.value, user: identity }
    }
    return identity
  }

  return { user, sessionKnown, checkFailed: readonly(checkFailed), googleEnabled, check, mutate, authenticate, logout, updateProfile }
}

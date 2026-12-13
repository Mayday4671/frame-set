/**
 * 管理后台认证态与受保护写请求 Composable。
 * 统一处理身份探测（30 秒后台静默防抖）、CSRF 令牌获取以及写操作后关联只读缓存的精确失效。
 */
interface AdminIdentity {
  username: string
}

interface CsrfToken {
  headerName: string
  token: string
}

export function useAdminAuth() {
  const identity = useState<AdminIdentity | null>('admin-identity', () => null)
  const checkedAt = useState('admin-identity-checked-at', () => 0)
  const request = useRequestFetch()
  const cache = useAdminReadCache()

  /**
   * 校验当前管理员登录态；`background = true` 时 30 秒内跳过重复探测，且不因短暂网络波动清掉已有态。
   */
  async function check(background = false) {
    const previousIdentity = identity.value
    if (background && Date.now() - checkedAt.value < 30_000) return
    try {
      // 为代理的两次续期尝试留出时间，同时避免断网时一直占用保活请求。
      const verified = await request<AdminIdentity>('/api/admin/auth/me', { retry: 0, timeout: 30_000 })
      if (background && identity.value !== previousIdentity) return
      if (identity.value && identity.value.username !== verified.username) cache.invalidate()
      identity.value = verified
      checkedAt.value = Date.now()
    } catch (error) {
      if (background && identity.value !== previousIdentity) return
      if (adminRequestStatus(error) === 401 || !background) {
        identity.value = null
        checkedAt.value = 0
        cache.invalidate()
      }
      throw error
    }
  }

  /**
   * 发起需要 CSRF 校验的后台写请求，并在成功后按受影响业务域自动失效客户端只读缓存。
   */
  async function mutate<T>(
    path: string,
    method: 'POST' | 'PUT' | 'PATCH' | 'DELETE',
    body?: URLSearchParams | FormData | object,
    extraHeaders?: Record<string, string>,
  ) {
    const { headerName, token } = await request<CsrfToken>('/api/admin/auth/csrf', { retry: 0 })
    const result = await request<T>(path, {
      method,
      headers: { [headerName]: token, ...extraHeaders },
      body,
      retry: 0,
    })
    if (path.startsWith('/api/admin/auth/')) cache.invalidate()
    else if (path === '/api/admin/imports') {
      cache.invalidate('/api/admin/imports', '/api/admin/cases', '/api/admin/overview/trend', '/api/admin/dictionaries',
        '/api/admin/categories', '/api/admin/case-sources', '/api/admin/case-models', '/api/admin/case-tags')
    } else if (path.startsWith('/api/admin/dictionaries/')) {
      cache.invalidate('/api/admin/dictionaries', '/api/admin/cases', '/api/admin/categories', '/api/admin/case-sources',
        '/api/admin/case-models', '/api/admin/case-tags', '/api/admin/imports')
    } else {
      const section = path.split(/[/?#]/)[3]
      if (section === 'cases') cache.invalidate('/api/admin/cases', '/api/admin/dictionaries', '/api/admin/case-sources',
        '/api/admin/case-models', '/api/admin/case-tags',
        '/api/admin/overview', '/api/admin/feedback')
      else if (section === 'users' || section === 'feedback' || section === 'references' || section === 'settings') {
        cache.invalidate(`/api/admin/${section}`)
      }
    }
    return result
  }

  /** 提交管理员账号密码登录（可选附带滑块一次性验证凭证）并在内存中缓存当前用户名 */
  async function login(username: string, password: string, captchaTicket?: string) {
    const params = new URLSearchParams({ username, password })
    const headers = captchaTicket ? { 'X-Captcha-Ticket': captchaTicket } : undefined
    await mutate('/api/admin/auth/login', 'POST', params, headers)
    checkedAt.value = Date.now()
    identity.value = { username: username.trim() }
  }

  /** 退出后台登录并清空当前身份与只读缓存（若后端已过期返回 401 同样清理本地态） */
  async function logout() {
    try {
      await mutate('/api/admin/auth/logout', 'POST')
    } catch (error) {
      if (adminRequestStatus(error) !== 401) throw error
    } finally {
      identity.value = null
      checkedAt.value = 0
      cache.invalidate()
    }
  }

  return { identity: readonly(identity), check, login, logout, mutate }
}

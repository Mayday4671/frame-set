interface AdminIdentity {
  username: string
}

interface CsrfToken {
  headerName: string
  token: string
}

export function useAdminAuth() {
  const identity = useState<AdminIdentity | null>('admin-identity', () => null)
  const request = useRequestFetch()

  async function check() {
    identity.value = null
    identity.value = await request<AdminIdentity>('/api/admin/auth/me', { retry: 0 })
  }

  async function mutate<T>(path: string, method: 'POST' | 'PUT', body?: URLSearchParams | FormData | object) {
    const { headerName, token } = await request<CsrfToken>('/api/admin/auth/csrf', { retry: 0 })
    return request<T>(path, {
      method,
      headers: { [headerName]: token },
      body,
      retry: 0,
    })
  }

  async function login(username: string, password: string) {
    await mutate('/api/admin/auth/login', 'POST', new URLSearchParams({ username, password }))
  }

  async function logout() {
    await mutate('/api/admin/auth/logout', 'POST')
    identity.value = null
  }

  return { identity: readonly(identity), check, login, logout, mutate }
}

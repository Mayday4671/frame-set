import type { H3Event } from 'h3'

const accessCookie = 'FRAMESET_ADMIN_ACCESS'
const refreshCookie = 'FRAMESET_ADMIN_REFRESH'
const csrfCookie = 'FRAMESET_ADMIN_CSRF'
const authCookies = new Set([accessCookie, refreshCookie, csrfCookie])
const pendingRenewals = new Map<string, Promise<string[]>>()

class RenewalResponseError extends Error {
  constructor(message: string, readonly retryable = false) {
    super(message)
  }
}

function accessExpiresSoon(access: string | undefined) {
  if (!access) return true
  const segments = access.split('.')
  if (segments.length !== 3 || segments.some(segment => !segment)) return true
  try {
    // This only schedules renewal. Spring Security validates the JWT for every protected request.
    const payload = atob(segments[1]!.replace(/-/g, '+').replace(/_/g, '/'))
    const claims = JSON.parse(payload) as { exp?: number } | null
    return typeof claims?.exp !== 'number' || claims.exp * 1000 <= Date.now() + 5000
  } catch {
    return true
  }
}

function cookieName(cookie: string) {
  return cookie.split('=', 1)[0]!.trim()
}

function mergeAdminCookies(incoming: string, issued: string[]) {
  const replacements = new Map(issued.map(cookie => [cookieName(cookie), cookie.split(';', 1)[0]!]))
  const retained = incoming.split(';').map(cookie => cookie.trim())
    .filter(cookie => cookie && !replacements.has(cookieName(cookie)))
  return [...retained, ...replacements.values()].join('; ')
}

function responseAuthCookies(response: Response) {
  return response.headers.getSetCookie().filter(cookie => authCookies.has(cookieName(cookie)))
}

async function refreshOnce(base: string, cookie: string, signal: AbortSignal) {
  const csrfResponse = await fetch(new URL('/api/admin/auth/csrf', base), {
    headers: { cookie }, redirect: 'manual', signal,
  })
  if (!csrfResponse.ok) {
    throw new RenewalResponseError(`CSRF request returned HTTP ${csrfResponse.status}`, csrfResponse.status >= 500)
  }
  const csrf = await csrfResponse.json() as { headerName?: string; token?: string } | null
  if (csrf?.headerName !== 'X-XSRF-TOKEN' || typeof csrf.token !== 'string' || !csrf.token) {
    throw new RenewalResponseError('Invalid CSRF response')
  }
  const csrfCookies = responseAuthCookies(csrfResponse).filter(cookie => cookieName(cookie) === csrfCookie)
  const refreshResponse = await fetch(new URL('/api/admin/auth/refresh', base), {
    method: 'POST', redirect: 'manual', signal,
    headers: { cookie: mergeAdminCookies(cookie, csrfCookies), [csrf.headerName]: csrf.token },
  })
  if (refreshResponse.status === 401) return []
  if (refreshResponse.status !== 204) {
    const status = refreshResponse.status
    throw new RenewalResponseError(`Refresh request returned HTTP ${status}`, status === 403 || status >= 500)
  }
  const refreshed = responseAuthCookies(refreshResponse)
  const names = new Set(refreshed.map(cookieName))
  if (!names.has(accessCookie) || !names.has(refreshCookie)) {
    throw new RenewalResponseError('Refresh response did not issue both token cookies')
  }
  return [...csrfCookies.filter(cookie => !names.has(cookieName(cookie))), ...refreshed]
}

async function exchangeRefreshToken(base: string, cookie: string) {
  // Spring returns the same successor token when a refresh is repeated within its rotation grace period.
  for (const timeout of [8_000, 12_000]) {
    try {
      return await refreshOnce(base, cookie, AbortSignal.timeout(timeout))
    } catch (error) {
      const reason = error instanceof RenewalResponseError ? error.message : error instanceof Error ? error.name : 'Unknown error'
      console.warn(`[admin] Session renewal failed (${timeout} ms budget): ${reason}`)
      if (error instanceof RenewalResponseError && !error.retryable) break
    }
  }
  throw createError({ statusCode: 503, statusMessage: 'Admin token renewal unavailable' })
}

export async function renewAdminCookies(event: H3Event, base: string) {
  const refresh = getCookie(event, refreshCookie)
  if (!refresh || !accessExpiresSoon(getCookie(event, accessCookie))) return []

  const cookie = getRequestHeader(event, 'cookie') ?? ''
  const key = JSON.stringify([base, refresh, getCookie(event, csrfCookie)])
  let pending = pendingRenewals.get(key)
  if (!pending) {
    if (pendingRenewals.size < 128) {
      pending = exchangeRefreshToken(base, cookie).finally(() => pendingRenewals.delete(key))
      pendingRenewals.set(key, pending)
    } else {
      pending = exchangeRefreshToken(base, cookie)
    }
  }

  const issued = await pending
  if (!issued.length) {
    event.context.adminRenewal = 'rejected'
    return issued
  }
  const updated = mergeAdminCookies(cookie, issued)
  // H3's proxy uses the Node headers. Nuxt's SSR fetches use the normalized Headers object.
  event.node.req.headers.cookie = updated
  event.headers.set('cookie', updated)
  for (const value of issued) appendResponseHeader(event, 'set-cookie', value)
  return issued
}

export function preserveAdminRenewalCookies(event: H3Event, response: Response, issued: string[]) {
  const upstreamCookies = response.headers.getSetCookie()
  if (!upstreamCookies.length) return
  const names = new Set(upstreamCookies.map(cookieName))
  for (const cookie of issued) {
    if (!names.has(cookieName(cookie))) appendResponseHeader(event, 'set-cookie', cookie)
  }
}

/** 在代理请求前续期管理员会话，合并并回传更新后的认证信息。 */
import type { H3Event } from 'h3'

/** 后台认证相关 Cookie 名称定义 */
const accessCookie = 'FRAMESET_ADMIN_ACCESS'
const refreshCookie = 'FRAMESET_ADMIN_REFRESH'
const csrfCookie = 'FRAMESET_ADMIN_CSRF'
const authCookies = new Set([accessCookie, refreshCookie, csrfCookie])
/** 按 Refresh Token 去重同进程内并发续期请求，避免瞬时多请求重复冲击后端刷新接口 */
const pendingRenewals = new Map<string, Promise<string[]>>()

class RenewalResponseError extends Error {
  constructor(message: string, readonly retryable = false) {
    super(message)
  }
}

/**
 * 解析 JWT payload 的 exp 字段，判断 Access Token 是否已过期或在 5 秒内即将过期。
 * 仅用于决定是否触发续期，真正的签名与权限校验仍由 Spring Security 完成。
 */
function accessExpiresSoon(access: string | undefined) {
  if (!access) return true
  const segments = access.split('.')
  if (segments.length !== 3 || segments.some(segment => !segment)) return true
  try {
    const payload = atob(segments[1]!.replace(/-/g, '+').replace(/_/g, '/'))
    const claims = JSON.parse(payload) as { exp?: number } | null
    return typeof claims?.exp !== 'number' || claims.exp * 1000 <= Date.now() + 5000
  } catch {
    return true
  }
}

/** 提取 Cookie 键值对中的名称部分 */
function cookieName(cookie: string) {
  return cookie.split('=', 1)[0]!.trim()
}

/** 仅保留发往后台认证端点所需的 3 个后台 Cookie，避免把前台 JSESSIONID 等无关 Cookie 透传给后台刷新接口 */
function filterAdminCookies(incoming: string) {
  return incoming.split(';').map(cookie => cookie.trim())
    .filter(cookie => cookie && authCookies.has(cookieName(cookie)))
    .join('; ')
}

/** 校验 Refresh Token Cookie 基本格式，拦截恶意畸形伪造值触发多余的上游续期请求 */
const refreshTokenFormat = /^[A-Za-z0-9._~-]{16,512}$/

/** 用新签发的认证 Cookie 覆盖原始请求 Cookie 串中的同名项 */
function mergeAdminCookies(incoming: string, issued: string[]) {
  const replacements = new Map(issued.map(cookie => [cookieName(cookie), cookie.split(';', 1)[0]!]))
  const retained = incoming.split(';').map(cookie => cookie.trim())
    .filter(cookie => cookie && !replacements.has(cookieName(cookie)))
  return [...retained, ...replacements.values()].join('; ')
}

/** 从上游响应的 Set-Cookie 列表中仅筛选后台认证相关的 Cookie */
function responseAuthCookies(response: Response) {
  return response.headers.getSetCookie().filter(cookie => authCookies.has(cookieName(cookie)))
}

/** 执行单次 CSRF + Refresh 请求，换取新的后台双令牌 Set-Cookie 列表 */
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

/**
 * 执行两阶段后台令牌续期（先拉取 CSRF Token，再带 Refresh Cookie 调用 /api/admin/auth/refresh），
 * 最多尝试两次（8 秒 / 12 秒预算），利用后端 15 秒刷新宽限期保证重试安全。
 */
async function exchangeRefreshToken(base: string, cookie: string) {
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

/**
 * 当请求携带 Refresh Cookie 且 Access Cookie 缺失或即将过期时，静默换发新令牌并同步回写请求头与响应 Set-Cookie。
 */
export async function renewAdminCookies(event: H3Event, base: string) {
  const refresh = getCookie(event, refreshCookie)
  if (!refresh || !refreshTokenFormat.test(refresh) || !accessExpiresSoon(getCookie(event, accessCookie))) return []

  const incomingCookie = getRequestHeader(event, 'cookie') ?? ''
  const adminOnlyCookie = filterAdminCookies(incomingCookie)
  const key = JSON.stringify([base, refresh, getCookie(event, csrfCookie)])
  let pending = pendingRenewals.get(key)
  if (!pending) {
    if (pendingRenewals.size >= 128) {
      // 并发续期请求已达硬上限，跳过前置静默续期防止未鉴权伪造 Cookie 放大上游压力。
      return []
    }
    pending = exchangeRefreshToken(base, adminOnlyCookie).finally(() => pendingRenewals.delete(key))
    pendingRenewals.set(key, pending)
  }

  const issued = await pending
  if (!issued.length) {
    event.context.adminRenewal = 'rejected'
    return issued
  }
  const updated = mergeAdminCookies(incomingCookie, issued)
  // 同步更新 Node 原始请求头（供 proxyRequest 转发）与标准 Headers（供 Nuxt SSR $fetch 使用）。
  event.node.req.headers.cookie = updated
  event.headers.set('cookie', updated)
  for (const value of issued) appendResponseHeader(event, 'set-cookie', value)
  return issued
}

/**
 * 代理响应若覆盖了 Set-Cookie 头，补回本次续期签发但上游业务接口未下发的认证 Cookie。
 */
export function preserveAdminRenewalCookies(event: H3Event, response: Response, issued: string[]) {
  const upstreamCookies = response.headers.getSetCookie()
  if (!upstreamCookies.length) return
  const names = new Set(upstreamCookies.map(cookieName))
  for (const cookie of issued) {
    if (!names.has(cookieName(cookie))) appendResponseHeader(event, 'set-cookie', cookie)
  }
}

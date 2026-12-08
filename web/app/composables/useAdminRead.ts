import type { NuxtApp } from '#app'
import type { MaybeRefOrGetter } from 'vue'

type Query = Record<string, MaybeRefOrGetter<string | number | boolean | null | undefined>>
type CachedRead = { value?: unknown; until: number; pending?: Promise<unknown>; controller?: AbortController }

/** 客户端后台只读接口缓存有效期（45 秒）与最大条目数（LRU 淘汰） */
const cacheLifetime = 45_000
const cacheLimit = 40
const keyPrefix = 'admin-read:'
const clientCaches = new WeakMap<NuxtApp, Map<string, CachedRead>>()

/** 将查询参数按键名排序并过滤空值，生成稳定的缓存键 URL */
function requestUrl(path: string, query?: MaybeRefOrGetter<Query>) {
  const entries = Object.entries(query ? toValue(query) : {}).sort(([left], [right]) => left.localeCompare(right))
  const params = new URLSearchParams()
  for (const [key, item] of entries) {
    const value = toValue(item)
    if (value != null && value !== '') params.set(key, String(value))
  }
  const suffix = params.toString()
  return suffix ? `${path}?${suffix}` : path
}

/**
 * 后台客户端只读请求缓存管理器（按 NuxtApp 实例隔离）：支持并发请求去重、悬停预取与按前缀失效并中止在途请求。
 */
export function useAdminReadCache() {
  const app = useNuxtApp()
  const request = useRequestFetch()
  let cache = import.meta.client ? clientCaches.get(app) : undefined
  if (import.meta.client && !cache) {
    cache = new Map()
    clientCaches.set(app, cache)
  }

  function remember(url: string, entry: CachedRead) {
    if (!cache) return
    cache.delete(url)
    cache.set(url, entry)
    if (cache.size > cacheLimit) {
      for (const [key, item] of cache) {
        if (cache.size <= cacheLimit) break
        if (!item.pending) cache.delete(key)
      }
    }
  }

  function cached<T>(url: string) {
    const item = cache?.get(url)
    return item && item.until > Date.now() ? item.value as T : undefined
  }

  function read<T>(url: string, priority?: 'low', signal?: AbortSignal): Promise<T> {
    const activeCache = cache
    if (!activeCache) return request<T>(url, { retry: 0, timeout: 25_000, signal })
    const value = cached<T>(url)
    if (value !== undefined) return Promise.resolve(value)
    const pending = activeCache.get(url)?.pending
    if (pending) return pending as Promise<T>

    const controller = new AbortController()
    const entry: CachedRead = { until: 0, controller }
    const result = request<T>(url, { retry: 0, timeout: 25_000, signal: controller.signal, priority })
      .then((data) => {
        if (activeCache.get(url) === entry) remember(url, { value: data, until: Date.now() + cacheLifetime })
        return data
      }, (error: unknown) => {
        if (activeCache.get(url) === entry) activeCache.delete(url)
        throw error
      })
    entry.pending = result
    remember(url, entry)
    return result
  }

  function prefetch(path: string, query?: Query) {
    if (cache) void read(requestUrl(path, query), 'low').catch(() => {})
  }

  function invalidate(...paths: string[]) {
    if (!cache) return
    for (const [url, entry] of cache) {
      if (!paths.length || paths.some(path => url === path || url.startsWith(`${path}?`) || url.startsWith(`${path}/`))) {
        cache.delete(url)
        entry.controller?.abort()
      }
    }
    if (!paths.length) app.runWithContext(() => clearNuxtData(key => key.startsWith(keyPrefix)))
  }

  function hydrate<T>(key: string) {
    const url = key.slice(keyPrefix.length)
    const data = app.isHydrating ? app.payload.data[key] as T | undefined : cached<T>(url)
    if (app.isHydrating && data !== undefined) remember(url, { value: data, until: Date.now() + cacheLifetime })
    return data
  }

  return { cached: hydrate, invalidate, prefetch, read }
}

/**
 * 带 45 秒短期缓存与主动刷新的后台只读数据加载 Hook。
 */
export function useAdminRead<T>(path: string, query?: MaybeRefOrGetter<Query>) {
  const cache = useAdminReadCache()
  const url = computed(() => requestUrl(path, query))
  const key = computed(() => keyPrefix + url.value)
  const state = useLazyAsyncData(key, (_app, { signal }) => cache.read<T>(url.value, undefined, signal), {
    getCachedData: (key, _app, { cause }) => cause.startsWith('refresh:') ? undefined : cache.cached<T>(key),
  })
  function refresh() {
    cache.invalidate(url.value)
    return state.refresh()
  }
  return { data: state.data, error: state.error, status: state.status, refresh }
}

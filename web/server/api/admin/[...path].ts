import { preserveAdminRenewalCookies, renewAdminCookies } from '../../utils/adminSessionRenewal'

const explicitAuthEndpoints = new Set(['csrf', 'login', 'refresh', 'logout'].map(action => `/api/admin/auth/${action}`))

export default defineEventHandler(async (event) => {
  const { pathname, search } = getRequestURL(event)
  const { catalogApiBase } = useRuntimeConfig(event)
  const upstream = new URL(catalogApiBase)
  upstream.pathname = pathname
  upstream.search = search
  setResponseHeader(event, 'cache-control', 'no-store')
  // Renew before forwarding request bodies, so imports and other writes are submitted once.
  const issued = explicitAuthEndpoints.has(pathname.replace(/\/+$/, '')) ? [] : await renewAdminCookies(event, catalogApiBase)
  return proxyRequest(event, upstream.toString(), {
    fetchOptions: { redirect: 'manual' },
    onResponse: (event, response) => {
      setResponseHeader(event, 'cache-control', 'no-store')
      preserveAdminRenewalCookies(event, response, issued)
    },
  })
})

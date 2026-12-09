import tailwindcss from '@tailwindcss/vite'

const isDev = process.env.NODE_ENV !== 'production'
const contentSecurityPolicy = [
  "default-src 'self'",
  "base-uri 'self'",
  "form-action 'self'",
  "frame-ancestors 'none'",
  "object-src 'none'",
  "script-src 'self' 'unsafe-inline'",
  "style-src 'self' 'unsafe-inline'",
  "img-src 'self' data: blob: https: http://127.0.0.1:* http://localhost:* http://[::1]:*",
  "font-src 'self' data:",
  `connect-src 'self' https: http://127.0.0.1:* http://localhost:* http://[::1]:*${isDev ? ' ws://127.0.0.1:* ws://localhost:* ws://[::1]:*' : ''}`,
].join('; ')

export default defineNuxtConfig({
  compatibilityDate: '2026-12-02',
  css: ['~/assets/css/main.css', '~/assets/css/admin-workspace.css', '~/assets/css/reference-gallery.css'],
  vite: { plugins: [tailwindcss()] },
  hooks: {
    'pages:extend'(pages) {
      const cases = pages.find(page => page.name === 'admin-cases')
      if (!cases) return

      // Separate route records let users switch sections while sharing the list and editor components.
      pages.push({
        ...cases,
        name: 'admin-prompts',
        path: '/admin/prompts',
        children: cases.children?.map(page => ({
          ...page,
          name: page.name?.replace(/^admin-cases-/, 'admin-prompts-'),
        })),
      })
    },
  },
  runtimeConfig: {
    catalogApiBase: 'http://127.0.0.1:8080',
    trustedProxyHops: 0,
  },
  routeRules: {
    '/**': {
      headers: {
        'content-security-policy': contentSecurityPolicy,
        'x-frame-options': 'DENY',
        'x-content-type-options': 'nosniff',
        'referrer-policy': 'strict-origin-when-cross-origin',
        'permissions-policy': 'camera=(), microphone=(), geolocation=()',
      },
    },
    '/account': { headers: { 'cache-control': 'no-store' } },
    '/api-settings': { headers: { 'cache-control': 'no-store' } },
    '/references/studio': { headers: { 'cache-control': 'no-store' } },
    '/admin/**': { headers: { 'cache-control': 'no-store' } },
    '/admin': { headers: { 'cache-control': 'no-store' } },
  },
  app: {
    head: {
      htmlAttrs: { lang: 'zh-CN' },
      title: '帧集',
      titleTemplate: '%s · 帧集',
    },
  },
  devtools: { enabled: false },
  features: { devLogs: false },
})

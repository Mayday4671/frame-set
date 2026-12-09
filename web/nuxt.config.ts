import tailwindcss from '@tailwindcss/vite'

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
  },
  routeRules: {
    '/**': {
      headers: {
        'x-frame-options': 'DENY',
        'x-content-type-options': 'nosniff',
        'referrer-policy': 'strict-origin-when-cross-origin',
        'permissions-policy': 'camera=(), microphone=(), geolocation=()',
      },
    },
    '/account': { headers: { 'cache-control': 'no-store' } },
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

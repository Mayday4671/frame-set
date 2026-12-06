import tailwindcss from '@tailwindcss/vite'

export default defineNuxtConfig({
  compatibilityDate: '2026-12-02',
  css: ['~/assets/css/main.css', '~/assets/css/admin-workspace.css', '~/assets/css/reference-gallery.css'],
  vite: { plugins: [tailwindcss()] },
  runtimeConfig: {
    catalogApiBase: 'http://127.0.0.1:8080',
  },
  routeRules: {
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

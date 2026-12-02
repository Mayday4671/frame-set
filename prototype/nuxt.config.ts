import tailwindcss from '@tailwindcss/vite'
export default defineNuxtConfig({
  compatibilityDate: '2026-12-02',
  css: ['~/assets/css/main.css'],
  vite: { plugins: [tailwindcss()] },
  routeRules: { '/admin/**': { ssr:false } },
  app: { head: { htmlAttrs:{lang:'zh-CN'}, title:'帧集 · 图片提示词图库', link:[{rel:'stylesheet',href:'/layout.css'}], meta:[{name:'viewport',content:'width=device-width, initial-scale=1'},{name:'description',content:'浏览图片与对应提示词，收藏创作灵感。'}] } },
  devtools: { enabled:false }
})


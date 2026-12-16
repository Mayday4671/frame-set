<script setup lang="ts">
/** 返回来源页并打开账号弹窗，跳转前沿用前台主题。 */
definePageMeta({ layout: false })
usePageTheme('site')
useSeoMeta({ title: '账号', robots: 'noindex' })

const route = useRoute()
const { show } = useAccountDialog()

onMounted(async () => {
  let target = route.query.from === 'favorites' ? '/favorites' : '/'
  try {
    const saved = sessionStorage.getItem('frameset:google-return')
    sessionStorage.removeItem('frameset:google-return')
    const path = saved?.split(/[?#]/, 1)[0]
    if (saved && path && /^\/(?:explore|favorites|about|api-settings|prompts(?:\/[a-z0-9-]+)?|references(?:\/(?:pose|costume|portrait|studio))?|p\/[a-z0-9-]+)?$/.test(path)) {
      target = saved
    }
  } catch {
    // 浏览器本地存储不可用时仍正常跳转回图库页。
  }
  const error = typeof route.query.google === 'string' ? route.query.google : null
  await navigateTo(target, { replace: true })
  show(error)
})
</script>

<template>
  <p class="sr-only" role="status">正在打开账号弹窗…</p>
</template>

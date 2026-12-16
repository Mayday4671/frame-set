/** 布局和独立页面共用主题设置，前后台分别保存偏好，首次访问后台登录页默认使用暗色。 */
export function usePageTheme(scope: 'site' | 'admin') {
  const route = useRoute()
  const preference = useCookie<'light' | 'dark'>(`frameset-${scope}-theme`, {
    maxAge: 31_536_000,
    sameSite: 'lax',
  })
  const theme = computed<'light' | 'dark'>({
    get() {
      if (preference.value === 'dark' || preference.value === 'light') return preference.value
      return scope === 'admin' && route.path === '/admin/login' ? 'dark' : 'light'
    },
    set(value) { preference.value = value },
  })
  useHead(() => ({ htmlAttrs: { [`data-${scope}-theme`]: theme.value } }))
  return theme
}

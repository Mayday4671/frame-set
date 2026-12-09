/** 控制前台登录/账号设置弹窗开关与 Google OAuth 回调错误提示 */
export function useAccountDialog() {
  const open = useState('account-dialog-open', () => false)
  const googleError = useState<string | null>('account-dialog-google-error', () => null)

  /** 打开账号登录/资料弹窗，可选传入 Google OAuth 回调错误码 */
  function show(error: string | null = null) {
    googleError.value = error
    open.value = true
  }

  return { open, googleError, show }
}

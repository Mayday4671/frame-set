export function useAccountDialog() {
  const open = useState('account-dialog-open', () => false)
  const googleError = useState<string | null>('account-dialog-google-error', () => null)

  function show(error: string | null = null) {
    googleError.value = error
    open.value = true
  }

  return { open, googleError, show }
}

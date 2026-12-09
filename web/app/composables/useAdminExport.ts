import { useToastManager } from 'reka-ui'

/** 后台 CSV/ZIP 导出下载 Composable，防重复点击并在下载完成后释放 ObjectURL */
export function useAdminExport() {
  const { add: notify } = useToastManager()
  const exporting = ref(false)

  /** 请求后端流式导出接口并触发浏览器附件下载 */
  async function download(path: string, filename: string, query?: Record<string, string | undefined>) {
    if (exporting.value) return
    exporting.value = true
    try {
      const blob = await $fetch<Blob>(path, { query, responseType: 'blob', retry: 0 })
      const url = URL.createObjectURL(blob)
      const link = document.createElement('a')
      link.href = url
      link.download = filename
      link.click()
      window.setTimeout(() => URL.revokeObjectURL(url), 1000)
      notify({ status: 'success', title: '导出完成' })
    } catch (error) {
      notify({ status: 'error', title: adminErrorMessage(error, '导出失败，请刷新列表后重试。') })
    } finally {
      exporting.value = false
    }
  }

  return { download, exporting }
}

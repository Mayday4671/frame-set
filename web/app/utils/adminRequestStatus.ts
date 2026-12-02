export function adminRequestStatus(error: unknown) {
  if (error && typeof error === 'object' && 'statusCode' in error) {
    return error.statusCode
  }
}

export function adminErrorMessage(error: unknown, fallback = '操作未完成，请重试。') {
  if (adminRequestStatus(error) === 401) return '登录已失效，请重新登录后台。'
  if (adminRequestStatus(error) === 413) return '本批文件超过上传限制。'
  if (error && typeof error === 'object' && 'data' in error
      && error.data && typeof error.data === 'object' && 'detail' in error.data
      && typeof error.data.detail === 'string' && [400, 409].includes(Number(adminRequestStatus(error)))) {
    return error.data.detail
  }
  return fallback
}

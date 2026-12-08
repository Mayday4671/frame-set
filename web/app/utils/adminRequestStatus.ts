/** 从 Nuxt/ofetch 异常对象中安全提取 HTTP 状态码 */
export function adminRequestStatus(error: unknown) {
  if (error && typeof error === 'object' && 'statusCode' in error) {
    return error.statusCode
  }
}

/**
 * 将后台接口异常转换为面向运营人员的可读提示（透传后端 400/409 ProblemDetail 中的 detail 字段）。
 */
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

/** 后台表单远程图片输入源及尺寸探测状态 */
export interface AdminCaseImageSource {
  /** 远程图片 HTTPS 直链 */
  url: string
  /** 探测或填写的图片宽度字符串 */
  width: string
  /** 探测或填写的图片高度字符串 */
  height: string
  /** 是否正在通过浏览器加载探测尺寸 */
  reading: boolean
  /** 探测失败时的错误提示 */
  error: string
}

/** 通过离屏 Image 对象探测远程 HTTPS 图片的自然宽高，校验 8 秒超时与 2400 万像素上限 */
function readDimensions(url: string): Promise<{ width: number; height: number }> {
  return new Promise((resolve, reject) => {
    if (!URL.canParse(url) || new URL(url).protocol !== 'https:') {
      reject(new Error('请填写公开的 HTTPS 图片直链。'))
      return
    }
    const image = new Image()
    const timeout = window.setTimeout(() => fail('读取图片超时，请检查链接后重试。'), 8000)
    function finish() {
      window.clearTimeout(timeout)
      image.onload = null
      image.onerror = null
    }
    function fail(message: string) {
      finish()
      image.removeAttribute('src')
      reject(new Error(message))
    }
    image.referrerPolicy = 'no-referrer'
    image.onerror = () => fail('无法读取图片，请检查链接或改用可访问的图片。')
    image.onload = () => {
      const { naturalWidth: width, naturalHeight: height } = image
      if (!width || !height) return fail('无法读取此图片的宽高。')
      if (width > 8192 || height > 8192 || width * height > 24_000_000) {
        return fail('图片长边最多 8192 像素，总像素最多 2400 万。')
      }
      finish()
      resolve({ width, height })
    }
    image.src = url
  })
}

/**
 * 后台手动录入/编辑案例时探测远程 HTTPS 图片自然宽高的工具（单图 8 秒超时、像素上限 2400 万，并防并发覆盖）。
 */
export function useAdminCaseImageSize() {
  const pending = new WeakMap<AdminCaseImageSource, Promise<boolean>>()

  /** 重置指定图片条目的尺寸、错误与进行中的探测关联 */
  function reset(image: AdminCaseImageSource) {
    pending.delete(image)
    image.width = ''
    image.height = ''
    image.reading = false
    image.error = ''
  }

  /** 探测并回填远程图片宽高（同条目在途请求自动去重，重置后自动丢弃过期回调） */
  function read(image: AdminCaseImageSource) {
    if (image.width && image.height) return Promise.resolve(true)
    const existing = pending.get(image)
    if (existing) return existing
    if (!image.url.trim()) return Promise.resolve(false)
    image.reading = true
    image.error = ''
    const request = readDimensions(image.url.trim()).then(({ width, height }) => {
      if (pending.get(image) !== request) return false
      image.width = String(width)
      image.height = String(height)
      return true
    }, (error: Error) => {
      if (pending.get(image) === request) image.error = error.message
      return false
    }).finally(() => {
      if (pending.get(image) === request) {
        pending.delete(image)
        image.reading = false
      }
    })
    pending.set(image, request)
    return request
  }

  return { read, reset }
}

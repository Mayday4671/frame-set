export interface AdminCaseImageSource {
  url: string
  width: string
  height: string
  reading: boolean
  error: string
}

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

  function reset(image: AdminCaseImageSource) {
    pending.delete(image)
    image.width = ''
    image.height = ''
    image.reading = false
    image.error = ''
  }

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

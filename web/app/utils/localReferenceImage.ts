/** 合成台本地上传参考图数据结构（仅驻留浏览器内存，不上传站点服务器） */
export interface LocalReferenceUpload {
  /** Base64 Data URL（PNG / JPEG / WebP） */
  dataUrl: string
  /** 原始文件名（用于展示） */
  name: string
  /** 图片 MIME 类型 */
  mimeType: 'image/png' | 'image/jpeg' | 'image/webp'
  /** 图片原始像素宽（读取成功时填充） */
  width?: number
  /** 图片原始像素高（读取成功时填充） */
  height?: number
}

const ALLOWED_LOCAL_IMAGE_TYPES = new Set<LocalReferenceUpload['mimeType']>([
  'image/png',
  'image/jpeg',
  'image/webp',
])
const MAX_LOCAL_IMAGE_BYTES = 15 * 1024 * 1024

/**
 * 校验并读取用户选择的本地图片文件为内存 Data URL 与尺寸信息。
 * 仅允许 ≤ 15 MB 的 PNG、JPEG、WebP 图片，全程在浏览器本地完成不经过后端。
 */
export async function readLocalReferenceFile(file: File): Promise<LocalReferenceUpload> {
  const mime = file.type.toLowerCase() as LocalReferenceUpload['mimeType']
  if (!ALLOWED_LOCAL_IMAGE_TYPES.has(mime)) {
    throw new Error('仅支持上传 PNG、JPG 或 WebP 格式的图片。')
  }
  if (file.size > MAX_LOCAL_IMAGE_BYTES) {
    throw new Error('图片体积超过 15 MB 上限，请压缩后再上传。')
  }
  const dataUrl = await new Promise<string>((resolve, reject) => {
    const reader = new FileReader()
    reader.onload = () => resolve(String(reader.result ?? ''))
    reader.onerror = () => reject(new Error('本地图片读取失败，请重试。'))
    reader.readAsDataURL(file)
  })
  if (!dataUrl.startsWith('data:image/')) {
    throw new Error('本地图片解析失败，请重新选择文件。')
  }
  const dims = await new Promise<{ width?: number; height?: number }>((resolve) => {
    const img = new Image()
    img.onload = () => resolve({ width: img.naturalWidth || undefined, height: img.naturalHeight || undefined })
    img.onerror = () => resolve({})
    img.src = dataUrl
  })
  const cleanName = (file.name || '本地图片').replace(/\.[^.]+$/, '').trim() || '本地图片'
  return {
    dataUrl,
    name: cleanName.slice(0, 60),
    mimeType: mime,
    width: dims.width,
    height: dims.height,
  }
}

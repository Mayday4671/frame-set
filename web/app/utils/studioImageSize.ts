import type { GeneratedRoleImage } from './imageApi'

export interface StudioImageSize {
  width: number
  height: number
}

const aspects: Record<string, StudioImageSize> = {
  '9:20': { width: 9, height: 20 },
  '9:16': { width: 9, height: 16 },
  '2:3': { width: 2, height: 3 },
  '3:4': { width: 3, height: 4 },
  '4:5': { width: 4, height: 5 },
  '1:1': { width: 1, height: 1 },
  '4:3': { width: 4, height: 3 },
  '3:2': { width: 3, height: 2 },
  '16:9': { width: 16, height: 9 },
  '20:9': { width: 20, height: 9 },
}

export const studioAspectOptions = Object.keys(aspects).map(value => ({ value, label: value }))
export const studioResolutionPresets = [
  { shortEdge: 720, label: '720P' },
  { shortEdge: 1080, label: '1K' },
  { shortEdge: 1440, label: '2K' },
  { shortEdge: 2160, label: '4K' },
]

export function studioImageDimensions(aspect: string, shortEdge: number): StudioImageSize {
  const ratio = aspects[aspect] ?? aspects['9:20']!
  const scale = Math.round(shortEdge / Math.min(ratio.width, ratio.height))
  return { width: ratio.width * scale, height: ratio.height * scale }
}

export function closestStudioAspect(size: StudioImageSize, options: string[]) {
  const ratio = size.width / size.height
  function distance(aspect: string) {
    const [width, height] = aspect.split(':').map(Number)
    return Math.abs(Math.log(ratio * height! / width!))
  }
  return options.reduce((best, candidate) => distance(candidate) < distance(best) ? candidate : best, '1:1')
}

/** Scale an upstream request into its pixel budget while keeping the output aspect. */
export function limitStudioPixels(size: StudioImageSize, min: number, max: number): StudioImageSize {
  const pixels = size.width * size.height
  if (pixels >= min && pixels <= max) return size
  const round = pixels < min ? Math.ceil : Math.floor
  const scale = Math.sqrt((pixels < min ? min : max) / pixels)
  return { width: round(size.width * scale), height: round(size.height * scale) }
}

/** 生成历史只渲染小图，避免每个缩略图都解码一张高分辨率原图。 */
function historyThumbnail(image: HTMLImageElement | HTMLCanvasElement, width: number, height: number) {
  const canvas = document.createElement('canvas')
  const scale = Math.min(1, 128 / Math.min(width, height))
  canvas.width = Math.round(width * scale)
  canvas.height = Math.round(height * scale)
  const context = canvas.getContext('2d')
  if (!context) return
  context.drawImage(image, 0, 0, canvas.width, canvas.height)
  return canvas.toDataURL('image/webp', .85)
}

export type StudioImageResult = (GeneratedRoleImage & { thumbnail?: string })
  | { src: Blob; download: string; thumbnail: string }

/** Normalize the actual preview and downloadable file, preserving proportions with a centered crop. */
export async function fitStudioImage(result: GeneratedRoleImage, size: StudioImageSize, signal: AbortSignal, keepHistory = false): Promise<StudioImageResult> {
  signal.throwIfAborted()
  const image = new Image()
  image.referrerPolicy = 'no-referrer'
  if (!result.src.startsWith('data:')) image.crossOrigin = 'anonymous'
  const cancel = () => image.removeAttribute('src')
  signal.addEventListener('abort', cancel, { once: true })
  try {
    image.src = result.src
    await image.decode()
    signal.throwIfAborted()
    if (image.naturalWidth === size.width && image.naturalHeight === size.height) {
      return keepHistory ? { ...result, thumbnail: historyThumbnail(image, size.width, size.height) } : result
    }

    const canvas = document.createElement('canvas')
    canvas.width = size.width
    canvas.height = size.height
    const context = canvas.getContext('2d')
    if (!context) throw new Error('浏览器无法调整图片尺寸。')
    const scale = Math.max(size.width / image.naturalWidth, size.height / image.naturalHeight)
    const width = size.width / scale
    const height = size.height / scale
    context.imageSmoothingQuality = 'high'
    context.drawImage(image, (image.naturalWidth - width) / 2, (image.naturalHeight - height) / 2,
      width, height, 0, 0, size.width, size.height)
    const blob = await new Promise<Blob>((resolve, reject) => {
      canvas.toBlob(value => value ? resolve(value) : reject(new Error('无法导出调整后的图片。')), 'image/png')
    })
    signal.throwIfAborted()
    const download = `帧集-角色图-${size.width}x${size.height}.png`
    if (keepHistory) {
      const thumbnail = historyThumbnail(canvas, size.width, size.height)
      if (thumbnail) return { src: blob, thumbnail, download }
    }
    const src = await new Promise<string>((resolve, reject) => {
      const reader = new FileReader()
      reader.onload = () => resolve(String(reader.result))
      reader.onerror = () => reject(new Error('无法读取调整后的图片。'))
      reader.readAsDataURL(blob)
    })
    signal.throwIfAborted()
    return { src, download }
  } finally {
    signal.removeEventListener('abort', cancel)
  }
}

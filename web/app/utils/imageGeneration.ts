/** 适配各生图服务商的请求体、任务状态及返回图片。 */
import type { ImageApiProfile, ImageTransfer } from '#shared/utils/imageProviders'
import type { ReferenceLibrary } from '~/types/reference'
import { closestStudioAspect, limitStudioPixels, type StudioImageSize } from './studioImageSize'

/** 合成台参考图角色（支持可选主图/底图 + 人像/服装/姿势三槽） */
export type StudioReferenceRole = 'base' | ReferenceLibrary
/** 单张参与合成的参考图输入 */
interface ReferenceInput { library: StudioReferenceRole; url: string }
type GenerationConnection = ImageApiTransport & ImageApiProfile & { transfer: ImageTransfer; outputSize: StudioImageSize }
type StandardImageResponse = { data?: { url?: string; b64_json?: string }[] }
type PixAiTask = { id: string; status: string; outputs?: { mediaUrls?: string[] } }

const json = JSON.stringify
/** 异步任务轮询间隔（毫秒）与最大轮询次数（约 4.8 分钟超时兜底，防止异常任务无限挂起） */
const POLL_INTERVAL_MS = 1600
const MAX_POLL_ATTEMPTS = 180
const geminiAspects = ['1:1', '2:3', '3:2', '3:4', '4:3', '4:5', '5:4', '9:16', '16:9', '21:9']
const pixAiAspects = ['1:1', '2:3', '3:2', '3:4', '4:3', '3:5', '5:3', '9:16', '16:9', '1:3', '3:1']

/**
 * 轮询退避等待，支持监听 AbortSignal 立即中断定时等待。
 */
async function pause(signal: AbortSignal) {
  signal.throwIfAborted()
  await new Promise<void>((resolve, reject) => {
    const onAbort = () => {
      clearTimeout(timer)
      reject(signal.reason ?? new DOMException('Aborted', 'AbortError'))
    }
    const timer = setTimeout(() => {
      signal.removeEventListener('abort', onAbort)
      resolve()
    }, POLL_INTERVAL_MS)
    signal.addEventListener('abort', onAbort, { once: true })
  })
}

function fileExtension(blob: Blob) {
  return blob.type === 'image/jpeg' ? 'jpg' : blob.type.slice(6)
}

// 仅标注读取素材的错误，保留后续上传、生图和取消操作各自的错误语义。
async function readReference<T>(role: StudioReferenceRole, request: Promise<T>): Promise<T> {
  try {
    return await request
  } catch (error) {
    if (error instanceof DOMException && error.name === 'AbortError') throw error
    const label = role === 'base' ? '主图' : getReferenceLibrary(role).short + '参考图'
    const reason = error instanceof TypeError ? '无法连接图片服务，请检查网络或上传本地图片。'
      : error instanceof Error && !(error instanceof DOMException) ? error.message : '请重新选择素材。'
    throw new Error(`${label}读取失败，${reason}`, { cause: error })
  }
}

/**
 * 校验并解析 ComfyUI 导出的 API 格式工作流 JSON（须为非空节点映射且每节点含 `class_type` 与 `inputs`）。
 */
export function parseComfyWorkflow(source: string): Record<string, { class_type: string; inputs: Record<string, unknown> }> {
  try {
    const graph = JSON.parse(source)
    if (graph && typeof graph === 'object' && !Array.isArray(graph)
      && Object.values(graph).length > 0
      && Object.values(graph).every(node => node && typeof node === 'object' && 'class_type' in node && 'inputs' in node)) {
      return graph
    }
  } catch {
    // 设置页校验与合成台执行复用同一提示文案。
  }
  throw new Error('请导入 ComfyUI 导出的 API 格式工作流。')
}

/**
 * 本地 ComfyUI 生图流程：上传参考图 → 替换工作流中的 `{{prompt}}` 与 `{{*_image}}` 占位符 → 提交并轮询 `/history`。
 */
async function generateComfy(config: GenerationConnection, prompt: string, references: ReferenceInput[]) {
  let graph = json(parseComfyWorkflow(config.workflow ?? ''))
  const replacements = references.map(({ library, url }) => ({ token: json('{{' + library + '_image}}'), url, library }))
  if (!graph.includes(json('{{prompt}}')) || replacements.some(ref => !graph.includes(ref.token))) {
    throw new Error('工作流需要 {{prompt}} 和已选图对应的 {{base_image}}、{{pose_image}}、{{costume_image}} 或 {{portrait_image}} 占位符。')
  }
  const files = await Promise.all(replacements.map(async ref => {
    const blob = await readReference(ref.library, referenceImageBlob(ref.url, config.signal))
    const body = new FormData()
    body.set('image', blob, 'frameset-' + crypto.randomUUID() + '.' + fileExtension(blob))
    const file = await requestImageApi<{ name: string; subfolder?: string }>(config, config.endpoint + '/upload/image', body)
    return { token: ref.token, filename: [file.subfolder, file.name].filter(Boolean).join('/') }
  }))
  for (const file of files) graph = graph.replaceAll(file.token, () => json(file.filename))
  graph = graph.replaceAll(json('{{width}}'), String(config.outputSize.width))
    .replaceAll(json('{{height}}'), String(config.outputSize.height))
    .replaceAll(json('{{prompt}}'), () => json(prompt))
  const task = await requestImageApi<{ prompt_id?: string }>(config, config.endpoint + '/prompt', json({ prompt: JSON.parse(graph) }))
  if (!task.prompt_id) throw new Error('ComfyUI 没有返回任务编号。')
  for (let attempt = 0; attempt < MAX_POLL_ATTEMPTS; attempt++) {
    await pause(config.signal)
    type History = { status?: { status_str?: string }; outputs?: Record<string, { images?: { filename: string; subfolder?: string; type?: string }[] }> }
    const history = await requestImageApi<Record<string, History>>(config, config.endpoint + '/history/' + encodeURIComponent(task.prompt_id))
    const item = history[task.prompt_id]
    if (!item) continue
    if (item.status?.status_str === 'error') throw new Error('ComfyUI 工作流执行失败，请查看本地运行日志。')
    const image = Object.values(item.outputs ?? {}).flatMap(output => output.images ?? [])[0]
    if (!image) throw new Error('工作流已结束，请检查是否包含保存图片节点。')
    const query = new URLSearchParams({ filename: image.filename, subfolder: image.subfolder ?? '', type: image.type ?? 'output' })
    return imageEditResult({ data: [{ url: config.endpoint + '/view?' + query }] })
  }
  throw new Error('ComfyUI 任务等待超时，请检查本地运行状态后重试。')
}

/**
 * PixAI 多参考图生图流程：上传参考图获取 mediaId → 创建 Tsubaki.3 异步任务 → 轮询 `/task/{id}` 直至完成。
 */
async function generatePixAi(config: GenerationConnection, prompt: string, references: ReferenceInput[]) {
  if (config.model !== '2024383379556065549') throw new Error('PixAI 参考图生成请选择支持多图的 Tsubaki.3。')
  const mediaEndpoint = config.endpoint.replace(/\/v2$/, '/v1') + '/media/upload'
  const ids = await Promise.all(references.map(async ref => {
    const blob = await readReference(ref.library, referenceImageBlob(ref.url, config.signal))
    const media = await requestImageApi<{ id: string }>(config, mediaEndpoint, blob)
    if (!media.id) throw new Error('PixAI 没有返回参考图编号。')
    return media.id
  }))
  const task = await requestImageApi<PixAiTask>(config, config.endpoint + '/image/create',
    json({
      modelVersionId: config.model, prompt, mode: 'standard', contextImages: ids, batchSize: 1,
      aspectRatio: closestStudioAspect(config.outputSize, pixAiAspects),
      size: Math.max(config.outputSize.width, config.outputSize.height) > 1024 ? '1.5k' : '1k',
    }))
  if (!task.id) throw new Error('PixAI 没有返回任务编号。')
  for (let attempt = 0; attempt < MAX_POLL_ATTEMPTS; attempt++) {
    await pause(config.signal)
    const result = await requestImageApi<PixAiTask>(config, config.endpoint + '/task/' + encodeURIComponent(task.id))
    if (result.status === 'completed') return imageEditResult({ data: [{ url: result.outputs?.mediaUrls?.[0] }] })
    if (['failed', 'cancelled', 'canceled'].includes(result.status)) throw new Error('PixAI 未能生成图片，请检查服务商任务状态。')
  }
  throw new Error('PixAI 任务等待超时，请稍后重试。')
}

function openAiImageSize(model: string, size: StudioImageSize) {
  if (/^gpt-image-2(?:[.-]|$)/.test(model)) {
    const maxEdge = 3840
    const maxPixels = 8_294_400
    const { width, height } = limitStudioPixels(size, 655_360, maxPixels)
    const scale = Math.min(1, maxEdge / Math.max(width, height))
    const widthUnits = Math.min(maxEdge, width * scale) / 16
    const heightUnits = Math.min(maxEdge, height * scale) / 16
    const round = Math.ceil(widthUnits) * Math.ceil(heightUnits) * 16 ** 2 <= maxPixels ? Math.ceil : Math.floor
    return `${round(widthUnits) * 16}x${round(heightUnits) * 16}`
  }
  const aspect = closestStudioAspect(size, ['1:1', '2:3', '3:2'])
  if (aspect === '2:3') return '1024x1536'
  return aspect === '3:2' ? '1536x1024' : '1024x1024'
}

/**
 * 统一调度 6 家生图服务商（ComfyUI / PixAI / OpenAI / Gemini / Qwen / Doubao）完成多参考图角色合成。
 */
export async function generateProviderImage(config: GenerationConnection, prompt: string, references: ReferenceInput[]) {
  const { provider, endpoint, model, transfer, signal, outputSize } = config
  if (provider === 'comfy') return await generateComfy(config, prompt, references)
  if (provider === 'pixai') return await generatePixAi(config, prompt, references)
  const hasLocalImage = references.some(ref => isLocalImageDataUrl(ref.url))
  if (provider === 'openai' && (transfer === 'file' || hasLocalImage)) {
    const body = new FormData()
    body.set('model', model)
    body.set('prompt', prompt)
    body.set('size', openAiImageSize(model, outputSize))
    if (model.startsWith('gpt-image')) body.set('moderation', 'low')
    const images = await Promise.all(references.map(ref => readReference(ref.library, referenceImageBlob(ref.url, signal))))
    for (const image of images) body.append('image[]', image, 'reference.' + fileExtension(image))
    return imageEditResult(await requestImageApi<StandardImageResponse>(config, endpoint + '/images/edits', body))
  }
  const images = await Promise.all(references.map(ref => readReference(ref.library,
    referenceImageInput(ref.url, signal, transfer === 'file' || provider === 'gemini'))))
  if (provider === 'gemini') {
    const aspectRatio = closestStudioAspect(outputSize, geminiAspects)
    const longerEdge = Math.max(outputSize.width, outputSize.height)
    const shorterEdge = Math.min(outputSize.width, outputSize.height)
    const imageSize = shorterEdge >= 2160 || longerEdge > 2800 ? '4K' : longerEdge > 1450 ? '2K' : '1K'
    const imageConfig = model.includes('2.5-flash-image') ? { aspectRatio } : { aspectRatio, imageSize }
    const parts = images.map(image => {
      const [header, data] = image.split(',', 2)
      return { inlineData: { mimeType: header?.slice(5).split(';')[0], data } }
    })
    const result = await requestImageApi<{ candidates?: { content?: { parts?: { thought?: boolean; inlineData?: { data?: string; mimeType?: string } }[] } }[] }>(
      config, endpoint + '/models/' + encodeURIComponent(model) + ':generateContent',
      json({
        contents: [{ role: 'user', parts: [{ text: prompt }, ...parts] }],
        generationConfig: { responseModalities: ['IMAGE'], imageConfig },
      }),
    )
    const image = result.candidates?.flatMap(candidate => candidate.content?.parts ?? [])
      .find(part => !part.thought && part.inlineData?.data)?.inlineData
    if (!image?.data) throw new Error('Gemini 没有返回图片。')
    return imageFromBase64(image.data, image.mimeType)
  }
  if (provider === 'qwen') {
    const { width, height } = limitStudioPixels(outputSize, 512 * 512, 2048 * 2048)
    const content = [...images.map(image => ({ image })), { text: prompt }]
    const result = await requestImageApi<{ output?: { choices?: { message?: { content?: { image?: string }[] } }[] } }>(
      config, endpoint + '/services/aigc/multimodal-generation/generation',
      json({ model, input: { messages: [{ role: 'user', content }] }, parameters: { n: 1, size: `${width}*${height}` } }),
    )
    const url = result.output?.choices?.flatMap(choice => choice.message?.content ?? []).find(part => part.image)?.image
    return imageEditResult({ data: [{ url }] })
  }
  if (provider === 'doubao') {
    const minPixels = /seedream-(?:4-5|5-0-lite)(?:-|$)/.test(model) ? 2560 * 1440 : 1280 * 720
    const maxPixels = /seedream-(?:5-5|5-0-(?:pro|flash))(?:-|$)/.test(model) ? 4_624_220 : 4096 * 4096
    const { width, height } = limitStudioPixels(outputSize, minPixels, maxPixels)
    return imageEditResult(await requestImageApi<StandardImageResponse>(config, endpoint + '/images/generations',
      json({
        model, prompt, image: images.length === 1 ? images[0] : images,
        size: `${width}x${height}`, response_format: 'b64_json',
      })))
  }
  const openaiPayload: Record<string, unknown> = {
    model,
    prompt,
    size: openAiImageSize(model, outputSize),
    images: images.map(image_url => ({ image_url })),
  }
  if (model.startsWith('gpt-image')) openaiPayload.moderation = 'low'
  return imageEditResult(await requestImageApi<StandardImageResponse>(config, endpoint + '/images/edits', json(openaiPayload)))
}

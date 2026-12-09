import type { ImageApiProfile, ImageTransfer } from '#shared/utils/imageProviders'
import type { ReferenceLibrary } from '~/types/reference'

/** 合成台参考图角色（支持可选主图/底图 + 人像/服装/姿势三槽） */
export type StudioReferenceRole = 'base' | ReferenceLibrary
/** 单张参与合成的参考图输入 */
interface ReferenceInput { library: StudioReferenceRole; url: string }
type GenerationConnection = ImageApiTransport & ImageApiProfile & { transfer: ImageTransfer }
type StandardImageResponse = { data?: { url?: string; b64_json?: string }[] }
type PixAiTask = { id: string; status: string; outputs?: { mediaUrls?: string[] } }

const json = JSON.stringify
/** 异步任务轮询间隔（毫秒）与最大轮询次数（约 4.8 分钟超时兜底，防止异常任务无限挂起） */
const POLL_INTERVAL_MS = 1600
const MAX_POLL_ATTEMPTS = 180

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
    const blob = await referenceImageBlob(ref.url, config.signal)
    const body = new FormData()
    body.set('image', blob, 'frameset-' + crypto.randomUUID() + '.' + fileExtension(blob))
    const file = await requestImageApi<{ name: string; subfolder?: string }>(config, config.endpoint + '/upload/image', body)
    return { token: ref.token, filename: [file.subfolder, file.name].filter(Boolean).join('/') }
  }))
  for (const file of files) graph = graph.replaceAll(file.token, () => json(file.filename))
  graph = graph.replaceAll(json('{{prompt}}'), () => json(prompt))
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
    const blob = await referenceImageBlob(ref.url, config.signal)
    const media = await requestImageApi<{ id: string }>(config, mediaEndpoint, blob)
    if (!media.id) throw new Error('PixAI 没有返回参考图编号。')
    return media.id
  }))
  const task = await requestImageApi<PixAiTask>(config, config.endpoint + '/image/create',
    json({ modelVersionId: config.model, prompt, mode: 'standard', contextImages: ids, batchSize: 1 }))
  if (!task.id) throw new Error('PixAI 没有返回任务编号。')
  for (let attempt = 0; attempt < MAX_POLL_ATTEMPTS; attempt++) {
    await pause(config.signal)
    const result = await requestImageApi<PixAiTask>(config, config.endpoint + '/task/' + encodeURIComponent(task.id))
    if (result.status === 'completed') return imageEditResult({ data: [{ url: result.outputs?.mediaUrls?.[0] }] })
    if (['failed', 'cancelled', 'canceled'].includes(result.status)) throw new Error('PixAI 未能生成图片，请检查服务商任务状态。')
  }
  throw new Error('PixAI 任务等待超时，请稍后重试。')
}

/**
 * 统一调度 6 家生图服务商（ComfyUI / PixAI / OpenAI / Gemini / Qwen / Doubao）完成多参考图角色合成。
 */
export async function generateProviderImage(config: GenerationConnection, prompt: string, references: ReferenceInput[]) {
  const { provider, endpoint, model, transfer, signal } = config
  if (provider === 'comfy') return await generateComfy(config, prompt, references)
  if (provider === 'pixai') return await generatePixAi(config, prompt, references)
  const hasLocalImage = references.some(ref => isLocalImageDataUrl(ref.url))
  if (provider === 'openai' && (transfer === 'file' || hasLocalImage)) {
    const body = new FormData()
    body.set('model', model)
    body.set('prompt', prompt)
    if (model.startsWith('gpt-image')) body.set('moderation', 'low')
    const images = await Promise.all(references.map(ref => referenceImageBlob(ref.url, signal)))
    for (const image of images) body.append('image[]', image, 'reference.' + fileExtension(image))
    return imageEditResult(await requestImageApi<StandardImageResponse>(config, endpoint + '/images/edits', body))
  }
  const images = await Promise.all(references.map(ref => referenceImageInput(ref.url, signal, transfer === 'file' || provider === 'gemini')))
  if (provider === 'gemini') {
    const parts = images.map(image => {
      const [header, data] = image.split(',', 2)
      return { inlineData: { mimeType: header?.slice(5).split(';')[0], data } }
    })
    const result = await requestImageApi<{ candidates?: { content?: { parts?: { thought?: boolean; inlineData?: { data?: string; mimeType?: string } }[] } }[] }>(
      config, endpoint + '/models/' + encodeURIComponent(model) + ':generateContent',
      json({ contents: [{ role: 'user', parts: [{ text: prompt }, ...parts] }], generationConfig: { responseModalities: ['IMAGE'] } }),
    )
    const image = result.candidates?.flatMap(candidate => candidate.content?.parts ?? [])
      .find(part => !part.thought && part.inlineData?.data)?.inlineData
    if (!image?.data) throw new Error('Gemini 没有返回图片。')
    return imageFromBase64(image.data, image.mimeType)
  }
  if (provider === 'qwen') {
    const content = [...images.map(image => ({ image })), { text: prompt }]
    const result = await requestImageApi<{ output?: { choices?: { message?: { content?: { image?: string }[] } }[] } }>(
      config, endpoint + '/services/aigc/multimodal-generation/generation',
      json({ model, input: { messages: [{ role: 'user', content }] }, parameters: { n: 1 } }),
    )
    const url = result.output?.choices?.flatMap(choice => choice.message?.content ?? []).find(part => part.image)?.image
    return imageEditResult({ data: [{ url }] })
  }
  if (provider === 'doubao') {
    return imageEditResult(await requestImageApi<StandardImageResponse>(config, endpoint + '/images/generations',
      json({ model, prompt, image: images.length === 1 ? images[0] : images, response_format: 'url' })))
  }
  const openaiPayload: Record<string, unknown> = {
    model,
    prompt,
    images: images.map(image_url => ({ image_url })),
  }
  if (model.startsWith('gpt-image')) openaiPayload.moderation = 'low'
  return imageEditResult(await requestImageApi<StandardImageResponse>(config, endpoint + '/images/edits', json(openaiPayload)))
}

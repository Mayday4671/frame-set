/**
 * 管理后台 X（Twitter）帖子解析与单条快速发布组合式函数。
 * 负责拉取帖子预览、组装 Manifest 表单并提交至 `/api/admin/cases/x-post`。
 */
import type { AdminOption } from '~/types/admin'

export interface XPostPreview {
  title: string
  author: string
  sourceUrl: string
  prompt: string
  language: string
  images: string[]
  sensitive: boolean
}

const defaultTagKeys = ['gpt-image2-5', 'gpt-image']

export function useAdminXPostImport() {
  const request = useRequestFetch()
  const { mutate } = useAdminAuth()
  const { read: readImage } = useAdminCaseImageSize()

  /** 案例和参考图库共用后台的帖子地址验证、媒体白名单与去重结果。 */
  function preview(url: string) {
    return request<XPostPreview>('/api/admin/cases/x-post-preview', { query: { url }, retry: 0 })
  }

  async function loadDefaults() {
    const [sources, tags] = await Promise.all([
      request<AdminOption[]>('/api/admin/case-sources', { retry: 0 }),
      request<AdminOption[]>('/api/admin/case-tags', { query: { q: 'GPT Image' }, retry: 0 }).catch(() => []),
    ])
    const source = sources.find(item => item.key === 'x') ?? sources.find(item => item.key === 'twitter')
    if (!source) throw new Error('请先在字典管理中启用 X 来源。')
    return { source, tags: tags.filter(tag => defaultTagKeys.includes(tag.key)).map(({ key, name }) => ({ key, name })) }
  }

  async function publish(url: string, defaults = loadDefaults()) {
    const [post, { source, tags }] = await Promise.all([
      preview(url),
      defaults,
    ])
    if (!post.prompt.trim()) throw new Error('此帖子没有可用的提示词。')

    const images = post.images.map(imageUrl => ({ url: imageUrl, width: '', height: '', reading: false, error: '' }))
    const checked = await Promise.all(images.map(readImage))
    const failed = checked.indexOf(false)
    if (failed >= 0) throw new Error(`第 ${failed + 1} 张图片读取失败。${images[failed]?.error ?? ''}`)

    const promptOnly = images.length === 0
    const manifest = {
      version: 1,
      source: { key: source.key, name: source.name },
      cases: [{
        externalId: post.sourceUrl.split('/').at(-1),
        title: post.title,
        author: post.author,
        sourceUrl: post.sourceUrl,
        category: 'portrait',
        model: { key: 'chatgpt', name: 'ChatGPT' },
        rights: {},
        prompt: { original: post.prompt, language: post.language },
        tags,
        images: images.map(image => ({
          url: image.url, width: Number(image.width), height: Number(image.height), alt: post.title,
        })),
        promptOnly,
      }],
    }
    const form = new FormData()
    form.append('manifest', new Blob([JSON.stringify(manifest)], { type: 'application/json' }), 'manifest.json')
    const { id } = await mutate<{ id: number }>('/api/admin/cases/x-post', 'POST', form)
    return { id, title: post.title, promptOnly }
  }

  return { preview, loadDefaults, publish }
}

export function xPostImportError(error: unknown) {
  const status = adminRequestStatus(error)
  if (status === 404) return '这条帖子暂时无法公开读取，请检查链接。'
  if (status === 429) return '抓取请求过多，请稍后再试。'
  if (error instanceof Error && error.name === 'Error' && status === undefined) return error.message
  return adminErrorMessage(error, '暂时无法抓取或上架，请稍后重试。')
}

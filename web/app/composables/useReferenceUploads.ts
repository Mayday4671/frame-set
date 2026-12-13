/** 文件只在编辑器内预览，保存时按图片当前顺序提交，可与外链混排。 */
import { useToastManager } from 'reka-ui'
import type { ReferenceImage, ReferenceInput } from '~/types/reference'

export function useReferenceUploads(input: Ref<ReferenceInput>, active: Ref<number>) {
  const files = new Map<string, File>()
  const reading = ref(false)
  const { add: notify } = useToastManager()
  const picker = useTemplateRef<HTMLInputElement>('uploadPicker')
  const fileName = (url: string) => files.get(url)?.name
  const isStored = (url: string) => url.startsWith('/api/admin/references/') || url.startsWith('/api/v1/references/')

  function release(url: string) {
    if (files.delete(url)) URL.revokeObjectURL(url)
  }
  onBeforeUnmount(() => files.forEach((_, url) => release(url)))

  function clearFile(image: ReferenceImage) {
    release(image.url)
    Object.assign(image, { url: '', thumbnailUrl: null, width: null, height: null })
  }

  async function selectFiles(selected: File[]) {
    if (reading.value || !selected.length) return
    const draft = input.value
    const index = active.value
    const current = draft.images[index]!
    const pending: { file: File; width: number; height: number }[] = []
    reading.value = true
    try {
      // 多选会替换当前一张，先校验整批数量与体积，全部解码成功后再改动草稿。
      if (draft.images.length + selected.length - 1 > 20) throw new Error('每份素材最多可添加 20 张图片。')
      let total = [...files.values()].reduce((sum, file) => sum + file.size, 0) - (files.get(current.url)?.size ?? 0)
      for (const file of selected) {
        if (!/\.(?:jpe?g|png)$/i.test(file.name) || !['image/jpeg', 'image/png'].includes(file.type)) {
          throw new Error('请选择 JPG 或 PNG 图片。')
        }
        if (file.size > 6 * 1024 * 1024) throw new Error(`${file.name} 超过单张 6 MiB 的限制。`)
        total += file.size
        if (total > 63 * 1024 * 1024) throw new Error('本次上传的图片总大小不能超过 63 MiB。')
        const bitmap = await createImageBitmap(file, { imageOrientation: 'none' })
          .catch(() => { throw new Error(`无法读取 ${file.name}，请检查图片是否损坏。`) })
        const { width, height } = bitmap
        bitmap.close()
        if (width > 8192 || height > 8192 || width * height > 24_000_000) {
          throw new Error(`${file.name} 尺寸过大，请使用单边不超过 8192 像素且总计不超过 2400 万像素的图片。`)
        }
        pending.push({ file, width, height })
      }
      const images = pending.map(({ file, width, height }, i): ReferenceImage => {
        const url = URL.createObjectURL(file)
        files.set(url, file)
        return { ...(i === 0 ? current : { variant: current.variant }), url, thumbnailUrl: null, width, height }
      })
      release(current.url)
      draft.images.splice(index, 1, ...images)
      active.value = index
      draft.title ||= selected[0]!.name.replace(/\.[^.]+$/, '').slice(0, 180)
      draft.externalId ||= crypto.randomUUID()
      draft.source.key ||= 'local-upload'
      draft.source.name ||= '本地上传'
      draft.source.url ||= new URL('/references/' + draft.library, window.location.origin).href
    } catch (error) {
      notify({ status: 'error', title: '读取图片失败', description: error instanceof Error ? error.message : '请重新选择图片。' })
    } finally {
      reading.value = false
    }
  }

  function chooseFiles(event: Event) {
    const el = event.target as HTMLInputElement
    void selectFiles(Array.from(el.files ?? []))
    el.value = ''
  }

  function payload() {
    if (!files.size) return input.value
    const form = new FormData()
    let index = 0
    const images = input.value.images.map(image => {
      const file = files.get(image.url)
      if (!file) return image
      form.append('images', file, `image-${index}.${file.type === 'image/png' ? 'png' : 'jpg'}`)
      return { ...image, url: 'upload:' + index++ }
    })
    form.append('item', new Blob([JSON.stringify({ ...input.value, images })], { type: 'application/json' }), 'item.json')
    return form
  }

  return { picker, chooseFiles, selectFiles, fileName, isStored, release, clearFile, reading, payload }
}

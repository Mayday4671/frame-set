import type { ReferenceImage, ReferenceItem, ReferenceLibrary } from '~/types/reference'
import { referenceViewNames } from './referenceGallery'

type CharacterReference = { item: ReferenceItem; image: ReferenceImage }

/** 合成台参考图固定拼接顺序：人像定脸 → 服装定穿搭 → 姿势定动作与构图 */
export const characterReferenceOrder = ['portrait', 'costume', 'pose'] as const satisfies readonly ReferenceLibrary[]

/** 合成台内置的成图风格预设 */
export const characterStylePresets = [
  {
    value: 'realistic', label: '写实人像', output: '写实人像照片',
    direction: '采用柔和自然光和简洁背景，织物与人物细节自然真实，使五官、手部和身体比例协调。',
  },
  {
    value: 'cinematic', label: '电影剧照', output: '电影感角色剧照',
    direction: '用有方向的主光和环境光塑造人物，以明暗层次和色彩分级衔接前景与背景，呈现电影画面的空间感。',
  },
  {
    value: 'anime', label: '日系动画', output: '日系动画角色插画',
    direction: '采用清晰的线稿、平整的色块和赛璐璐阴影。用简练的线条表现服饰褶皱，统一角色与背景的动画质感。',
  },
  {
    value: 'render-3d', label: '3D 角色渲染', output: '三维角色渲染图',
    direction: '用三维模型呈现角色的体积与结构，区分皮肤、布料和配饰的材质。采用柔和主光和轮廓光强化空间层次。',
  },
  {
    value: 'watercolor', label: '水彩插画', output: '水彩角色插画',
    direction: '用透明水彩叠色、纸张纹理和自然晕染表现人物，保留衣饰的轮廓和主要配色，以留白衬托角色。',
  },
] as const

export type CharacterStyle = (typeof characterStylePresets)[number]

const sectionNames: Record<ReferenceLibrary, string> = {
  pose: '姿势与构图',
  costume: '服装与配饰',
  portrait: '人像与发型',
}

function sentence(text: string) {
  return /[。！？.!?]$/.test(text) ? text : text + '。'
}

/** 为单张参考图按所属图库（姿势 / 服装 / 人像）生成对应的合成约束说明 */
function referenceDirection({ item, image }: CharacterReference, index: number) {
  const reference = `参考图 ${index + 1}`
  const title = item.title.trim()
  const description = item.description?.trim()
  const prompt = item.prompt?.trim()

  switch (item.library) {
    case 'pose': {
      const framing = item.facets.find(facet => facet.group === 'body')?.key
      const crop = framing === 'full-body' ? '全身构图' : framing === 'upper-body' ? '上半身构图' : ''
      const view = image.view && referenceViewNames[image.view]
      const composition = [crop && '采用' + crop, view && '使用' + view + '机位'].filter(Boolean).join('，')
      const action = title.replace(/\s*[+＋·・]\s*/g, '，')
      return [`${reference}只用于确定动作和镜头角度。还原身体的朝向、重心、手势和肢体位置。`,
        sentence('动作表现为' + action),
        composition && sentence(composition),
        (image.variant === 'mannequin' || image.variant === 'depth') && '参考图中的素体人偶仅作姿态与构图示意，成图角色须完整穿着参考服装，按成图风格自然呈现。',
        prompt && prompt !== title ? sentence(prompt) : description && sentence(description),
      ].filter(Boolean).join('')
    }
    case 'costume': {
      const wardrobe = title.replace(/\s*[·・]\s*/g, '、')
      // Imported outfit prompts often repeat the translated title as English keywords.
      const extra = description || (prompt && (!/\p{Script=Han}/u.test(title) || /\p{Script=Han}|[.!?](?:\s|$)|\n/u.test(prompt)) ? prompt : '')
      return [`让角色穿上${reference}中的整套搭配，逐件还原款式、颜色、面料、穿搭层次及配饰。`,
        sentence('搭配包含' + wardrobe),
        extra && extra !== title && sentence(extra)].filter(Boolean).join('')
    }
    case 'portrait': {
      const hair = item.facets.find(facet => facet.group === 'hairstyle' && facet.key !== 'standard')?.label
      const length = item.facets.find(facet => facet.group === 'hair-length')?.label
      const appearance = hair || length || title.replace(/\s*[·・]\s*(?:标准款|标准基础款)$/, '')
      const extra = prompt || description
      return [`以${reference}确定人物外观，保持脸型、五官比例、发型、发色与整体肤色自然一致。`,
        sentence('发型为' + appearance), extra && extra !== title && sentence(extra)].filter(Boolean).join('')
    }
  }
}

/** 生成风格开篇语 */
function styleOpening(style: CharacterStyle) {
  return `生成一张完整的${style.output}。`
}

/** 生成“成图风格”段落及去水印约束 */
function styleSection(style: CharacterStyle) {
  return `成图风格\n${style.direction}输出单幅角色图，避免文字、标识、水印和拼贴边框。`
}

/**
 * 根据已选参考图组合与目标画风，自动拼装结构化的角色合成中文提示词。
 */
export function buildCharacterPrompt(references: CharacterReference[], style: CharacterStyle) {
  if (!references.length) return ''
  return [
    `使用以下 ${references.length} 张参考图，${styleOpening(style)}各图按对应说明参与合成。`,
    ...references.map((reference, index) =>
      `${sectionNames[reference.item.library]}（参考图 ${index + 1}）\n${referenceDirection(reference, index)}`),
    styleSection(style),
  ].join('\n\n')
}

/**
 * 切换成图风格时仅原地替换提示词首句与“成图风格”段落，保留用户对动作/服装/人像部分的手动修改。
 */
export function restyleCharacterPrompt(text: string, previous: CharacterStyle, next: CharacterStyle) {
  const opening = /^使用以下 \d+ 张参考图，[^\n]*/.exec(text)
  const updated = opening ? opening[0].replace(styleOpening(previous), styleOpening(next)) + text.slice(opening[0].length) : text
  const previousSection = styleSection(previous)
  if (updated.includes(previousSection)) return updated.replace(previousSection, styleSection(next))

  const heading = /^成图风格[ \t]*$/m.exec(updated)
  if (!heading) return [updated.trimEnd(), styleSection(next)].filter(Boolean).join('\n\n')

  const bodyStart = heading.index + heading[0].length
  const nextParagraph = /\n[ \t]*\n/.exec(updated.slice(bodyStart))
  const bodyEnd = nextParagraph ? bodyStart + nextParagraph.index : updated.length
  return updated.slice(0, heading.index) + styleSection(next) + updated.slice(bodyEnd)
}

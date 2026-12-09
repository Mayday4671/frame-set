import type { ReferenceImage, ReferenceItem, ReferenceLibrary } from '~/types/reference'
import type { LocalReferenceUpload } from './localReferenceImage'
import { referenceViewNames } from './referenceGallery'

export type CharacterReference = {
  item: ReferenceItem
  image: ReferenceImage
  isLocal?: boolean
}

/** 合成台统一排序后的参考图条目（供提示词编号、复制配方、API 上传共享同一顺序） */
export type OrderedStudioReference =
  | { role: 'base'; url: string; label: string; isLocal: true; base: LocalReferenceUpload }
  | { role: ReferenceLibrary; url: string; label: string; isLocal: boolean; ref: CharacterReference }

/**
 * 统一决定多参考图发送顺序：
 * - 当选择了姿势参考且未要求「保持原图神态」时，将姿势图置为「参考图 1（image[0]）」，
 *   避免 OpenAI /images/edits 等接口把人像/主图当空间编辑底图而锁死头部歪斜角度与像素位置；
 * - 未选姿势（如主图纯换装）或明确选择「保持原图神态」时，保持主图/人像在第一位。
 */
export function orderStudioReferences(
  references: CharacterReference[],
  baseImage?: LocalReferenceUpload | null,
  expression: CharacterExpression = characterExpressionPresets[0],
): OrderedStudioReference[] {
  const pose = references.find(ref => ref.item.library === 'pose')
  const portrait = references.find(ref => ref.item.library === 'portrait')
  const costume = references.find(ref => ref.item.library === 'costume')
  const poseFirst = Boolean(pose) && expression.value !== 'keep-source'

  const toSlotEntry = (ref: CharacterReference): OrderedStudioReference => ({
    role: ref.item.library,
    url: ref.image.url,
    label: ref.item.title,
    isLocal: Boolean(ref.isLocal),
    ref,
  })
  const baseEntry: OrderedStudioReference | null = baseImage
    ? { role: 'base', url: baseImage.dataUrl, label: baseImage.name, isLocal: true, base: baseImage }
    : null

  const ordered: OrderedStudioReference[] = []
  if (poseFirst && pose) ordered.push(toSlotEntry(pose))
  if (baseEntry) ordered.push(baseEntry)
  if (portrait) ordered.push(toSlotEntry(portrait))
  if (costume) ordered.push(toSlotEntry(costume))
  if (!poseFirst && pose) ordered.push(toSlotEntry(pose))
  return ordered
}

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

/** 合成台内置的表情与神态预设（用明确正向面部与几何头位描述打破多图生图的原图表情与歪头锁定） */
export const characterExpressionPresets = [
  {
    value: 'auto',
    label: '自然重绘',
    direction: '重新立体绘制符合当前动作的头部角度、动态发丝与自然神态，眼神生动有神，嘴角放松微含笑意，呈现全新瞬间的抓拍感。',
  },
  {
    value: 'sweet-smile',
    label: '甜美微笑',
    direction: '面向镜头露出自然明朗的甜美微笑，眼角微弯带笑意、唇角轻扬，神态温暖有亲和力。',
  },
  {
    value: 'playful-wink',
    label: '俏皮眨眼',
    direction: '俏皮轻眨一只眼，唇角微勾带灵动笑意，眼神自然看向镜头，展现活泼俏皮的少女感。',
  },
  {
    value: 'cool-gaze',
    label: '清冷直视',
    direction: '神情清冷沉静、略带高级疏离感，双唇自然微闭放松，眉眼利落且目光专注地直视镜头。',
  },
  {
    value: 'shy-glance',
    label: '温柔回眸',
    direction: '头部明显向画面右侧微转约 25° 后回望镜头（不要向左歪头），眼神含蓄温柔，唇角带一丝浅笑。',
  },
  {
    value: 'candid-away',
    label: '抓拍侧看',
    direction: '头部明显转向画面一侧约 35°（四分之三侧脸），目光望向侧方不看镜头，发丝随转头自然飘动，表情松弛随性。',
  },
  {
    value: 'keep-source',
    label: '保持原图神态',
    direction: '尽量延续人物参考图原有的头部倾斜角度、神态气质与微表情，并与当前动作和光线自然衔接。',
  },
] as const

export type CharacterExpression = (typeof characterExpressionPresets)[number]

const sectionNames: Record<ReferenceLibrary, string> = {
  pose: '姿势与构图',
  costume: '服装与配饰',
  portrait: '人像与发型',
}

function sentence(text: string) {
  return /[。！？.!?]$/.test(text) ? text : text + '。'
}

/** 为单张参考图按所属图库（姿势 / 服装 / 人像）生成对应的合成约束说明 */
function referenceDirection(
  { item, image, isLocal }: CharacterReference,
  index: number,
  options: { hasBase: boolean; hasPose: boolean; poseFirst: boolean; keepSourceExpression: boolean; baseRefNum: number },
) {
  const { hasBase, poseFirst, keepSourceExpression, baseRefNum } = options
  const reference = `参考图 ${index + 1}`
  const baseRef = `参考图 ${baseRefNum}`
  const title = item.title.trim()
  const description = item.description?.trim()
  const prompt = item.prompt?.trim()

  switch (item.library) {
    case 'pose': {
      const headClause = keepSourceExpression
        ? '还原身体的朝向、重心、手势和肢体位置。'
        : '严格以该图作为全画面的空间构图骨架，完全按图中人物的头部朝向、端正或倾斜角度、颈肩线条、身体重心、手势与肢体位置重新生成，并绘制随新头部角度自然垂落或飘动的发丝。'
      const mannequinNote = (image.variant === 'mannequin' || image.variant === 'depth')
        ? '注意：参考图中的黑白线稿素体人偶仅作姿态、头部角度与构图骨架，成图必须彻底替换为全彩真实人物、完整参考服装与真实环境背景，严禁保留任何线稿轮廓或纯白底色。'
        : ''
      if (isLocal) {
        return `${reference}作为整体动作与构图骨架，${headClause}${mannequinNote}`
      }
      const framing = item.facets.find(facet => facet.group === 'body')?.key
      const crop = framing === 'full-body' ? '全身构图' : framing === 'upper-body' ? '上半身构图' : ''
      const view = image.view && referenceViewNames[image.view]
      const composition = [crop && '采用' + crop, view && '使用' + view + '机位'].filter(Boolean).join('，')
      const action = title.replace(/\s*[+＋·・]\s*/g, '，')
      const lead = poseFirst
        ? `${reference}作为全画面的空间姿态与头部角度骨架模板，${headClause}`
        : `${reference}用于确定整体姿态与镜头角度，${headClause}`
      return [lead,
        sentence('动作表现为' + action),
        composition && sentence(composition),
        mannequinNote,
        prompt && prompt !== title ? sentence(prompt) : description && sentence(description),
      ].filter(Boolean).join('')
    }
    case 'costume': {
      if (isLocal) {
        return hasBase
          ? `将人物穿搭替换为${reference}中的整套服装与配饰，逐件还原款式、颜色、面料、层次与细节，并让服饰自然贴合新的身体姿态与环境光影。`
          : `让角色穿上${reference}中的整套搭配，逐件还原款式、颜色、面料、穿搭层次及配饰。`
      }
      const wardrobe = title.replace(/\s*[·・]\s*/g, '、')
      // Imported outfit prompts often repeat the translated title as English keywords.
      const extra = description || (prompt && (!/\p{Script=Han}/u.test(title) || /\p{Script=Han}|[.!?](?:\s|$)|\n/u.test(prompt)) ? prompt : '')
      const lead = hasBase
        ? `将人物穿搭替换为${reference}中的整套搭配，逐件还原款式、颜色、面料、穿搭层次及配饰，并自然贴合当前姿态与环境光影。`
        : `让角色穿上${reference}中的整套搭配，逐件还原款式、颜色、面料、穿搭层次及配饰。`
      return [lead,
        sentence('搭配包含' + wardrobe),
        extra && extra !== title && sentence(extra)].filter(Boolean).join('')
    }
    case 'portrait': {
      const identityLead = keepSourceExpression
        ? (hasBase
            ? `以${reference}中的人物身份特征（脸型、五官比例、发型、发色与肤色）替换${baseRef}中的人物外观，并自然融入画面光影。`
            : `以${reference}确定人物外观，保持脸型、五官比例、发型、发色与整体肤色自然一致。`)
        : (poseFirst
            ? `仅从${reference}提取同一位人物的身份特征（五官长相、脸型轮廓、发色与肤质），将其人脸与发丝按参考图 1 的头部角度与构图位置重新立体绘制（严禁复制${reference}原有的歪头角度或静止发丝走向）。`
            : `仅从${reference}提取同一位人物的身份特征（五官长相、脸型轮廓、发色与肤质），须按新构图与新姿态重新绘制头部角度、视线方向与动态发丝，呈现全新拍摄瞬间。`)
      if (isLocal) return identityLead
      const hair = item.facets.find(facet => facet.group === 'hairstyle' && facet.key !== 'standard')?.label
      const length = item.facets.find(facet => facet.group === 'hair-length')?.label
      const appearance = hair || length || title.replace(/\s*[·・]\s*(?:标准款|标准基础款)$/, '')
      const extra = prompt || description
      return [identityLead,
        sentence('发型为' + appearance), extra && extra !== title && sentence(extra)].filter(Boolean).join('')
    }
  }
}

/** 生成主图参考说明：有新姿势且姿势前置时作为身份与场景素材，避免锁死头部角度 */
function baseImageSection(
  references: CharacterReference[],
  refNum: number,
  poseFirst: boolean,
  keepSourceExpression: boolean,
) {
  const reference = `参考图 ${refNum}`
  const overridden = new Set(references.map(ref => ref.item.library))
  if (!references.length) {
    return keepSourceExpression
      ? `主图参考（${reference}）\n以${reference}作为主体与画面基准，完整保留原图中的人物容貌、服装、动作构图与场景光影，按目标画风高质量呈现。`
      : `人物与场景参考（${reference}）\n保留${reference}中的同一位人物身份、服装与环境氛围，按下方表情与画风重新高质量拍摄呈现。`
  }
  if (poseFirst) {
    const kept: string[] = []
    if (!overridden.has('portrait')) kept.push('同一位人物的五官身份长相、发色与肤质')
    if (!overridden.has('costume')) kept.push('原有服装搭配')
    kept.push('相同的地点环境氛围与自然光线')
    return `人物与场景参考（${reference}）\n仅提取${reference}中的${kept.join('、')}，将人物按参考图 1 的头部端正/倾斜角度与新动作重新立体拍摄绘制；严禁复制${reference}原有的歪头角度、发丝飘向或构图站位。`
  }
  const preserved: string[] = []
  if (!overridden.has('portrait')) preserved.push('人物身份与发型')
  if (!overridden.has('costume')) preserved.push('服装与配饰')
  preserved.push('原有构图与场景光影')
  return `主图底图（${reference}）\n以${reference}为基础保留${preserved.join('、')}，按下方说明替换指定元素并保持人物神态与光影自然统一。`
}

/** 根据姿势参考图的人偶十字轴线与表情预设生成精确头位约束，避免盲目强行摆正而违背倾斜姿势 */
function headAlignmentInstruction(pose: CharacterReference | undefined, expression: CharacterExpression) {
  if (expression.value === 'keep-source') return ''
  if (expression.value === 'shy-glance' || expression.value === 'candid-away') {
    return '务必按新的转头角度在三维空间中重新绘制五官透视与双耳位置，彻底摆脱参考照片原有的正面歪头角度。'
  }
  if (pose) {
    const poseText = `${pose.item.title} ${pose.item.description ?? ''} ${pose.item.prompt ?? ''}`
    if (/回眸|侧脸|侧面|背影|转身/.test(poseText)) {
      return '头部须随身体明显侧转呈现真实侧脸或回眸透视，绝不可保留参考照片的正面歪头角度。'
    }
    return '头部倾斜方向与角度必须严格以参考图 1 人偶头部的十字辅助线（中轴线）为准：竖中线决定脸部朝向与歪头方向，横中线决定双眼连线的倾斜角与抬头/低头仰俯角；若参考图 1 中头部向手掌或一侧歪斜倚靠，必须真实还原该方向的歪头与手脸贴合，绝不可沿用人物原照片的相反歪头角度。'
  }
  return '请按新画面氛围与身体重心重新立体绘制自然的头部角度、双眼连线与动态发丝，避免机械复制参考照片原有的固定歪头角度。'
}

/** 生成明确的头部姿态与面部表情段落，用正向视觉描述与几何约束打破原图歪头锁定 */
function expressionSection(expression: CharacterExpression, pose?: CharacterReference) {
  const alignment = headAlignmentInstruction(pose, expression)
  return `头部姿态与表情\n${alignment ? alignment + '\n' : ''}${expression.direction}`
}

/** 生成风格开篇语 */
function styleOpening(style: CharacterStyle) {
  return `生成一张全彩高清的${style.output}。`
}

/** 生成“成图风格”段落及去水印约束 */
function styleSection(style: CharacterStyle) {
  return `成图风格\n${style.direction}输出单幅全彩角色图，避免文字、标识、水印、黑白线稿残留和拼贴边框。`
}

/**
 * 根据已选参考图组合（支持可选用户自传主图/底图 + 人像/服装/姿势三槽）、表情神态与目标画风，自动拼装结构化中文提示词。
 */
export function buildCharacterPrompt(
  references: CharacterReference[],
  style: CharacterStyle,
  baseImage?: LocalReferenceUpload | null,
  expression: CharacterExpression = characterExpressionPresets[0],
) {
  const ordered = orderStudioReferences(references, baseImage, expression)
  if (!ordered.length) return ''
  const hasBase = Boolean(baseImage)
  const hasPose = references.some(ref => ref.item.library === 'pose')
  const poseFirst = ordered[0]?.role === 'pose'
  const keepSourceExpression = expression.value === 'keep-source'
  const baseRefNum = ordered.findIndex(entry => entry.role === 'base') + 1

  const sections = ordered.map((entry, idx) => {
    if (entry.role === 'base') {
      return baseImageSection(references, idx + 1, poseFirst, keepSourceExpression)
    }
    const headingPrefix = hasBase && !poseFirst ? '替换' : ''
    return `${headingPrefix}${sectionNames[entry.role]}（参考图 ${idx + 1}）\n${referenceDirection(entry.ref, idx, {
      hasBase,
      hasPose,
      poseFirst,
      keepSourceExpression,
      baseRefNum,
    })}`
  })
  const poseRef = references.find(ref => ref.item.library === 'pose')
  sections.push(expressionSection(expression, poseRef))
  const openingLead = poseFirst
    ? `请严格按照参考图 1 的头部角度与身体姿态骨架，融合以下 ${ordered.length} 张参考图，${styleOpening(style)}`
    : `使用以下 ${ordered.length} 张参考图，${styleOpening(style)}各图按对应说明参与合成。`
  return [
    openingLead,
    ...sections,
    styleSection(style),
  ].join('\n\n')
}

/**
 * 切换成图风格时仅原地替换提示词首句与“成图风格”段落，保留用户对动作/服装/人像部分的手动修改。
 */
export function restyleCharacterPrompt(text: string, previous: CharacterStyle, next: CharacterStyle) {
  const opening = /^[^\n]*/.exec(text)
  const updated = opening && opening[0].includes(styleOpening(previous))
    ? opening[0].replace(styleOpening(previous), styleOpening(next)) + text.slice(opening[0].length)
    : text
  const previousSection = styleSection(previous)
  if (updated.includes(previousSection)) return updated.replace(previousSection, styleSection(next))

  const heading = /^成图风格[ \t]*$/m.exec(updated)
  if (!heading) return [updated.trimEnd(), styleSection(next)].filter(Boolean).join('\n\n')

  const bodyStart = heading.index + heading[0].length
  const nextParagraph = /\n[ \t]*\n/.exec(updated.slice(bodyStart))
  const bodyEnd = nextParagraph ? bodyStart + nextParagraph.index : updated.length
  return updated.slice(0, heading.index) + styleSection(next) + updated.slice(bodyEnd)
}

/**
 * 切换表情神态预设时原地替换“头部姿态与表情”段落，保留用户对其余部分的手动修改。
 */
export function reexpressCharacterPrompt(text: string, previous: CharacterExpression, next: CharacterExpression) {
  const previousSection = expressionSection(previous)
  if (text.includes(previousSection)) return text.replace(previousSection, expressionSection(next))

  const heading = /^头部姿态与表情[ \t]*$/m.exec(text)
  if (!heading) {
    const styleHeading = /^成图风格[ \t]*$/m.exec(text)
    if (styleHeading) {
      return `${text.slice(0, styleHeading.index)}${expressionSection(next)}\n\n${text.slice(styleHeading.index)}`
    }
    return [text.trimEnd(), expressionSection(next)].filter(Boolean).join('\n\n')
  }
  const bodyStart = heading.index + heading[0].length
  const nextParagraph = /\n[ \t]*\n/.exec(text.slice(bodyStart))
  const bodyEnd = nextParagraph ? bodyStart + nextParagraph.index : text.length
  return text.slice(0, heading.index) + expressionSection(next) + text.slice(bodyEnd)
}

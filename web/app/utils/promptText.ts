/** 结构化 JSON 提示词拍平后的段落表示 */
interface PromptParagraph {
  heading?: string
  body: string
}

/** 提示词可读化渲染结果（同时提供纯文本副本与结构化段落） */
export interface PromptPresentation {
  text: string
  paragraphs: PromptParagraph[]
}

/** 识别包裹 JSON 的 Markdown 代码块围栏 */
const jsonFence = /^\x60{3}(?:[ \t]*json\b)?[ \t]*\r?\n?([\s\S]*?)\x60{3}$/i
/** 识别开头的 "json:" 前缀标签 */
const jsonLabel = /^json\b\s*:?\s*(?=[{\[])/i
/** 清理部分外部导入来源残留的特定高亮 <span> 标签 */
const importSpans = /<\/?span(?: class="bg-blue-200 text-blue-800 px-1\.5 py-\[1px\] border border-black font-bold")?>/g
/** 仅作为外层包装容器的键名集合，展开时直接穿透其子节点 */
const containers = new Set([
  'generative specification', 'generation request', 'image generation prompt',
  'image request', 'creative prompt', 'prompt data', 'prompt',
])
/** 正文类字段名集合，渲染时省略字段前缀直接作为自然段落输出 */
const proseFields = new Set(['description', 'details', 'prompt', 'text prompt', 'positive prompt', 'final prompt'])

const englishLabels: Record<string, string> = {
  'project metadata': 'Image requirements',
  'composition layer': 'Composition and camera',
  'subject layer': 'Subject',
  'props layer': 'Props',
  'environment layer': 'Scene and background',
  'texture and rendering': 'Texture and rendering',
  'final prompt construction': 'Full scene description',
  'grooming hair': 'Hair',
  'anatomy pose': 'Pose and action',
}

const chineseLabels: Record<string, string> = {
  'project metadata': '画面要求',
  'composition layer': '构图与镜头',
  'subject layer': '画面主体',
  'props layer': '道具',
  'environment layer': '场景与背景',
  'lighting and atmosphere': '光线与氛围',
  'texture and rendering': '质感与渲染',
  'final prompt construction': '完整画面描述',
  'critical constraint': '关键要求',
  'render engine style': '渲染风格',
  'resolution target': '目标分辨率',
  'anatomy pose': '动作与姿态',
  'grooming hair': '发型',
  'hand detail': '手部细节',
  'styling structure': '造型',
  'fabric detail': '面料细节',
  'setting type': '场景类型',
  'decor elements': '装饰元素',
  'lighting fixtures': '照明布置',
  'key light': '主光',
  'ambient light': '环境光',
  'skin fidelity': '皮肤质感',
  'hair fidelity': '发丝质感',
  'noise profile': '颗粒与噪点',
  'aspect ratio': '画幅比例',
  'background elements': '背景元素',
  'camera angle': '拍摄角度',
  'camera settings': '相机设置',
  'color palette': '配色',
  'depth of field': '景深',
  'focal length': '焦距',
  'negative prompt': '需避免的内容',
  'output settings': '输出设置',
  'shot type': '景别',
  'skin tone': '肤色',
  'technical specs': '技术参数',
  'technical specifications': '技术参数',
  accessories: '配饰',
  action: '动作',
  age: '年龄',
  angle: '角度',
  aperture: '光圈',
  archetype: '人物类型',
  atmosphere: '氛围',
  attire: '服装',
  background: '背景',
  bangs: '刘海',
  body: '体态',
  bottom: '下装',
  camera: '相机',
  clothing: '服装',
  color: '颜色',
  composition: '构图',
  constraints: '限制条件',
  contrast: '对比度',
  device: '设备',
  direction: '方向',
  effect: '效果',
  environment: '环境',
  expression: '表情',
  eyes: '眼睛',
  face: '面部',
  fit: '版型',
  focus: '焦点',
  framing: '取景',
  garment: '服装款式',
  gaze: '视线',
  hair: '头发',
  highlights: '高光',
  identity: '人物特征',
  length: '长度',
  lens: '镜头',
  lighting: '光线',
  location: '地点',
  makeup: '妆容',
  material: '材质',
  model: '型号',
  mood: '情绪',
  orientation: '朝向',
  outfit: '穿搭',
  palette: '色调',
  perspective: '视角',
  pose: '姿势',
  position: '位置',
  posture: '体态',
  props: '道具',
  quality: '画质',
  resolution: '分辨率',
  scene: '场景',
  setting: '场景设定',
  shadows: '阴影',
  sides: '两侧头发',
  skin: '皮肤',
  source: '来源',
  state: '状态',
  style: '风格',
  subject: '主体',
  subjects: '主体',
  texture: '质感',
  title: '主题',
  top: '上装',
  type: '类型',
  wardrobe: '服装',
}

const chinesePhrases: Record<string, string> = {
  'camera angle': '拍摄角度为',
  'critical constraint': '须满足以下要求：',
  'decor elements': '场景中摆放',
  'negative prompt': '避免以下内容：',
  action: '动作是',
  expression: '表情',
  framing: '取景采用',
  garment: '穿着',
  lighting: '光线为',
  style: '风格采用',
  title: '主题为',
}

/**
 * 解析单段 JSON 文本；借助 reviver 的 `context.source` 保留原始数字字面量（防止大种子号或小数精度丢失）。
 */
function parseDocument(source: string): unknown {
  return JSON.parse(source, (_key, value: unknown, context?: { source?: string }) =>
    typeof value === 'number' ? context?.source ?? String(value) : value,
  )
}

/**
 * 容错解析单段或多段拼接的 JSON 提示词；若末尾缺少闭合括号会自动补齐并校验结构完整性。
 */
function parseDocuments(source: string): unknown[] {
  try {
    return [parseDocument(source)]
  } catch {
    // 部分导入来源会拼接多个 JSON 变体或截断末尾闭合括号，以下按括号栈逐段切分并做严格校验。
  }

  const documents: unknown[] = []
  const closing: string[] = []
  let start = 0
  for (const match of source.matchAll(/"(?:\\[\s\S]|[^"\\])*"|[{}\[\]]/g)) {
    const [token] = match
    if (token === '{' || token === '[') {
      closing.push(token === '{' ? '}' : ']')
    } else if (token === '}' || token === ']') {
      if (closing.pop() !== token) return []
      if (closing.length) continue
      const end = match.index + token.length
      documents.push(parseDocument(source.slice(start, end)))
      start = end
    }
  }
  const rest = source.slice(start).trim()
  if (rest) {
    if (!closing.length) return []
    documents.push(parseDocument(rest + closing.reverse().join('')))
  }
  return documents
}

/** 将驼峰/下划线/短横线字段名拆分为空格分隔的自然词组 */
function fieldName(key: string) {
  return key.replace(/([a-z0-9])([A-Z])/g, '$1 $2').replace(/[_-]+/g, ' ').trim()
}

/** 根据目标语种查表映射字段展示标题，未命中词典时首字母大写回退 */
function fieldLabel(key: string, chinese: boolean) {
  const words = fieldName(key)
  const name = words.toLowerCase()
  const labels = chinese ? chineseLabels : englishLabels
  return Object.hasOwn(labels, name) ? labels[name]! : words.charAt(0).toUpperCase() + words.slice(1)
}

/** 补齐句末标点（已有终止符时保持原样） */
function sentence(text: string, chinese: boolean) {
  return /[。！？.!?…]$/.test(text) ? text : text + (chinese ? '。' : '.')
}

/** 判断值是否为非数组普通对象节点 */
function isGroup(value: unknown): value is Record<string, unknown> {
  return typeof value === 'object' && value !== null && !Array.isArray(value)
}

/** 将单个字段及其文本值拼装为自然语言短句 */
function fieldSentence(key: string, body: string, chinese: boolean) {
  const name = fieldName(key).toLowerCase()
  const label = fieldLabel(key, chinese)
  if (proseFields.has(name) || !label) return sentence(body, chinese)
  const phrase = chinese
    ? Object.hasOwn(chinesePhrases, name) ? chinesePhrases[name]! : label + '为'
    : label + ': '
  return sentence(phrase + body, chinese)
}

/** 递归将 JSON 任意节点序列化为可读文本（数组、嵌套对象、空值与布尔值按语种格式化） */
function describe(value: unknown, chinese: boolean): string {
  if (Array.isArray(value)) {
    const parts = value.map(item => describe(item, chinese)).filter(Boolean)
    return parts.join(value.some(item => isGroup(item) || Array.isArray(item)) ? '\n' : chinese ? '、' : ', ')
  }
  if (isGroup(value)) {
    return Object.entries(value).map(([key, child]) => {
      const body = describe(child, chinese)
      if (!body) return ''
      const label = fieldLabel(key, chinese)
      if (isGroup(child) || (Array.isArray(child) && child.some(isGroup))) {
        return '\n' + label + (chinese ? '：' : '\n') + body
      }
      return fieldSentence(key, body, chinese)
    }).filter(Boolean).join(chinese ? '' : ' ').trim().replace(/ *\n */g, '\n')
  }
  if (value === null) return chinese ? '未指定' : 'Unspecified'
  if (typeof value === 'boolean') return value ? (chinese ? '是' : 'Yes') : (chinese ? '否' : 'No')
  return String(value).trim()
}

/** 将解析后的 JSON 树拍平为带可选小标题的展示段落列表 */
function paragraphsFrom(value: unknown, chinese: boolean): PromptParagraph[] {
  if (Array.isArray(value)) return value.flatMap(item => paragraphsFrom(item, chinese))
  if (!isGroup(value)) {
    const body = describe(value, chinese)
    return body ? [{ body }] : []
  }

  const entries = Object.entries(value)
  if (entries.length === 1 && containers.has(fieldName(entries[0]![0]).toLowerCase())) {
    return paragraphsFrom(entries[0]![1], chinese)
  }

  const paragraphs: PromptParagraph[] = []
  let sentences: string[] = []
  const addSentences = () => {
    if (sentences.length) paragraphs.push({ body: sentences.join(chinese ? '' : ' ') })
    sentences = []
  }
  for (const [key, child] of entries) {
    const body = describe(child, chinese)
    if (!body) continue
    const name = fieldName(key).toLowerCase()
    const label = fieldLabel(key, chinese)
    if (containers.has(name) && isGroup(child)) {
      addSentences()
      paragraphs.push(...paragraphsFrom(child, chinese))
    } else if (isGroup(child) || (Array.isArray(child) && child.some(isGroup)) || proseFields.has(name)) {
      addSentences()
      paragraphs.push({ heading: proseFields.has(name) ? undefined : label, body })
    } else {
      sentences.push(fieldSentence(key, body, chinese))
    }
  }
  addSentences()
  return paragraphs
}

/**
 * 将结构化 JSON 提示词转换为易读的中/英文自然语言段落；非 JSON 或解析失败时原样回退，绝不猜测改写原文。
 *
 * @param text     原始提示词文本
 * @param language 提示词语种（以 `zh` 开头时按中文标签与连接短语输出）
 */
export function presentPrompt(text: string, language: string): PromptPresentation {
  const trimmed = text.trim()
  const unwrapped = trimmed.startsWith('<span') && trimmed.endsWith('</span>')
    ? trimmed.replace(importSpans, '')
    : trimmed
  const body = (unwrapped.match(jsonFence)?.[1] ?? unwrapped).trim().replace(jsonLabel, '')
  if (!/^[{\[]/.test(body)) return { text, paragraphs: [] }

  try {
    const chinese = /^zh(?:-|$)/i.test(language)
    const paragraphs = parseDocuments(body).flatMap(value => paragraphsFrom(value, chinese))
    if (paragraphs.length) {
      return {
        text: paragraphs.map(({ heading, body }) => heading ? heading + '\n' + body : body).join('\n\n'),
        paragraphs,
      }
    }
  } catch {
    // 解析失败时原样保留源文本，避免错误拆解破坏用户可复制的提示词。
  }
  return { text, paragraphs: [] }
}

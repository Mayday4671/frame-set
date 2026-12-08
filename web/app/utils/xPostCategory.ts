/** 各分类的关键词启发式匹配规则，用于 X 帖子导入时自动推荐分类 */
const categoryHints: Record<string, RegExp> = {
  portrait: /人像|肖像|写真|头像特写|portrait|headshot/i,
  landscape: /山脉|山谷|湖泊|海岸|雪山|日出|自然景观|landscape|seascape/i,
  product: /产品摄影|产品渲染|商品展示|包装设计|产品海报|product (?:photo|render|design)|packshot/i,
  concept: /概念设定|角色设定|世界观|场景设定|concept art|character design/i,
  illustration: /动漫|漫画|二次元|插画|水彩画|anime|manga|illustration/i,
  architecture: /室内设计|建筑外观|建筑摄影|空间设计|建筑立面|interior design|architectur/i,
}

/**
 * 基于标题（高权重）与正向提示词前 1200 字（排除负面提示词）综合打分，自动推荐最匹配的分类编码。
 */
export function suggestXPostCategory(options: { value: string; label: string }[], title: string, prompt: string) {
  const description = prompt.split(/(?:负面|反向)提示词\s*[:：]|negative prompt\s*:/i, 1)[0]!.slice(0, 1200)
  const fallback = options.find(option => option.value === 'uncategorized')?.value ?? ''
  let value = fallback
  let bestScore = 0
  for (const option of options) {
    if (option.value === fallback) continue
    const hint = Object.hasOwn(categoryHints, option.value) ? categoryHints[option.value] : undefined
    const score = Number(title.includes(option.label)) * 8 + Number(Boolean(hint?.test(title))) * 4
      + Number(description.includes(option.label)) * 2 + Number(Boolean(hint?.test(description)))
    if (score > bestScore) {
      bestScore = score
      value = option.value
    }
  }
  return value
}

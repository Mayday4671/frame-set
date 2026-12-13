/**
 * 上游 AI 生图服务商错误响应中文化与脱敏翻译工具。
 * 统一映射安全审核拦截分类、HTTP 状态码与常见英文报错，并剔除客服引导与内部追踪 ID。
 */
const moderationCategories = new Map([
  ['sexual', '性相关内容'],
  ['sexual_minors', '涉及未成年人的性内容'],
  ['violence', '暴力内容'],
  ['violence_graphic', '血腥暴力内容'],
  ['hate', '仇恨内容'],
  ['harassment', '骚扰内容'],
  ['self_harm', '自残内容'],
  ['illicit', '违法活动相关内容'],
])

const providerErrorTranslations: ReadonlyArray<readonly [RegExp, string]> = [
  [/(?:missing|no) api key|api key[^.\n]*\b(?:is required|not provided)\b/i, '生图请求缺少服务商的 API 密钥。'],
  [/api key[^.\n]*\b(?:expired|revoked)\b/i, '服务商的 API 密钥已失效。'],
  [/invalid[_ ]api[_ ]key|incorrect api key|api key[^.\n]*\b(?:invalid|not valid)\b|invalid authentication credentials/i, '服务商的 API 密钥或鉴权凭证无效。'],
  [/unsupported[_ ]country|(?:country|region|territory)[^.\n]*(?:not supported|restricted)/i, '服务商暂未在当前地区开放此接口。'],
  [/insufficient[_ ](?:quota|credits|balance)|quota[_ ]exceeded|exceeded your current quota|billing[_ ]hard[_ ]limit|not enough credits|out of credits|credit balance is too low/i, '生图服务的调用额度或账户余额不足。'],
  [/rate[_ ]limit(?:[_ ]exceeded)?|too many requests|requests per minute limit/i, '生图请求达到服务商的频率限制。'],
  [/organization[^.\n]*must be verified|must verify your organization|organization verification[^.\n]*required/i, '服务商要求先完成组织验证。'],
  [/api[^.\n]*(?:has not been used in project|is disabled for (?:the |this )?project)|api not enabled/i, '服务商项目尚未启用生图接口。'],
  [/model[_ ]not[_ ]found|invalid[_ ]model|unsupported[_ ]model|(?:\bmodel\b|models\/)[^.\n]*(?:does not exist|not found|not available|not supported|do not have access)|(?:does not|do not) have access to (?:the |this )?model/i, '当前账号或接口无法使用所选模型。'],
  [/permission[_ ]denied|access[_ ]denied|not authorized|insufficient permissions|does not have permission/i, '当前账号没有调用此生图接口的权限。'],
  [/invalid[_ ]image[_ ]format|unsupported[_ ]image[_ ]format|(?:image format|image type|mime type)[^.\n]*(?:not supported|invalid)|unsupported (?:media|mime|image) type/i, '服务商不支持这张图片的文件格式。'],
  [/invalid[_ ]base64|(?:failed to|unable to|cannot|could not) decode (?:the |an )?image|invalid image data|image is corrupt/i, '参考图无法解码或文件已损坏。'],
  [/(?:failed to|unable to|cannot|could not) (?:download|fetch|retrieve) (?:the |an )?image|image[_ ]download[_ ]failed|(?:image url|image link)[^.\n]*(?:unreachable|inaccessible|invalid|download failed|not accessible)/i, '服务商无法读取参考图链接。'],
  [/\bimage upload[^.\n]*(?:failed|did not finish|did not complete)/i, '参考图上传未完成。'],
  [/(?:reference|input) image[^.\n]*(?:could not be processed|processing failed)|(?:failed to|unable to|cannot|could not) process (?:the |an )?image/i, '服务商无法处理参考图。'],
  [/invalid[_ ]image(?:\b|\.)|(?:reference|input) image[^.\n]*(?:is invalid|not valid)/i, '参考图未通过服务商校验。'],
  [/invalid[_ ]aspect[_ ]ratio|unsupported[_ ]aspect[_ ]ratio|aspect ratio[^.\n]*(?:not supported|invalid|out of range)/i, '服务商不支持当前画幅比例。'],
  [/too many (?:input |reference )?images|(?:maximum|too large a) number of (?:input |reference )?images|number of (?:input |reference )?images[^.\n]*(?:exceeds|at most)/i, '参考图数量超过服务商上限。'],
  [/image (?:file )?(?:size is )?too (?:big|large)|image (?:file )?size[^.\n]*(?:exceeds|too large)|file size[^.\n]*exceeds/i, '参考图文件超过服务商的大小限制。'],
  [/prompt[_ ]too[_ ]long|prompt (?:is )?too long|prompt length[^.\n]*(?:exceeds|too long|must be at most)|context[_ ]length[_ ]exceeded/i, '提示词超过服务商的长度限制。'],
  [/empty[_ ]prompt|prompt (?:is required|is empty|cannot be empty|must not be empty)/i, '服务商要求提供提示词。'],
  [/invalid[_ ]json|malformed json|invalid json payload|could not parse[^.\n]*json/i, '服务商无法解析请求的数据格式。'],
  [/payload[_ ]too[_ ]large|request entity too large|request body[^.\n]*too large/i, '生图请求超过服务商的大小限制。'],
  [/deadline[_ ]exceeded|upstream timeout|gateway timeout|request timed out|request timeout/i, '生图服务商响应超时。'],
  [/overloaded|service[_ ]unavailable|service is not available|capacity (?:limit|exceeded)|model is currently busy/i, '生图服务商当前繁忙或暂时不可用。'],
  [/internal[_ ]server[_ ]error|internal error|bad gateway/i, '生图服务商内部出错。'],
  [/^\s*生图服务商拒绝了请求，请检查全局配置与服务商状态。\s*$/, '服务商拒绝了生图请求，未提供具体原因。'],
  [/^\s*无法读取生图服务响应，请检查服务商或服务器网络。\s*$/, '无法读取生图服务响应。'],
]

const statusReasons: Partial<Record<number, string>> = {
  401: '服务商鉴权失败。',
  403: '服务商拒绝了此账号的访问。',
  404: '生图接口或请求的资源不存在。',
  408: '生图请求超时。',
  413: '生图请求超过服务商的大小限制。',
  415: '服务商不支持请求的数据格式。',
  422: '请求参数未通过服务商校验。',
  429: '生图请求达到服务商的频率限制。',
  500: '生图服务商内部出错。',
  502: '无法获取有效的生图服务响应。',
  503: '生图服务商暂时不可用。',
  504: '生图服务商响应超时。',
}

const supportPreface = String.raw`if (?:you (?:believe|think) this (?:is|was) (?:an error|a mistake)|(?:the|this) (?:issue|error|problem) persists|you need (?:help|assistance))|for (?:help|assistance|more information)`
const supportAction = String.raw`(?:contact|reach out to) (?:us|(?:customer |technical |our |[\w.-]+ )?support)\b|(?:open|file|submit) (?:a )?support ticket\b|visit (?:our )?(?:help cent(?:er|re)|support (?:site|page)|(?:https?:\/\/)?(?:help|support)\.[\w.-]+)`
const supportInstruction = new RegExp(
  String.raw`\s*(?:\b(?:${supportPreface})[,，]?\s*)?\b(?:please\s+)?(?:${supportAction})[^\n。！？]*?(?:[。！？]|\.(?=\s|$)|(?=\n|$))`,
  'gi',
)

function cleanProviderErrorDetail(detail: string) {
  return detail
    .replace(/^\s*\[?HTTP\s+\d{3}\]?(?:\s+(?:bad request|unauthorized|forbidden|not found|too many requests|internal server error))?\s*[:：.。-]?\s*/i, '')
    .replace(supportInstruction, '')
    .replace(/\s*(?:(?:如需帮助|如有疑问|如果问题仍然存在)[，,]?\s*)?(?:请(?:联系|咨询)|(?:联系|咨询)(?=(?:平台|官方|技术)?客服))(?:平台|官方|技术)?(?:客服|技术支持)[^\n。！？]*(?:[。！？]|$)/g, '')
    .replace(/\s*[,;，；(（\[]?\s*(?:(?:(?:please\s+)?(?:include|provide|quote)|with)\s+(?:(?:the|this|your)\s+)?)?["'`]?(?:\b(?:x[-_](?:[\da-z]+[-_])*)?(?:request|trace|correlation|log)[-_ ]*id\b|(?:请求|追踪|日志)\s*(?:id|编号))["'`]?\s*(?:[:：=#]|\bis\b)?\s*["'`]?[-\w]+(?:\.[-\w]+)*["'`]?(?:\s*[)）\]])?(?:\s+(?:when (?:contacting|reaching out to)|to) (?:support|us)\b)?[.。]?/gi, '')
    .replace(/\b(?:req|trace|corr)[_-][\w-]{8,}\b/gi, '')
    .replace(/^[\s,;，；.。]+|[\s,;，；]+$/g, '')
}

function rejectedSizeMessage(detail: string) {
  const dimensions = detail.match(/\b\d+\s*[x×*]\s*\d+\b/gi)
  if (!dimensions || !/invalid|unsupported|not supported/i.test(detail)
    || !/\b(?:size|resolution|dimensions?)\b|invalid value:\s*['"]?\d+\s*[x×*]\s*\d+/i.test(detail)) return ''

  const [requested, ...supported] = dimensions.map(dimension => dimension.replace(/\s*[x×*]\s*/i, ' × '))
  const resolutions = /supported (?:values|sizes)/i.test(detail) && supported.length
    ? `可用尺寸包括 ${[...new Set(supported)].join('、')}。` : ''
  return `服务商不支持当前请求的图片尺寸 ${requested}。${resolutions}`
}

/** 公共代理只返回本地翻译。后台可保留已由 Java 服务脱敏的业务错误说明。 */
export function imageProviderError(status: number, detail: string, code: string, moderationStage: string, trustedDetail = false) {
  const cleanDetail = cleanProviderErrorDetail(detail)
  const reason = `${code} ${cleanDetail}`
  if (/moderation[_ ]blocked|content[_ ]policy[_ ]violation|content filter|safety system|safety_violations|data_inspection_failed|(?:prompt|input image|output image)[^.\n]*violates[^.\n]*(?:safety|content policy)/i.test(reason)) {
    const categories = cleanDetail.match(/safety_violations\s*[:=]\s*\[([^\]]*)\]/i)?.[1] ?? ''
    const labels = categories.split(',').map(category =>
      moderationCategories.get(category.toLowerCase().trim().replace(/["']/g, '').replace(/[-/]/g, '_')),
    ).filter(Boolean)
    const stageHint = moderationStage === 'input' ? '（输入阶段）'
      : moderationStage === 'output' ? '（输出阶段）' : ''
    return `服务商安全审核拦截了本次生成${stageHint}。${labels.length ? `审核命中${labels.join('、')}。` : ''}`
  }

  const sizeMessage = rejectedSizeMessage(cleanDetail)
  if (sizeMessage) return sizeMessage

  const missing = cleanDetail.match(/\bmissing required (?:parameter|field)\s*:?\s*['"`]?([\w.\[\]-]+)/i)
  if (missing && !trustedDetail) return '生图请求缺少必填参数，请检查模型配置。'
  if (missing) return `生图请求缺少必填参数 ${missing[1]?.replace(/\.$/, '')}。`
  const unsupported = cleanDetail.match(/\b(?:unknown|unrecognized|unsupported) (?:parameter|field|name)\s*:?\s*['"`]?([\w.\[\]-]+)/i)
  if (unsupported && !trustedDetail) return '当前模型不支持所选参数，请检查模型配置。'
  if (unsupported) return `服务商不支持参数 ${unsupported[1]?.replace(/\.$/, '')}。`

  const translation = providerErrorTranslations.find(([pattern]) => pattern.test(reason))
  if (translation) return translation[1]

  if (trustedDetail && cleanDetail && !/^(?:bad request|unauthorized|forbidden|not found)[.。]?$/i.test(cleanDetail)) return cleanDetail
  return statusReasons[status] ?? '服务商拒绝了生图请求。'
}

/** 全局系统配置项支持的值类型 */
export type SettingValueType = 'BOOLEAN' | 'INTEGER' | 'STRING' | 'SELECT' | 'SECRET'

/** 枚举型配置项的下拉选项 */
export interface SettingOption {
  /** 提交给后端的编码值 */
  value: string
  /** 界面展示的中文文案 */
  label: string
}

/** 后台全局配置页单条配置项元数据与当前值 */
export interface SystemSettingItem {
  /** 配置唯一键（如 `security.login_captcha_admin`） */
  key: string
  /** 所属配置分组标识 */
  group: string
  /** 配置项中文名称 */
  label: string
  /** 配置项作用说明与风险提示 */
  description: string
  /** 值类型，决定前端配置组件渲染的输入控件 */
  valueType: SettingValueType
  /** 当前持久化值（未配置时为默认值） */
  value: string
  /** 系统内置默认值 */
  defaultValue: string
  /** 是否通过公开接口下发给前台 */
  publicReadable: boolean
  /** 整数型配置的最小允许值 */
  min: number | null
  /** 整数型配置的最大允许值 */
  max: number | null
  /** 枚举型配置的可选项列表 */
  options: SettingOption[]
  /** 最近修改人用户名 */
  updatedBy: string | null
  /** 最近修改时间（ISO-8601） */
  updatedAt: string | null
}

/** 后台全局配置分组视图 */
export interface SystemSettingGroup {
  /** 分组唯一标识 */
  key: string
  /** 分组中文标题 */
  label: string
  /** 分组说明 */
  description: string
  /** 分组下包含的全部配置项 */
  items: SystemSettingItem[]
}

/** 前台公开可见的系统配置开关集合 */
export interface PublicSystemSettings {
  /** 是否开启后台管理员登录滑块验证 */
  loginCaptchaAdmin: boolean
  /** 是否开启前台用户登录/注册滑块验证 */
  loginCaptchaUser: boolean
  /** 是否允许前台匿名提交问题反馈 */
  feedbackEnabled: boolean
  /** 后台是否已开启并配置完成 AI 提示词优化功能 */
  promptOptimizeEnabled: boolean
}

/** 服务端下发的拼图滑块挑战数据结构（不含目标 X 坐标） */
export interface SliderCaptchaChallenge {
  /** 单次挑战唯一令牌 */
  token: string
  /** 带缺口槽的背景图 Base64 PNG */
  backgroundImage: string
  /** 独立透明拼图块 Base64 PNG */
  pieceImage: string
  /** 背景图原始宽度（像素） */
  width: number
  /** 背景图原始高度（像素） */
  height: number
  /** 拼图块画布尺寸（像素） */
  pieceSize: number
  /** 拼图块纵坐标偏移量（像素） */
  y: number
}

/** 滑块验证成功后返回的一次性凭证 */
export interface SliderCaptchaVerifyResponse {
  /** 单次消费的验证凭证，提交登录/注册时附带 */
  ticket: string
}

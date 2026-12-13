// From https://registry.inspira-ui.com/animated-tabs.json. See LICENSE.
/** 定义选项卡标识、面板组件和传入属性。 */
import type { Component } from 'vue'

export interface AnimatedTab {
  title: string
  value: string
  /** 面板背景样式，也可通过内容插槽自定义。 */
  panelClassName?: string
  /** 可选的面板组件，调用方提供内容插槽时优先使用插槽。 */
  content?: Component
  /** 传入面板组件的属性。 */
  contentProps?: Record<string, unknown>
}

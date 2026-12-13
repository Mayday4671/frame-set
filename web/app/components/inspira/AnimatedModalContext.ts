// From https://registry.inspira-ui.com/animated-modal.json. See LICENSE.
/** 在弹窗子组件间共享打开状态和关闭操作。 */
import type { InjectionKey, Ref } from 'vue'

export interface AnimatedModalContext {
  open: Ref<boolean>
  setOpen: (open: boolean) => void
  openModal: () => void
  closeModal: () => void
  toggle: () => void
}

export const ANIMATED_MODAL_KEY: InjectionKey<AnimatedModalContext> = Symbol('AnimatedModal')

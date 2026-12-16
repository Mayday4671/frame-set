<script setup lang="ts">
/**
 * 服务端真实拼图滑块验证码组件。
 * 从 `/api/v1/captcha/slider` 拉取由后端生成的缺口背景图与拼块图，支持鼠标、触屏及键盘方向键 + Enter 无障碍操作，
 * 松手或确认后提交至 `/api/v1/captcha/slider/verify` 换取单次消费的验证凭证（ticket）。
 */
import { Check, ChevronRight, RefreshCw, ShieldCheck, X } from '@lucide/vue'
import { useElementSize } from '@vueuse/core'
import type { SliderCaptchaChallenge, SliderCaptchaVerifyResponse } from '~/types/settings'

const props = defineProps<{
  /** 是否禁用交互（例如登录表单提交中） */
  disabled?: boolean
}>()

const emit = defineEmits<{
  /** 滑块验证通过并获得一次性服务端凭证 */
  verified: [ticket: string]
  /** 凭证被重置或失效 */
  cleared: []
}>()

const stageEl = useTemplateRef<HTMLElement>('stageEl')
const { width: stageWidth } = useElementSize(stageEl)

const challenge = ref<SliderCaptchaChallenge | null>(null)
const loading = ref(false)
const verifying = ref(false)
const verified = ref(false)
const failed = ref(false)
const errorMessage = ref('')
const dragOffset = ref(0)
const dragging = ref(false)
let dragStartX = 0
let dragStartedAt = 0
let activePointerId: number | null = null
let retryTimer: ReturnType<typeof setTimeout> | undefined
let challengeController: AbortController | undefined
let verifyController: AbortController | undefined

const scale = computed(() => {
  if (!challenge.value || !stageWidth.value) return 1
  return stageWidth.value / challenge.value.width
})
const maxLogicalOffset = computed(() => challenge.value ? Math.max(0, challenge.value.width - challenge.value.pieceSize) : 0)
const maxTrackOffset = computed(() => maxLogicalOffset.value * scale.value)
const thumbLeft = computed(() => Math.max(0, Math.min(maxTrackOffset.value, dragOffset.value)))
const logicalOffset = computed(() => Math.round(thumbLeft.value / (scale.value || 1)))
const pieceLeftPct = computed(() => challenge.value ? `${(thumbLeft.value / (challenge.value.width * scale.value)) * 100}%` : '0%')
const pieceTopPct = computed(() => challenge.value ? `${(challenge.value.y / challenge.value.height) * 100}%` : '0%')
const pieceWidthPct = computed(() => challenge.value ? `${(challenge.value.pieceSize / challenge.value.width) * 100}%` : '18%')

/** 清理自动重拉定时器 */
function clearRetryTimer() {
  if (retryTimer) clearTimeout(retryTimer)
  retryTimer = undefined
}

/** 取消全部在途拼图拉取/校验请求与重试定时器 */
function abortAll() {
  clearRetryTimer()
  challengeController?.abort()
  challengeController = undefined
  verifyController?.abort()
  verifyController = undefined
}

/** 拉取一次新的拼图挑战并重置拖动状态 */
async function loadChallenge() {
  abortAll()
  const controller = new AbortController()
  challengeController = controller
  loading.value = true
  verifying.value = false
  verified.value = false
  failed.value = false
  errorMessage.value = ''
  dragOffset.value = 0
  dragging.value = false
  activePointerId = null
  dragStartedAt = 0
  emit('cleared')
  try {
    const next = await $fetch<SliderCaptchaChallenge>('/api/v1/captcha/slider', {
      retry: 0,
      cache: 'no-store',
      signal: controller.signal,
    })
    if (challengeController === controller) {
      challenge.value = next
    }
  } catch {
    if (!controller.signal.aborted) {
      errorMessage.value = '滑块验证码加载失败，请点击刷新重试。'
    }
  } finally {
    if (challengeController === controller) {
      challengeController = undefined
      loading.value = false
    }
  }
}

/** 供父表单在登录失败后重置滑块并刷新新拼图 */
function reset() {
  void loadChallenge()
}

/** 开始拖动滑块（失败待刷新态禁止继续拖动已失效挑战） */
function startDrag(event: PointerEvent) {
  if (props.disabled || loading.value || verifying.value || verified.value || failed.value || !challenge.value || event.button !== 0) return
  clearRetryTimer()
  const target = event.currentTarget as HTMLElement | null
  target?.setPointerCapture(event.pointerId)
  activePointerId = event.pointerId
  dragging.value = true
  errorMessage.value = ''
  dragStartX = event.clientX - dragOffset.value
  dragStartedAt = Date.now()
}

/** 拖动过程中实时更新拼块偏移量 */
function moveDrag(event: PointerEvent) {
  if (!dragging.value || activePointerId !== event.pointerId) return
  const raw = event.clientX - dragStartX
  dragOffset.value = Math.max(0, Math.min(maxTrackOffset.value, raw))
}

/** 提交当前逻辑偏移量与耗时至服务端校验 */
async function submitOffset(offsetX: number, durationMs: number) {
  if (!challenge.value || verifying.value || verified.value) return
  verifyController?.abort()
  const controller = new AbortController()
  verifyController = controller
  verifying.value = true
  try {
    const res = await $fetch<SliderCaptchaVerifyResponse>('/api/v1/captcha/slider/verify', {
      method: 'POST',
      body: { token: challenge.value.token, offsetX, durationMs },
      retry: 0,
      signal: controller.signal,
    })
    if (verifyController !== controller) return
    verified.value = true
    failed.value = false
    errorMessage.value = ''
    emit('verified', res.ticket)
  } catch (error) {
    if (controller.signal.aborted) return
    const detail = (error as { data?: { detail?: string } })?.data?.detail
    failed.value = true
    errorMessage.value = detail || '拼图未对齐，请重试。'
    emit('cleared')
    clearRetryTimer()
    retryTimer = setTimeout(() => {
      retryTimer = undefined
      if (!verified.value) void loadChallenge()
    }, 650)
  } finally {
    if (verifyController === controller) {
      verifyController = undefined
      verifying.value = false
    }
  }
}

/** 松手或丢失指针捕获后换算逻辑偏移像素并提交后端校验 */
async function endDrag(event: PointerEvent) {
  if (!dragging.value || activePointerId !== event.pointerId) return
  dragging.value = false
  activePointerId = null
  if (!challenge.value) return

  const offsetX = Math.round(dragOffset.value / (scale.value || 1))
  const durationMs = Math.max(0, Date.now() - dragStartedAt)
  if (offsetX < 10) {
    dragOffset.value = 0
    return
  }
  await submitOffset(offsetX, durationMs)
}

/** 支持键盘方向键微调滑块并用 Enter/Space 提交验证，满足无障碍键盘访问要求 */
function handleKeydown(event: KeyboardEvent) {
  if (props.disabled || loading.value || verifying.value || verified.value || failed.value || !challenge.value) return
  const step = (event.shiftKey ? 14 : 4) * (scale.value || 1)
  if (event.key === 'ArrowRight') {
    event.preventDefault()
    if (!dragStartedAt) dragStartedAt = Date.now()
    dragOffset.value = Math.min(maxTrackOffset.value, dragOffset.value + step)
  } else if (event.key === 'ArrowLeft') {
    event.preventDefault()
    if (!dragStartedAt) dragStartedAt = Date.now()
    dragOffset.value = Math.max(0, dragOffset.value - step)
  } else if (event.key === 'Home') {
    event.preventDefault()
    dragOffset.value = 0
  } else if (event.key === 'Enter' || event.key === ' ') {
    event.preventDefault()
    const offsetX = Math.round(dragOffset.value / (scale.value || 1))
    if (offsetX < 10) return
    const durationMs = Math.max(200, dragStartedAt ? Date.now() - dragStartedAt : 300)
    void submitOffset(offsetX, durationMs)
  }
}

onMounted(() => { void loadChallenge() })
onBeforeUnmount(abortAll)
defineExpose({ reset, refresh: loadChallenge })
</script>

<template>
  <div class="slider-captcha rounded-xl border border-border bg-muted/40 p-3 select-none" :aria-busy="loading || verifying">
    <div class="mb-2 flex items-center justify-between gap-2 text-xs text-muted-foreground">
      <span class="inline-flex items-center gap-1.5 font-medium text-foreground">
        <ShieldCheck class="size-3.5 text-primary" aria-hidden="true" />
        安全验证
      </span>
      <button type="button"
              class="inline-flex items-center gap-1 rounded px-1.5 py-0.5 text-xs text-muted-foreground transition-colors hover:bg-accent hover:text-foreground disabled:opacity-50"
              :disabled="disabled || loading || verifying"
              aria-label="刷新滑块拼图"
              @click="loadChallenge">
        <RefreshCw class="size-3" :class="{ 'animate-spin': loading }" aria-hidden="true" />
        换一张
      </button>
    </div>

    <div ref="stageEl"
         class="relative aspect-[32/15] w-full overflow-hidden rounded-lg border border-border/80 bg-muted">
      <template v-if="challenge">
        <img :src="challenge.backgroundImage" alt="滑块验证背景图" draggable="false"
             class="pointer-events-none block size-full object-cover">
        <img :src="challenge.pieceImage" alt="" aria-hidden="true" draggable="false"
             class="pointer-events-none absolute top-0 left-0 drop-shadow-[0_2px_6px_rgba(0,0,0,0.45)]"
             :style="{ left: pieceLeftPct, top: pieceTopPct, width: pieceWidthPct }">
      </template>
      <div v-else class="grid size-full place-items-center text-xs text-muted-foreground">
        {{ loading ? '正在生成安全拼图…' : '暂未加载验证拼图' }}
      </div>
      <div v-if="verified"
           class="absolute inset-0 flex items-center justify-center bg-emerald-600/20 backdrop-blur-[1px]">
        <span class="inline-flex items-center gap-1.5 rounded-full bg-emerald-600 px-3 py-1 text-xs font-medium text-white shadow-sm">
          <Check class="size-3.5" aria-hidden="true" /> 验证通过
        </span>
      </div>
    </div>

    <div class="relative mt-2.5 h-10 overflow-hidden rounded-lg border bg-background/90"
         :class="verified ? 'border-emerald-500/60' : failed ? 'border-destructive/60' : 'border-border'">
      <div class="pointer-events-none absolute inset-y-0 left-0 transition-colors"
           :class="verified ? 'bg-emerald-500/18' : failed ? 'bg-destructive/15' : 'bg-primary/15'"
           :style="{ width: `${thumbLeft + 20}px` }" />
      <div class="pointer-events-none grid size-full place-items-center px-10 text-xs font-medium"
           :class="verified ? 'text-emerald-600 dark:text-emerald-400' : failed ? 'text-destructive' : 'text-muted-foreground'">
        <span v-if="verified">验证通过，可继续提交</span>
        <span v-else-if="verifying">正在校验拼图位置…</span>
        <span v-else-if="failed">{{ errorMessage || '未对齐，请重试' }}</span>
        <span v-else>向右拖动滑块或使用方向键完成拼图</span>
      </div>
      <button type="button"
              role="slider"
              :aria-valuemin="0"
              :aria-valuemax="maxLogicalOffset"
              :aria-valuenow="logicalOffset"
              :aria-valuetext="verified ? '已通过验证' : `当前偏移 ${logicalOffset} 像素，按左右方向键调整，按回车提交`"
              class="absolute top-0.5 bottom-0.5 left-0.5 flex w-10 touch-none items-center justify-center rounded-md border shadow-xs transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring disabled:cursor-not-allowed"
              :class="verified
                ? 'border-emerald-500 bg-emerald-600 text-white'
                : failed
                  ? 'border-destructive bg-destructive text-destructive-foreground'
                  : dragging
                    ? 'cursor-grabbing border-primary bg-primary text-primary-foreground'
                    : 'cursor-grab border-border bg-card text-foreground hover:border-primary/60'"
              :style="{ transform: `translateX(${thumbLeft}px)` }"
              :disabled="disabled || loading || verifying || verified || failed || !challenge"
              aria-label="向右拖动滑块或按方向键对齐拼图后按回车提交"
              @pointerdown="startDrag"
              @pointermove="moveDrag"
              @pointerup="endDrag"
              @pointercancel="endDrag"
              @lostpointercapture="endDrag"
              @keydown="handleKeydown">
        <Check v-if="verified" class="size-4" aria-hidden="true" />
        <X v-else-if="failed" class="size-4" aria-hidden="true" />
        <ChevronRight v-else class="size-4" aria-hidden="true" />
      </button>
    </div>

    <p v-if="errorMessage && !failed" class="mt-1.5 text-xs text-destructive" role="alert">{{ errorMessage }}</p>
  </div>
</template>

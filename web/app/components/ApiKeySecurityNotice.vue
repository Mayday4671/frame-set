<script setup lang="ts">
import { Lock, Radio, ServerOff, ShieldCheck, Trash2 } from '@lucide/vue'
import { useToastManager } from 'reka-ui'
import type { ImageApiKeyPersistence } from '~/composables/useImageApiConfig'

/**
 * API Key 安全承诺与本地密钥控制面板。
 * 在「合成台 API 配置弹窗」与「/api-settings 完整配置页」复用，
 * 透明告知用户密钥不入库/默认直连/地址绑定机制，并提供暂存策略切换与一键清除全部密钥能力。
 */
const props = withDefaults(defineProps<{
  /** 当前弹窗/表单中是否已开启服务端代理（用于实时反映流量路径文案） */
  proxyEnabled?: boolean
  /** 紧凑模式（用于弹窗内省空间排布） */
  compact?: boolean
}>(), {
  proxyEnabled: false,
  compact: false,
})

const emit = defineEmits<{
  cleared: []
}>()

const { keyPersistence, savedKeyCount, setKeyPersistence, clearAllKeys } = useImageApiConfig()
const { add: notify } = useToastManager()

const persistenceOptions = [
  { value: 'session', label: '本标签页会话（关页清除）' },
  { value: 'memory', label: '纯内存暂存（刷新即清除）' },
]

const modeModel = computed<string>({
  get: () => keyPersistence.value,
  set: (value) => {
    const next: ImageApiKeyPersistence = value === 'memory' ? 'memory' : 'session'
    if (next === keyPersistence.value) return
    setKeyPersistence(next)
    notify({
      status: 'default',
      title: next === 'memory' ? '已切换为纯内存暂存模式' : '已切换为本标签页会话模式',
      description: next === 'memory'
        ? '已同步清除 sessionStorage 副本，刷新或关闭页面即销毁全部密钥。'
        : '密钥仅留在当前标签页 sessionStorage，刷新不丢、关闭标签页自动销毁。',
      duration: 4000,
    })
  },
})

/** 一键清除当前会话内存与 sessionStorage 中的全部 API Key */
function handleClearAllKeys() {
  if (!savedKeyCount.value) return
  clearAllKeys()
  emit('cleared')
  notify({
    status: 'success',
    title: '已彻底清除本页全部 API Key',
    description: '内存与浏览器会话存储中的密钥均已清空。',
  })
}
</script>

<template>
  <section class="api-security-panel" :data-compact="props.compact" aria-label="API 密钥安全说明与控制">
    <div class="api-security-head">
      <div class="flex min-w-0 items-center gap-2">
        <span class="api-security-badge-icon" aria-hidden="true">
          <ShieldCheck class="size-3.5" />
        </span>
        <div class="min-w-0">
          <h3 class="text-xs font-semibold text-foreground">密钥安全承诺 · 本地自带密钥（BYOK）</h3>
          <p class="text-[11px] text-muted-foreground">
            {{ props.proxyEnabled
              ? '当前已开启官方域名 CORS 代理：仅做无日志加密转发，服务端绝不保存你的密钥。'
              : '当前为浏览器直连模式：请求直接发往服务商，本站服务器完全接触不到你的密钥。' }}
          </p>
        </div>
      </div>

      <UiButton v-if="savedKeyCount > 0" type="button" variant="destructive-outline" size="sm"
                class="h-7 shrink-0 gap-1 px-2.5 text-[11px]"
                @click="handleClearAllKeys">
        <Trash2 class="size-3" aria-hidden="true" />
        清除全部密钥 ({{ savedKeyCount }})
      </UiButton>
    </div>

    <ul class="api-security-pillars">
      <li class="api-security-pillar">
        <ServerOff class="size-3.5 shrink-0 text-emerald-600 dark:text-emerald-400" aria-hidden="true" />
        <span><strong>绝不入库</strong> · 不上传站点后台，也不写入 <code>localStorage</code></span>
      </li>
      <li class="api-security-pillar">
        <Radio class="size-3.5 shrink-0 text-emerald-600 dark:text-emerald-400" aria-hidden="true" />
        <span><strong>默认直连</strong> · 直连服务商官方 HTTPS，代理日志自动脱敏</span>
      </li>
      <li class="api-security-pillar">
        <Lock class="size-3.5 shrink-0 text-emerald-600 dark:text-emerald-400" aria-hidden="true" />
        <span><strong>地址绑定</strong> · 更换接口地址自动作废旧密钥，防止错发</span>
      </li>
    </ul>

    <div class="api-security-mode-row">
      <div class="min-w-0">
        <span class="text-[11px] font-semibold text-foreground">密钥暂存策略</span>
        <p class="text-[11px] text-muted-foreground">
          {{ keyPersistence === 'memory'
            ? '高敏模式（公用电脑推荐）：密钥仅存页面变量，刷新或关闭标签页立即销毁。'
            : '平衡模式：密钥仅存当前标签页会话，刷新页面无需重填，关闭标签页自动清除。' }}
        </p>
      </div>
      <UiSegmentedControl v-model="modeModel" :options="persistenceOptions" label="API 密钥暂存策略"
                          class="max-w-full shrink-0 overflow-x-auto" />
    </div>
  </section>
</template>

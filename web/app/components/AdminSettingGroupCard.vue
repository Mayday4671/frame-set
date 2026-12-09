<script setup lang="ts">
import { Eye, EyeOff, KeyRound, RotateCcw, Save } from '@lucide/vue'
import { SwitchRoot, SwitchThumb } from 'reka-ui'
import type { SystemSettingGroup, SystemSettingItem } from '~/types/settings'

/**
 * 可扩展的全局系统配置分组卡片组件。
 * 根据后端配置元数据 `valueType`（BOOLEAN / INTEGER / STRING / SELECT）动态渲染对应控件，
 * 内置未保存变更高亮、单条/整组恢复默认值及保存提交能力，便于后续新增任意全局配置分组复用。
 */
const props = defineProps<{
  /** 当前渲染的配置分组元数据及配置项列表 */
  group: SystemSettingGroup
  /** 草稿值映射（key -> 当前编辑字符串值） */
  values: Record<string, string>
  /** 是否处于全局加载或保存忙碌态 */
  busy?: boolean
  /** 当前分组是否正在提交保存 */
  saving?: boolean
}>()

const emit = defineEmits<{
  /** 某条配置项草稿值发生变化 */
  'update:value': [key: string, value: string]
  /** 请求保存当前分组内的变更 */
  'save': [groupKey: string]
  /** 请求将当前分组全部配置恢复为系统默认值 */
  'reset-defaults': [groupKey: string]
}>()

/** 读取指定配置项在草稿中的当前值 */
function currentValue(item: SystemSettingItem) {
  return props.values[item.key] ?? item.value
}

/** 判断单条配置项相对已持久化的服务端值是否有未保存修改 */
function isDirty(item: SystemSettingItem) {
  return currentValue(item) !== item.value
}

/** 判断单条配置项当前值是否不同于系统内置默认值 */
function differsFromDefault(item: SystemSettingItem) {
  return currentValue(item) !== item.defaultValue
}

/** 格式化默认值提示文案 */
function formatDefault(item: SystemSettingItem) {
  if (item.valueType === 'BOOLEAN') return item.defaultValue === 'true' ? '开启' : '关闭'
  if (item.valueType === 'SELECT') {
    return item.options.find(option => option.value === item.defaultValue)?.label ?? item.defaultValue
  }
  if (item.valueType === 'SECRET') return '未配置'
  return item.defaultValue || '空'
}

/** 记录处于「正在输入新密钥」或「明文预览」态的 SECRET 配置项 */
const editingSecrets = reactive<Record<string, boolean>>({})
const revealedSecrets = reactive<Record<string, boolean>>({})

/** 判断敏感密钥项是否处于「已保存且未改动」的脱敏锁定视图 */
function isMaskedSecretLocked(item: SystemSettingItem) {
  return item.valueType === 'SECRET'
    && Boolean(item.value)
    && currentValue(item) === item.value
    && !editingSecrets[item.key]
}

/** 进入密钥替换模式，清空草稿以便输入全新密钥 */
function beginReplaceSecret(item: SystemSettingItem) {
  editingSecrets[item.key] = true
  revealedSecrets[item.key] = false
  emit('update:value', item.key, '')
}

/** 取消密钥替换并还原为服务端脱敏展示态 */
function cancelReplaceSecret(item: SystemSettingItem) {
  editingSecrets[item.key] = false
  revealedSecrets[item.key] = false
  emit('update:value', item.key, item.value)
}

watch(() => props.group.items.map(item => `${item.key}:${item.value}`).join('|'), () => {
  for (const item of props.group.items) {
    if (item.valueType === 'SECRET' && currentValue(item) === item.value) {
      editingSecrets[item.key] = false
      revealedSecrets[item.key] = false
    }
  }
})

const dirtyItems = computed(() => props.group.items.filter(isDirty))
const hasNonDefault = computed(() => props.group.items.some(differsFromDefault))
</script>

<template>
  <UiCard class="overflow-hidden">
    <header class="flex flex-wrap items-start justify-between gap-3 border-b border-border px-5 py-4">
      <div class="min-w-0 space-y-1">
        <div class="flex flex-wrap items-center gap-2">
          <h2 class="text-base font-semibold tracking-tight">{{ group.label }}</h2>
          <UiBadge v-if="dirtyItems.length" variant="warning">未保存 {{ dirtyItems.length }} 项</UiBadge>
        </div>
        <p class="text-xs leading-relaxed text-muted-foreground">{{ group.description }}</p>
      </div>
      <div class="flex shrink-0 flex-wrap items-center gap-2">
        <UiButton type="button" variant="ghost" size="sm" :disabled="busy || !hasNonDefault"
                  @click="emit('reset-defaults', group.key)">
          <RotateCcw aria-hidden="true" /> 恢复默认
        </UiButton>
        <UiButton type="button" size="sm" :disabled="busy || !dirtyItems.length"
                  @click="emit('save', group.key)">
          <Save aria-hidden="true" /> {{ saving ? '正在保存…' : '保存本组配置' }}
        </UiButton>
      </div>
    </header>

    <ul class="divide-y divide-border">
      <li v-for="item in group.items" :key="item.key"
          class="flex flex-col gap-3 px-5 py-4 transition-colors sm:flex-row sm:items-center sm:justify-between"
          :class="{ 'bg-accent/35': isDirty(item) }">
        <div class="min-w-0 flex-1 space-y-1">
          <div class="flex flex-wrap items-center gap-2">
            <label :for="`setting-${item.key}`" class="text-sm font-medium">{{ item.label }}</label>
            <code class="rounded bg-muted px-1.5 py-0.5 font-mono text-[11px] text-muted-foreground">{{ item.key }}</code>
            <UiBadge :variant="item.publicReadable ? 'secondary' : 'outline'" class="px-1.5 py-0 text-[11px]">
              {{ item.publicReadable ? '公开开关' : '仅后台生效' }}
            </UiBadge>
            <UiBadge v-if="isDirty(item)" variant="warning" class="px-1.5 py-0 text-[11px]">已修改</UiBadge>
          </div>
          <p class="text-xs leading-relaxed text-muted-foreground">{{ item.description }}</p>
          <div class="flex flex-wrap items-center gap-3 text-[11px] text-muted-foreground">
            <span>默认：{{ formatDefault(item) }}</span>
            <span v-if="item.updatedAt" class="tabular-nums">
              最近更新：{{ formatAdminTime(item.updatedAt) }}{{ item.updatedBy ? ` · ${item.updatedBy}` : '' }}
            </span>
            <button v-if="differsFromDefault(item)" type="button"
                    class="text-primary underline-offset-2 hover:underline disabled:opacity-50"
                    :disabled="busy" @click="emit('update:value', item.key, item.defaultValue)">
              恢复默认
            </button>
          </div>
        </div>

        <div class="flex shrink-0 items-center gap-2.5 sm:pl-4">
          <template v-if="item.valueType === 'BOOLEAN'">
            <span class="min-w-10 text-right text-xs font-medium"
                  :class="currentValue(item) === 'true' ? 'text-primary' : 'text-muted-foreground'">
              {{ currentValue(item) === 'true' ? '已开启' : '已关闭' }}
            </span>
            <SwitchRoot :id="`setting-${item.key}`" :model-value="currentValue(item) === 'true'"
                        :disabled="busy" :aria-label="item.label"
                        class="relative inline-flex h-6 w-11 shrink-0 cursor-pointer items-center rounded-full border border-transparent bg-input transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring disabled:cursor-not-allowed disabled:opacity-50 data-[state=checked]:bg-primary"
                        @update:model-value="emit('update:value', item.key, $event ? 'true' : 'false')">
              <SwitchThumb class="pointer-events-none block size-5 translate-x-0.5 rounded-full bg-background shadow-sm transition-transform data-[state=checked]:translate-x-5" />
            </SwitchRoot>
          </template>

          <UiSelect v-else-if="item.valueType === 'SELECT'" :id="`setting-${item.key}`" :model-value="currentValue(item)"
                    :options="item.options" :label="item.label" :disabled="busy" class="w-48"
                    @update:model-value="emit('update:value', item.key, String($event))" />

          <UiInput v-else-if="item.valueType === 'INTEGER'" :id="`setting-${item.key}`" type="number"
                   :min="item.min ?? undefined" :max="item.max ?? undefined" :disabled="busy"
                   :model-value="currentValue(item)" class="w-32 text-right font-mono tabular-nums"
                   @update:model-value="emit('update:value', item.key, String($event))" />

          <div v-else-if="item.valueType === 'SECRET'" class="flex flex-wrap items-center gap-2">
            <template v-if="isMaskedSecretLocked(item)">
              <span class="inline-flex h-9 items-center gap-1.5 rounded-md border border-border bg-muted/50 px-3 font-mono text-xs text-muted-foreground">
                <KeyRound class="size-3.5 text-primary" aria-hidden="true" />
                {{ item.value }}
              </span>
              <UiButton type="button" variant="outline" size="sm" :disabled="busy"
                        @click="beginReplaceSecret(item)">
                更换密钥
              </UiButton>
              <UiButton type="button" variant="ghost" size="sm" :disabled="busy"
                        class="text-muted-foreground hover:text-destructive"
                        @click="emit('update:value', item.key, '')">
                清空
              </UiButton>
            </template>
            <template v-else>
              <div class="relative flex items-center">
                <UiInput :id="`setting-${item.key}`"
                         :type="revealedSecrets[item.key] ? 'text' : 'password'"
                         autocomplete="new-password"
                         :disabled="busy"
                         maxlength="512"
                         :placeholder="item.value ? '输入新密钥（留空保存将清空）' : '输入 API Key…'"
                         :model-value="currentValue(item)"
                         class="w-64 pr-9 font-mono text-xs"
                         @update:model-value="emit('update:value', item.key, String($event))" />
                <button type="button"
                        class="absolute right-2 inline-flex size-6 items-center justify-center rounded text-muted-foreground hover:text-foreground"
                        :aria-label="revealedSecrets[item.key] ? '隐藏密钥' : '显示密钥'"
                        :disabled="busy"
                        @click="revealedSecrets[item.key] = !revealedSecrets[item.key]">
                  <EyeOff v-if="revealedSecrets[item.key]" class="size-3.5" aria-hidden="true" />
                  <Eye v-else class="size-3.5" aria-hidden="true" />
                </button>
              </div>
              <UiButton v-if="item.value" type="button" variant="ghost" size="sm" :disabled="busy"
                        @click="cancelReplaceSecret(item)">
                取消
              </UiButton>
            </template>
          </div>

          <UiInput v-else :id="`setting-${item.key}`" :disabled="busy" maxlength="2000"
                   :model-value="currentValue(item)" class="w-64"
                   @update:model-value="emit('update:value', item.key, String($event))" />
        </div>
      </li>
    </ul>
  </UiCard>
</template>

<script setup lang="ts">
import { KeyRound, Save } from '@lucide/vue'
import { useToastManager } from 'reka-ui'
import { imageProviderDefault, imageProviders, isImageProvider } from '#shared/utils/imageProviders'
import type { AdminStudioImageProfile } from '~/types/studio'

const route = useRoute()
const initial = route.query.provider
const provider = ref(typeof initial === 'string' && isImageProvider(initial) && initial !== 'comfy' ? initial : 'openai')
const options = Object.entries(imageProviders).filter(([key]) => key !== 'comfy').map(([value, item]) => ({ value, label: item.label }))
const { data, status, error, refresh } = useAdminRead<AdminStudioImageProfile[]>('/api/admin/settings/studio-images')
const { mutate } = useAdminAuth()
const { add: notify } = useToastManager()
const saved = computed(() => data.value?.find(profile => profile.provider === provider.value))
const endpoint = ref('')
const model = ref('')
const apiKey = ref('')
const busy = ref(false)
const problem = ref('')

watch([provider, saved], ([type, profile]) => {
  const defaults = imageProviderDefault(type)
  endpoint.value = profile?.endpoint ?? defaults.endpoint
  model.value = profile?.model ?? defaults.model
  apiKey.value = ''
  problem.value = ''
}, { immediate: true })

function selectProvider(value: string) {
  if (isImageProvider(value) && value !== 'comfy') provider.value = value
}

async function save() {
  if (busy.value) return
  busy.value = true
  problem.value = ''
  try {
    const updated = await mutate<AdminStudioImageProfile>(`/api/admin/settings/studio-images/${provider.value}`, 'PUT', {
      endpoint: endpoint.value.trim(), model: model.value.trim(), apiKey: apiKey.value.trim(),
    })
    data.value = [...(data.value ?? []).filter(profile => profile.provider !== updated.provider), updated]
    apiKey.value = ''
    notify({ status: 'success', title: '后台生图密钥已加密保存' })
  } catch (err) {
    problem.value = adminRequestStatus(err) === 503 ? '服务器加密主密钥不可用，请检查 FRAMESET_STUDIO_ENCRYPTION_KEY。'
      : adminErrorMessage(err, '保存后台生图配置失败，请重试。')
  } finally {
    busy.value = false
  }
}
</script>

<template>
  <UiCard class="grid gap-4 p-4 sm:p-5">
    <header class="grid gap-1">
      <h2 class="flex items-center gap-2"><KeyRound class="size-4 text-primary" aria-hidden="true" /> 后台 AI 生图</h2>
      <p class="text-xs text-muted-foreground">密钥加密保存在服务器，供后台角色合成台使用。</p>
    </header>
    <p v-if="status === 'pending' && !data" class="text-sm text-muted-foreground" role="status">正在读取生图配置…</p>
    <div v-else-if="error && !data" class="flex flex-wrap items-center gap-2" role="alert">
      <span class="admin-error">后台生图配置加载失败。</span>
      <UiButton type="button" variant="outline" size="sm" @click="refresh()">重试</UiButton>
    </div>
    <form v-else class="grid max-w-3xl gap-3" @submit.prevent="save">
      <div class="grid gap-3 sm:grid-cols-2">
        <div class="grid gap-1.5 text-sm">服务商
          <UiSelect :model-value="provider" :options="options" label="服务商" class="w-full"
                    :disabled="busy" @update:model-value="selectProvider" />
        </div>
        <ShadcnLabel class="grid gap-1.5">模型 ID
          <UiInput v-model="model" required maxlength="200" :disabled="busy" />
        </ShadcnLabel>
      </div>
      <ShadcnLabel class="grid gap-1.5">接口地址
        <UiInput v-model="endpoint" type="url" required maxlength="2000" :disabled="busy" />
      </ShadcnLabel>
      <ShadcnLabel class="grid gap-1.5">API Key
        <UiInput v-model="apiKey" type="password" autocomplete="new-password" maxlength="512" :required="!saved"
                 :placeholder="saved ? '已加密保存，填写新密钥可替换' : '输入服务商 API Key'" :disabled="busy" />
      </ShadcnLabel>
      <p v-if="problem" class="admin-error" role="alert">{{ problem }}</p>
      <div class="flex items-center gap-3">
        <UiButton type="submit" size="sm" :disabled="busy || !endpoint.trim() || !model.trim() || (!saved && !apiKey.trim())">
          <Save aria-hidden="true" /> {{ busy ? '正在保存…' : '保存生图配置' }}
        </UiButton>
        <span v-if="saved" class="text-xs text-muted-foreground">密钥已保存</span>
      </div>
    </form>
  </UiCard>
</template>

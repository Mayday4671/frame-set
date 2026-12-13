<script setup lang="ts">
import { KeyRound, Pencil } from '@lucide/vue'
import { useToastManager } from 'reka-ui'
import { imageProviderDefault, imageProviders, isImageProvider } from '#shared/utils/imageProviders'
import type { AdminStudioImageProfile } from '~/types/studio'

/** 后台全局配置「AI 合成台生图服务商」密钥与模型加密托管配置卡片。 */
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

const editorId = useId()
const open = ref(false)
const keyOnly = ref(false)
const profile = computed(() => saved.value ?? imageProviderDefault(provider.value))
let originalProvider = provider.value

function resetFields() {
  endpoint.value = profile.value.endpoint
  model.value = profile.value.model
  apiKey.value = ''
  problem.value = ''
}

watch([provider, saved], resetFields, { immediate: true })

function edit(replace = false) {
  originalProvider = provider.value
  keyOnly.value = replace
  resetFields()
  open.value = true
}

function cancel() {
  if (busy.value) return
  open.value = false
  provider.value = originalProvider
  resetFields()
}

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
    open.value = false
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
  <section class="ops-panel">
    <header>
      <h2>生图服务</h2>
      <div v-if="data" class="admin-actions">
        <UiBadge :variant="saved ? 'success' : 'warning'">{{ saved ? '已就绪' : '待配置' }}</UiBadge>
        <UiButton type="button" :disabled="busy" @click="edit()"><Pencil aria-hidden="true" /> 编辑配置</UiButton>
      </div>
    </header>
    <p v-if="status === 'pending' && !data" class="text-muted-foreground" role="status">正在读取生图配置…</p>
    <div v-else-if="error && !data" class="flex flex-wrap items-center gap-2" role="alert">
      <span class="admin-error">后台生图配置加载失败。</span>
      <UiButton type="button" variant="outline" @click="refresh()">重试</UiButton>
    </div>
    <template v-else-if="data">
      <dl class="ops-values">
        <div><dt>服务商</dt><dd>{{ imageProviders[provider].label }}</dd></div>
        <div><dt>模型 ID</dt><dd>{{ profile.model }}</dd></div>
        <div><dt>接口地址</dt><dd>{{ profile.endpoint }}</dd></div>
        <div>
          <dt>API Key</dt>
          <dd><KeyRound :size="16" aria-hidden="true" /> {{ saved ? '已加密保存' : '未配置' }}</dd>
          <dd>
            <UiButton unstyled class="ops-link" type="button" :disabled="busy" @click="edit(!!saved)">
              {{ saved ? '更换密钥' : '配置密钥' }}
            </UiButton>
          </dd>
        </div>
      </dl>
      <footer>
        <span>各服务商的接口、模型和密钥单独保存。</span>
        <NuxtLink to="/admin/studio" class="ops-link">AI 角色合成台</NuxtLink>
      </footer>
    </template>
  </section>
  <AdminDrawer :open="open" :title="keyOnly ? '更换密钥 · ' + imageProviders[provider].label : '编辑后台 AI 生图'"
               :width="keyOnly ? 530 : 620" @update:open="!$event && cancel()">
    <form :id="editorId" class="ops-form" @submit.prevent="save">
      <template v-if="!keyOnly">
        <div class="admin-field">
          <label :for="editorId + '-provider'">服务商</label>
          <UiSelect :id="editorId + '-provider'" :model-value="provider" :options="options" label="服务商"
                    :disabled="busy" @update:model-value="selectProvider" />
        </div>
        <div class="admin-field">
          <label :for="editorId + '-model'">模型 ID</label>
          <UiInput :id="editorId + '-model'" v-model="model" required maxlength="200" :disabled="busy" />
        </div>
        <div class="admin-field">
          <label :for="editorId + '-url'">接口地址</label>
          <UiInput :id="editorId + '-url'" v-model="endpoint" type="url" required maxlength="2000" :disabled="busy" />
        </div>
      </template>
      <div class="admin-field">
        <label :for="editorId + '-key'">API Key</label>
        <UiInput :id="editorId + '-key'" v-model="apiKey" type="password" autocomplete="new-password" maxlength="512"
                 :required="keyOnly || !saved" :placeholder="saved && !keyOnly ? '留空保留现有密钥' : '输入服务商 API Key'" :disabled="busy" />
        <p class="ops-hint">密钥加密保存在服务器，供后台角色合成台使用。</p>
      </div>
      <p v-if="problem" class="admin-error" role="alert">{{ problem }}</p>
    </form>
    <template #footer>
      <UiButton type="button" variant="outline" :disabled="busy" @click="cancel">取消</UiButton>
      <UiButton type="submit" :form="editorId"
                :disabled="busy || !endpoint.trim() || !model.trim() || ((keyOnly || !saved) && !apiKey.trim())">
        {{ busy ? '正在保存…' : keyOnly ? '保存密钥' : '保存生图配置' }}
      </UiButton>
    </template>
  </AdminDrawer>
</template>

<script setup lang="ts">
import { Trash2, Upload } from '@lucide/vue'
import { useToastManager } from 'reka-ui'
import type { UserIdentity } from '~/composables/useUserAuth'

const props = defineProps<{ user: UserIdentity; busy?: boolean }>()
const { updateProfile } = useUserAuth()
const { add: notify, close: closeNotification } = useToastManager()
const formId = useId()
const displayName = ref(props.user.displayName)
const bio = ref<string | null>(props.user.bio)
const avatarFile = shallowRef<File>()
const previewUrl = ref<string | null>(null)
const removeAvatar = ref(false)
const picker = useTemplateRef<HTMLInputElement>('picker')
const saving = ref(false)
const problem = ref('')
const avatar = computed(() => previewUrl.value ?? (removeAvatar.value ? null : props.user.avatarUrl))
const locked = computed(() => saving.value || props.busy)
const changed = computed(() => displayName.value.trim() !== props.user.displayName
  || (bio.value?.trim() ?? '') !== props.user.bio || Boolean(avatarFile.value) || removeAvatar.value)

watch(avatarFile, (file, _, onCleanup) => {
  const url = file ? URL.createObjectURL(file) : null
  previewUrl.value = url
  if (url) onCleanup(() => URL.revokeObjectURL(url))
})

/** 校验并暂存新选择的头像图片（限 5 MB 以内 JPG / PNG） */
function selectAvatar(event: Event) {
  const input = event.target as HTMLInputElement
  const file = input.files?.[0]
  input.value = ''
  if (!file) return
  if (file.size > 5 * 1024 * 1024 || (file.type && !['image/jpeg', 'image/png'].includes(file.type))) {
    problem.value = '请选择 5 MB 以内的 JPG 或 PNG 图片。'
    return
  }
  problem.value = ''
  removeAvatar.value = false
  avatarFile.value = file
}

/** 清除待上传头像或标记移除既有自定义头像 */
function clearAvatar() {
  avatarFile.value = undefined
  removeAvatar.value = Boolean(props.user.avatarUrl)
  problem.value = ''
}

/** 以 multipart 形式提交昵称、简介及头像变更 */
async function save() {
  if (locked.value || !changed.value) return
  const name = displayName.value.trim()
  if (!name) {
    problem.value = '请输入昵称。'
    return
  }
  saving.value = true
  closeNotification('profile-save')
  problem.value = ''
  const data = new FormData()
  data.set('displayName', name)
  data.set('bio', bio.value?.trim() ?? '')
  if (avatarFile.value) data.set('avatar', avatarFile.value)
  else if (removeAvatar.value) data.set('removeAvatar', 'true')

  try {
    const updated = await updateProfile(props.user.id, data)
    displayName.value = updated.displayName
    bio.value = updated.bio
    avatarFile.value = undefined
    removeAvatar.value = false
    notify({ id: 'profile-save', status: 'success', title: '资料已保存' })
  } catch (error) {
    const response = error as { status?: number; data?: { detail?: string } }
    notify({
      id: 'profile-save', status: 'error', title: '资料保存失败', duration: 5500,
      description: response.status === 400 && response.data?.detail ? response.data.detail : '请稍后重试。',
    })
  } finally {
    saving.value = false
  }
}
</script>

<template>
  <form class="grid gap-5 sm:grid-cols-[146px_minmax(0,1fr)] sm:gap-x-6" :aria-busy="locked" @submit.prevent="save">
    <div class="flex items-center gap-4 sm:flex-col sm:border-r sm:border-border sm:pr-5">
      <AccountAvatar :name="displayName" :src="avatar" class="size-18 shrink-0 text-2xl sm:size-22" />
      <div class="flex flex-wrap items-center gap-2 sm:flex-col">
        <input ref="picker" type="file" accept="image/jpeg,image/png" hidden @change="selectAvatar">
        <UiButton type="button" variant="outline" size="sm" :disabled="locked" @click="picker?.click()">
          <Upload aria-hidden="true" /> 更换头像
        </UiButton>
        <UiButton v-if="avatar" type="button" variant="destructive-outline" size="sm" :disabled="locked" @click="clearAvatar">
          <Trash2 aria-hidden="true" /> 移除头像
        </UiButton>
      </div>
    </div>
    <div class="grid min-w-0 gap-4">
      <dl class="grid gap-1">
        <dt class="text-xs text-muted-foreground">登录邮箱</dt>
        <dd class="flex flex-wrap items-center gap-2 text-sm">
          <span class="break-all">{{ user.email }}</span>
          <UiBadge v-if="user.googleLogin" variant="outline">Google 已关联</UiBadge>
        </dd>
      </dl>
      <div class="grid gap-1.5">
        <ShadcnLabel :for="`${formId}-name`">昵称</ShadcnLabel>
        <UiInput :id="`${formId}-name`" v-model="displayName" autocomplete="nickname" maxlength="40" :disabled="locked" required />
      </div>
      <div class="grid gap-1.5">
        <ShadcnLabel :for="`${formId}-bio`">简介</ShadcnLabel>
        <UiTextarea :id="`${formId}-bio`" v-model="bio" rows="3" maxlength="160" :disabled="locked" />
      </div>
      <p v-if="problem" class="text-sm text-destructive" role="alert">{{ problem }}</p>
    </div>
    <footer class="flex flex-wrap items-center gap-3 border-t border-border pt-4 sm:col-span-2">
      <div class="flex flex-wrap items-center gap-2"><slot name="actions" :busy="locked" /></div>
      <UiButton type="submit" class="ml-auto" :disabled="locked || !changed">{{ saving ? '保存中…' : '保存资料' }}</UiButton>
    </footer>
  </form>
</template>

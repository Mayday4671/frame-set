<script setup lang="ts">
const props = defineProps<{ slug: string }>()
const { settings: publicSettings, ensureLoaded } = usePublicSettings()
const open = ref(false)
const kind = ref('INCORRECT')
const kindOptions = Object.entries(feedbackKinds).map(([value, label]) => ({ value, label }))
const message = ref('')
const busy = ref(false)
const result = ref('')
const error = ref('')

onMounted(() => { void ensureLoaded() })

/** 提交作品问题反馈（响应后台开关与频率限制错误文案） */
async function submit() {
  if (busy.value || !message.value.trim()) return
  busy.value = true
  error.value = ''
  try {
    await $fetch('/api/v1/feedback', {
      method: 'POST',
      body: { slug: props.slug, kind: kind.value, message: message.value.trim() },
      retry: 0,
    })
    message.value = ''
    open.value = false
    result.value = '反馈已提交。'
  } catch (err) {
    const response = err as { status?: number; data?: { detail?: string } }
    error.value = response.status === 429
      ? '提交过于频繁，请稍后再试。'
      : response.data?.detail || '反馈提交失败，请重试。'
  } finally {
    busy.value = false
  }
}
</script>

<template>
  <div v-if="publicSettings.feedbackEnabled" class="case-feedback">
    <UiButton type="button" variant="outline" size="sm" :aria-expanded="open"
              @click="open = !open; result = ''">
      {{ open ? '收起反馈' : '反馈问题' }}
    </UiButton>
    <p v-if="result" role="status">{{ result }}</p>
    <form v-if="open" class="admin-stack" @submit.prevent="submit">
      <div class="admin-field">
        问题类型
        <UiSelect v-model="kind" :options="kindOptions" label="问题类型" />
      </div>
      <ShadcnLabel class="admin-field grid">
        问题说明
        <UiTextarea v-model="message" required maxlength="1200" rows="3" />
      </ShadcnLabel>
      <div>
        <UiButton type="submit" size="sm" :disabled="busy || !message.trim()">提交反馈</UiButton>
      </div>
      <p v-if="error" role="alert" class="admin-error">{{ error }}</p>
    </form>
  </div>
</template>

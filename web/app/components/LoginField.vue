<script setup lang="ts">
/** 封装登录表单输入与字段状态反馈。 */
import { Eye, EyeOff, LockKeyhole, Mail, UserRound } from '@lucide/vue'

defineOptions({ inheritAttrs: false })

const value = defineModel<string>({ required: true })
const props = withDefaults(defineProps<{ label: string; type?: 'text' | 'email' | 'password' }>(), { type: 'text' })
const inputId = useId()
const visible = ref(false)
const icon = computed(() => ({ text: UserRound, email: Mail, password: LockKeyhole })[props.type])

watch(value, (next) => { if (!next) visible.value = false })
</script>

<template>
  <div class="login-field">
    <ShadcnLabel :for="inputId">{{ label }}</ShadcnLabel>
    <div class="login-field-control">
      <component :is="icon" class="login-field-icon" :size="16" aria-hidden="true" />
      <InspiraIInput :id="inputId" v-model="value" v-bind="$attrs" :type="visible ? 'text' : type"
                     class="h-12 rounded-[10px] border-[var(--login-line)] bg-[var(--login-input)] pl-11 text-[var(--login-ink)] transition-[border-color] placeholder:text-[var(--login-muted)] focus:border-[var(--login-field-focus)] focus-visible:ring-0"
                     :class="type === 'password' ? 'pr-12' : undefined" container-class="rounded-xl p-px" />
      <UiButton v-if="type === 'password'" type="button" variant="ghost" size="icon"
                class="login-field-toggle absolute size-9 text-[var(--login-muted)] hover:bg-[var(--login-hover)] hover:text-[var(--login-ink)] focus-visible:ring-[var(--login-focus)]"
                :aria-label="(visible ? '隐藏' : '显示') + label" :aria-controls="inputId" @click="visible = !visible">
        <Eye v-if="visible" aria-hidden="true" />
        <EyeOff v-else aria-hidden="true" />
      </UiButton>
    </div>
  </div>
</template>

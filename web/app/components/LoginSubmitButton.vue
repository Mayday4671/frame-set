<script setup lang="ts">
import { LoaderCircle } from '@lucide/vue'

defineProps<{ busy?: boolean; disabled?: boolean; borderRadius?: string }>()
</script>

<template>
  <InspiraShimmerButton type="submit" :disabled="busy || disabled" :border-radius="borderRadius"
                        class="h-12 w-full gap-2.5 text-base font-semibold text-[var(--login-button-ink)] transition-transform focus-visible:outline-[var(--login-focus)]"
                        shimmer-color="var(--login-beam)" shimmer-size="1.5px" shimmer-duration="4s"
                        background="var(--login-button)">
    <slot />
    <LoaderCircle v-if="busy" :size="16" class="motion-safe:animate-spin" aria-hidden="true" />
  </InspiraShimmerButton>
</template>

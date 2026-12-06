<script setup lang="ts">
import { ArrowUp } from '@lucide/vue'
import { usePreferredReducedMotion } from '@vueuse/core'

defineProps<{ scrollY: number; hidden?: boolean }>()
const reducedMotion = usePreferredReducedMotion()

function backToTop() {
  document.getElementById('main-content')?.focus({ preventScroll: true })
  window.scrollTo({ top: 0, behavior: reducedMotion.value === 'reduce' ? 'instant' : 'smooth' })
}
</script>

<template>
  <Transition name="gallery-back-to-top">
    <InspiraFloatingCard v-if="scrollY >= 160 && !hidden" class="gallery-back-to-top fixed"
                         :rotate-depth="3" :translate-depth="1" :hover-lift="3" :hover-scale="1.04" :glare-opacity="0">
      <UiButton type="button" variant="outline" size="icon"
                class="gallery-back-to-top-button size-11 rounded-xl border-border bg-card text-foreground shadow-sm hover:border-border hover:bg-card hover:text-primary"
                aria-label="返回顶部" @click="backToTop">
        <ArrowUp aria-hidden="true" />
        <InspiraGlowBorder class="gallery-back-to-top-glow" :border-radius="12" :border-width="1.5"
                           :duration="3" :color="['#5b54d5', '#ad71d9', '#748ef0']" />
      </UiButton>
    </InspiraFloatingCard>
  </Transition>
</template>

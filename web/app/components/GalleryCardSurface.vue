<script setup lang="ts">
import { InspiraCard3dContainer, InspiraFloatingCard } from '#components'

const props = withDefaults(defineProps<{ slug: string; as?: string; compact?: boolean }>(), { as: 'article' })
const effectSeed = useState('gallery-card-effect-seed', () => Math.floor(Math.random() * 2 ** 32))
const floating = computed(() => {
  if (props.compact) return false

  let hash = effectSeed.value ^ 0x811c9dc5
  for (let index = 0; index < props.slug.length; index++) {
    hash = Math.imul(hash ^ props.slug.charCodeAt(index), 0x01000193)
  }
  return hash < 0
})
const floatingProps = { rotateDepth: 5, translateDepth: 5, hoverLift: 7, hoverScale: 1.012, glareOpacity: 0.18 }
const glowColors = ['#A07CFE', '#FE8FB5', '#FFBE7B']
</script>

<template>
  <component :is="floating ? InspiraFloatingCard : InspiraCard3dContainer" :as="as" class="gallery-card"
             :class="{ 'gallery-card-compact': compact, 'gallery-card-floating': floating }"
             surface-class="gallery-card-surface" :disabled="compact" v-bind="floating ? floatingProps : {}">
    <slot />
    <InspiraGlowBorder v-if="!compact" class="gallery-card-glow" :border-radius="12" :border-width="2"
                       :color="glowColors" :duration="5" />
  </component>
</template>

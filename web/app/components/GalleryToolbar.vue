<script setup lang="ts">
import { ArrowUp, ChevronDown } from '@lucide/vue'
import { usePreferredReducedMotion, useWindowScroll } from '@vueuse/core'

const props = defineProps<{ tagsExpanded?: boolean }>()
const { y } = useWindowScroll()
const reducedMotion = usePreferredReducedMotion()
const previewSlug = useGalleryPreview()
const open = ref(true)
const handle = useTemplateRef<HTMLElement>('handle')
const expanded = useTemplateRef<HTMLElement>('expanded')
let downwardTravel = 0

function setOpen(next: boolean) {
  const restoreFocus = !next && expanded.value?.contains(document.activeElement)
  open.value = next
  downwardTravel = 0
  if (restoreFocus) void nextTick(() => handle.value?.querySelector('button')?.focus({ preventScroll: true }))
}

function expand() {
  setOpen(true)
}

watch(y, (position, previous) => {
  if (previewSlug.value || (open.value && props.tagsExpanded)) return
  if (position <= 8) {
    downwardTravel = 0
    if (previous > 8) expand()
    return
  }
  if (position <= previous || !open.value) {
    downwardTravel = 0
    return
  }
  downwardTravel += position - previous
  if (position < 96 || downwardTravel < 64) return

  setOpen(false)
})

function backToTop() {
  document.getElementById('main-content')?.focus({ preventScroll: true })
  window.scrollTo({ top: 0, behavior: reducedMotion.value === 'reduce' ? 'instant' : 'smooth' })
}
</script>

<template>
  <ShadcnCollapsible as="section" :open="open" class="gallery-toolbar" :class="{ 'gallery-toolbar-flow': open && tagsExpanded }"
                     aria-label="图库搜索与筛选" @update:open="setOpen">
    <div class="gallery-toolbar-card">
      <ShadcnCollapsibleContent force-mount class="gallery-toolbar-content" :inert="!open">
        <div ref="expanded" class="gallery-toolbar-clip">
          <div class="gallery-toolbar-body"><slot :expand="expand" /></div>
        </div>
      </ShadcnCollapsibleContent>
      <div ref="handle" class="gallery-toolbar-handle">
        <ShadcnCollapsibleTrigger as-child>
          <UiButton type="button" variant="outline" size="sm"
                    class="group h-4 w-14 rounded-b-md rounded-t-none border-t-0 bg-card px-0 text-muted-foreground shadow-none transition-[background-color,color,box-shadow] duration-200 ease-out hover:border-border hover:bg-[color-mix(in_srgb,var(--card),var(--foreground)_5%)] hover:text-foreground hover:shadow-sm motion-reduce:transition-none [&_svg]:size-3.5"
                    :aria-label="open ? '收起搜索与筛选' : '展开搜索与筛选'">
            <ChevronDown class="motion-safe:transition-[rotate,translate] motion-safe:duration-200"
                         :class="open ? 'rotate-180 motion-safe:group-hover:-translate-y-px' : 'motion-safe:group-hover:translate-y-px'"
                         aria-hidden="true" />
          </UiButton>
        </ShadcnCollapsibleTrigger>
      </div>
    </div>
  </ShadcnCollapsible>

  <Transition name="gallery-back-to-top">
    <InspiraFloatingCard v-if="y >= 160 && !previewSlug" class="gallery-back-to-top fixed"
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

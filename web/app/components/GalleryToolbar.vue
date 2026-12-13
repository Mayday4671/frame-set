<script setup lang="ts">
/** 组织图库搜索与筛选控件，向浏览列表传递查询变化。 */
import { ChevronDown } from '@lucide/vue'
import { useWindowScroll } from '@vueuse/core'

const props = defineProps<{ tagsExpanded?: boolean; previewOpen?: boolean }>()
const { y } = useWindowScroll()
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
  if (props.previewOpen || (open.value && props.tagsExpanded)) return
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

  <GalleryBackToTop :scroll-y="y" :hidden="previewOpen" />
</template>

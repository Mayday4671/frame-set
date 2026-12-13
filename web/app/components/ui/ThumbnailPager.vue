<script setup lang="ts">
/** 案例详情和编辑器共用的缩略图分页条，翻页只浏览缩略图，点击后才切换大图。 */
import { ChevronLeft, ChevronRight } from '@lucide/vue'
import { useElementSize } from '@vueuse/core'

const props = defineProps<{ count: number; activeIndex: number }>()
const strip = useTemplateRef<HTMLElement>('strip')
const { width } = useElementSize(strip)
const size = 48
const gap = 8
const arrow = 28
const page = ref(0)

// 先按无按钮的宽度判断能否放下全部图片，避免翻页按钮出现后反复改变容量。
const capacity = computed(() => {
  const step = size + gap
  if (props.count * step - gap <= width.value) return Math.max(1, props.count)
  return Math.max(1, Math.floor((width.value + gap - 2 * (arrow + gap)) / step))
})
const start = computed(() => page.value * capacity.value)
const paged = computed(() => props.count > capacity.value)

// 切换选中项、增删图片或弹窗改变尺寸后，确保当前图片仍在可见页。
watch([() => props.activeIndex, capacity, () => props.count], () => {
  page.value = Math.floor(Math.max(0, props.activeIndex) / capacity.value)
}, { immediate: true })
</script>

<template>
  <div ref="strip" class="thumbnail-pager" role="group"
       :style="{ '--thumb-size': size + 'px', '--thumb-gap': gap + 'px', '--thumb-arrow': arrow + 'px' }">
    <UiButton v-if="paged" type="button" variant="ghost" size="icon" class="thumbnail-arrow"
              aria-label="上一页缩略图" :disabled="page === 0" @click="page--"><ChevronLeft /></UiButton>
    <div class="thumbnail-page" :style="{ gridTemplateColumns: 'repeat(' + capacity + ', var(--thumb-size))' }">
      <slot :start="start" :end="start + capacity" />
    </div>
    <UiButton v-if="paged" type="button" variant="ghost" size="icon" class="thumbnail-arrow"
              aria-label="下一页缩略图" :disabled="start + capacity >= count" @click="page++"><ChevronRight /></UiButton>
  </div>
</template>

<style scoped>
.thumbnail-pager {
  display: flex;
  align-items: center;
  justify-content: center;
  min-width: 0;
  gap: var(--thumb-gap);
}
.thumbnail-arrow { width: var(--thumb-arrow); height: var(--thumb-size); }
.thumbnail-page {
  display: grid;
  grid-auto-rows: var(--thumb-size);
  gap: var(--thumb-gap);
}
</style>

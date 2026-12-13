<!-- Adapted from https://www.shadcn-vue.com/r/styles/new-york-v4/pagination.json. See ../LICENSE. -->
<script setup lang="ts">
/** 封装下一页按钮，透传分页属性与禁用状态。 */
import type { PaginationNextProps } from 'reka-ui'
import type { HTMLAttributes } from 'vue'
import { ChevronRightIcon } from '@lucide/vue'
import { reactiveOmit } from '@vueuse/core'
import { PaginationNext, useForwardProps } from 'reka-ui'

const props = defineProps<
  PaginationNextProps & {
    class?: HTMLAttributes['class']
  }
>()

const delegatedProps = reactiveOmit(props, 'class')
const forwarded = useForwardProps(delegatedProps)
</script>

<template>
  <PaginationNext
    data-slot="pagination-next"
    :class="props.class"
    v-bind="forwarded"
  >
    <slot>
      <span class="hidden sm:block">Next</span>
      <ChevronRightIcon />
    </slot>
  </PaginationNext>
</template>

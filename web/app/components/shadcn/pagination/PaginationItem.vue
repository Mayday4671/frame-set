<!-- Adapted from https://www.shadcn-vue.com/r/styles/new-york-v4/pagination.json. See ../LICENSE. -->
<script setup lang="ts">
import type { PaginationListItemProps } from 'reka-ui'
import type { HTMLAttributes } from 'vue'
import { reactiveOmit } from '@vueuse/core'
import { PaginationListItem } from 'reka-ui'

const props = defineProps<
  PaginationListItemProps & {
    class?: HTMLAttributes['class']
  }
>()

const delegatedProps = reactiveOmit(props, 'class')
</script>

<template>
  <PaginationListItem
    data-slot="pagination-item"
    v-bind="delegatedProps"
    :class="props.class"
  >
    <slot />
  </PaginationListItem>
</template>

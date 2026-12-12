<script setup lang="ts">
import { ChevronLeft, ChevronRight } from '@lucide/vue'
import { useResizeObserver } from '@vueuse/core'

const props = withDefaults(defineProps<{
  page: number; pageSize: number; total: number; busy?: boolean; pageSizes?: number[]
  autoFit?: boolean; fitPaused?: boolean; fillRows?: boolean; maxPageSize?: number; label?: string
}>(), {
  pageSizes: () => [10, 20],
  autoFit: undefined,
  maxPageSize: 48,
  label: '表格分页',
})
const emit = defineEmits<{ page: [number]; pageSize: [number]; autoSize: [number] }>()
const first = computed(() => (props.page - 1) * props.pageSize + 1)
const last = computed(() => Math.min(props.page * props.pageSize, props.total))
const footer = useTemplateRef<HTMLElement>('footer')
const tableArea = shallowRef<HTMLElement>()
const fittedSize = ref<number>()
const visiblePageSizes = computed(() => {
  if (props.autoFit === undefined) return props.pageSizes

  // 仅提供大于一屏容量的档位。窗口变大时保留用户已选的固定条数。
  const capacity = props.autoFit ? props.pageSize : fittedSize.value ?? 0
  const sizes = new Set([...props.pageSizes, props.maxPageSize])
  if (!props.autoFit) sizes.add(props.pageSize)
  return [...sizes]
    .filter(size => size <= props.maxPageSize && (size > capacity || (!props.autoFit && size === props.pageSize)))
    .sort((a, b) => a - b)
})

function fitPage() {
  if (props.autoFit === undefined || props.busy || props.fitPaused) return
  const adjacent = footer.value?.previousElementSibling
  tableArea.value = adjacent instanceof HTMLElement && adjacent.classList.contains('ui-table-scroll') ? adjacent : undefined
  const area = tableArea.value
  const table = area?.querySelector('table')
  const rows = table?.querySelectorAll('tbody > tr')
  if (!area || !rows?.length || !area.clientHeight) return
  // Measure the intrinsic row heights before the table distributes its spare space.
  const savedHeight = props.fillRows ? table?.style.height : undefined
  if (table && savedHeight !== undefined) table.style.height = 'auto'
  const available = area.clientHeight
  const header = table?.tHead?.getBoundingClientRect().height ?? 0
  const row = Math.max(...Array.from(rows, element => element.getBoundingClientRect().height))
  if (table && savedHeight !== undefined) table.style.height = savedHeight
  if (!row) return
  fittedSize.value = Math.min(props.maxPageSize, Math.max(1, Math.floor((available - header) / row)))
  if (props.autoFit && props.pageSize !== fittedSize.value) emit('autoSize', fittedSize.value)
}

useResizeObserver([footer, tableArea], fitPage)
watch(() => [props.busy, props.total, props.page, props.pageSize, props.fitPaused, props.fillRows], fitPage, { flush: 'post' })
</script>

<template>
  <footer ref="footer" class="ui-pagination">
    <p class="text-sm tabular-nums text-muted-foreground" aria-live="polite">
      <template v-if="total">显示 {{ first }}–{{ last }} / </template>共 {{ total }} 条
    </p>
    <div v-if="autoFit !== undefined || pageSizes.length" class="admin-segments ui-pagination-sizes" role="group" aria-label="每页条数">
      <UiButton unstyled v-if="autoFit !== undefined" type="button" :aria-pressed="autoFit" :disabled="busy || fitPaused || !fittedSize"
              @click="fittedSize && emit('autoSize', fittedSize)">自动<template v-if="autoFit"> · {{ pageSize }} 条/页</template></UiButton>
      <UiButton unstyled v-for="size in visiblePageSizes" :key="size" type="button" :aria-pressed="!autoFit && size === pageSize" :disabled="busy"
              @click="(autoFit || size !== pageSize) && emit('pageSize', size)">{{ size }} 条/页</UiButton>
    </div>
    <div class="ui-pagination-controls">
      <ShadcnPagination :page="page" :items-per-page="pageSize" :total="total" :disabled="busy"
                        :sibling-count="1" show-edges :aria-label="label" class="mx-0 w-auto justify-start"
                        @update:page="emit('page', $event)">
        <ShadcnPaginationContent v-slot="{ items }" class="flex-wrap">
          <ShadcnPaginationPrevious as-child>
            <UiButton type="button" variant="outline" size="icon" class="size-8" aria-label="上一页">
              <ChevronLeft aria-hidden="true" />
            </UiButton>
          </ShadcnPaginationPrevious>
          <template v-for="(item, index) in items" :key="item.type === 'page' ? item.value : `ellipsis-${index}`">
            <ShadcnPaginationItem v-if="item.type === 'page'" as-child :value="item.value">
              <UiButton type="button" :variant="item.value === page ? 'default' : 'outline'" size="icon"
                        class="size-8 w-auto min-w-8 px-1.5 text-xs tabular-nums" :aria-label="`第 ${item.value} 页`">
                {{ item.value }}
              </UiButton>
            </ShadcnPaginationItem>
            <ShadcnPaginationEllipsis v-else :index="index" class="size-8 text-muted-foreground" aria-hidden="true" />
          </template>
          <ShadcnPaginationNext as-child>
            <UiButton type="button" variant="outline" size="icon" class="size-8" aria-label="下一页">
              <ChevronRight aria-hidden="true" />
            </UiButton>
          </ShadcnPaginationNext>
        </ShadcnPaginationContent>
      </ShadcnPagination>
    </div>
  </footer>
</template>

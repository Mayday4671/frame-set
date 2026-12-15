<script setup lang="ts">
/** 统一处理列表翻页、指定页码跳转和每页条数选择。 */
import { ChevronLeft, ChevronRight } from '@lucide/vue'
import { useResizeObserver } from '@vueuse/core'
import { useToastManager } from 'reka-ui'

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
const pageCount = computed(() => Math.ceil(props.total / props.pageSize))
const targetPage = ref('')
const { add: notify } = useToastManager()

watch(() => [props.page, props.pageSize, props.total], () => { targetPage.value = '' })

function jumpToPage() {
  if (props.busy || pageCount.value <= 1) return
  const value = targetPage.value.trim()
  const next = Number(value)
  // 仅接受十进制整数，避免小数或科学计数法被当作页码提交。
  if (!/^\d+$/.test(value) || next < 1 || next > pageCount.value) {
    notify({ status: 'error', title: `请输入 1 到 ${pageCount.value} 之间的整数页码` })
    return
  }
  targetPage.value = ''
  if (next !== props.page) emit('page', next)
}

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
  // 先测算表格行固有高度，避免表格在分配剩余空间后影响每页自动行数的计算。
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
  <footer ref="footer" class="ui-pagination @container">
    <p class="text-sm tabular-nums text-muted-foreground" aria-live="polite">
      <template v-if="total">显示 {{ first }}–{{ last }} / </template>共 {{ total }} 条
    </p>
    <div v-if="autoFit !== undefined || pageSizes.length" class="admin-segments ui-pagination-sizes" role="group" aria-label="每页条数">
      <UiButton unstyled v-if="autoFit !== undefined" type="button" :aria-pressed="autoFit" :disabled="busy || fitPaused || !fittedSize"
              @click="fittedSize && emit('autoSize', fittedSize)">自动<template v-if="autoFit"> · {{ pageSize }} 条/页</template></UiButton>
      <UiButton unstyled v-for="size in visiblePageSizes" :key="size" type="button" :aria-pressed="!autoFit && size === pageSize" :disabled="busy"
              @click="(autoFit || size !== pageSize) && emit('pageSize', size)">{{ size }} 条/页</UiButton>
    </div>
    <!-- 窄屏让跳转框和统计并排，页码按钮另起一行。 -->
    <div class="ui-pagination-controls @max-[520px]:contents">
      <ShadcnPagination :page="page" :items-per-page="pageSize" :total="total" :disabled="busy"
                        :sibling-count="1" show-edges :aria-label="label" class="mx-0 w-auto justify-start @max-[520px]:order-last"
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
      <form v-if="pageCount > 1" class="ui-pagination-jump flex items-center gap-1 @max-[520px]:ms-auto" @submit.prevent="jumpToPage">
        <InspiraIInput v-model="targetPage" type="text" inputmode="numeric" enterkeyhint="go" autocomplete="off"
                       aria-label="跳转页码" :title="`请输入 1 到 ${pageCount} 之间的页码`" placeholder="页码"
                       :disabled="busy" container-class="p-0" class="h-8 w-16 px-1 py-0 text-center text-xs tabular-nums" />
        <UiButton type="submit" variant="outline" size="sm" class="size-8 w-auto px-2" :disabled="busy || !targetPage.trim()">跳转</UiButton>
      </form>
    </div>
  </footer>
</template>

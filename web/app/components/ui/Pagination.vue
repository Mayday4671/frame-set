<script setup lang="ts">
import { ChevronLeft, ChevronRight } from '@lucide/vue'

const props = defineProps<{ page: number; pageSize: number; total: number; busy?: boolean }>()
const emit = defineEmits<{ page: [number]; pageSize: [number] }>()
const sizes = [10, 20, 50].map(size => ({ value: String(size), label: `${size} 条/页` }))
const first = computed(() => (props.page - 1) * props.pageSize + 1)
const last = computed(() => Math.min(props.page * props.pageSize, props.total))
</script>

<template>
  <footer class="ui-pagination">
    <p class="text-sm tabular-nums text-muted-foreground" aria-live="polite">
      <template v-if="total">{{ first }}–{{ last }} / </template>共 {{ total }} 条
    </p>
    <div class="ui-pagination-controls">
      <UiSelect :model-value="String(pageSize)" :options="sizes" label="每页条数" size="sm"
                @update:model-value="emit('pageSize', Number($event))" />
      <ShadcnPagination :page="page" :items-per-page="pageSize" :total="total" :disabled="busy"
                        :sibling-count="1" show-edges aria-label="表格分页" class="mx-0 w-auto justify-start"
                        @update:page="emit('page', $event)">
        <ShadcnPaginationContent v-slot="{ items }" class="flex-wrap">
          <ShadcnPaginationPrevious as-child>
            <UiButton type="button" variant="outline" size="icon" class="size-8" aria-label="上一页">
              <ChevronLeft aria-hidden="true" />
            </UiButton>
          </ShadcnPaginationPrevious>
          <template v-for="(item, index) in items" :key="item.type === 'page' ? item.value : `ellipsis-${index}`">
            <ShadcnPaginationItem v-if="item.type === 'page'" as-child :value="item.value">
              <UiButton type="button" :variant="item.value === page ? 'default' : 'outline'" size="sm"
                        class="min-w-8 px-1.5 tabular-nums" :aria-label="`第 ${item.value} 页`">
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

<script setup lang="ts">
import { DialogRoot,DialogPortal,DialogOverlay,DialogContent,DialogTitle,DialogDescription,DialogClose } from 'reka-ui'
import { X } from 'lucide-vue-next'
const open=defineModel<boolean>('open',{default:false})
defineProps<{title:string;description?:string;wide?:boolean}>()
</script>
<template><DialogRoot v-model:open="open"><DialogPortal><DialogOverlay class="fixed inset-0 z-50 bg-black/45 backdrop-blur-[2px]"/><DialogContent :class="['fixed top-1/2 left-1/2 z-[51] max-h-[90vh] w-[calc(100%-32px)] -translate-x-1/2 -translate-y-1/2 overflow-auto rounded-xl border border-border bg-background p-6 shadow-xl focus:outline-none',wide?'max-w-3xl':'max-w-lg']"><DialogTitle class="text-lg font-semibold">{{title}}</DialogTitle><DialogDescription v-if="description" class="mt-1 text-sm text-muted-foreground">{{description}}</DialogDescription><DialogClose class="absolute right-4 top-4 rounded-md p-1 hover:bg-muted" aria-label="关闭"><X class="size-4"/></DialogClose><div class="mt-5"><slot/></div></DialogContent></DialogPortal></DialogRoot>
</template>


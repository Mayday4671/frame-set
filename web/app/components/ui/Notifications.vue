<script setup lang="ts">
import { CircleAlert, CircleCheck } from '@lucide/vue'
import { ToastDescription, ToastRoot, ToastTitle, ToastViewport, useToastManager } from 'reka-ui'

const { toasts } = useToastManager()
</script>

<template>
  <Teleport to="body">
    <ToastViewport label="操作通知" class="pointer-events-none fixed top-4 left-1/2 z-[10010] m-0 grid w-max max-w-[min(680px,calc(100vw-32px))] -translate-x-1/2 list-none justify-items-center gap-2 p-0" />
  </Teleport>
  <ToastRoot v-for="toast in toasts" :key="toast.id" :toast="toast"
             :class="toast.description ? 'items-start' : 'items-center'"
             class="pointer-events-none flex max-w-full gap-3 rounded-xl border border-border bg-card px-4 py-3 text-foreground shadow-lg duration-200 data-[state=open]:animate-in data-[state=open]:fade-in-0 data-[state=open]:slide-in-from-top-2 data-[state=closed]:animate-out data-[state=closed]:fade-out-0 motion-reduce:animate-none">
    <CircleCheck v-if="toast.status === 'success'" class="size-5 shrink-0 text-emerald-700 dark:text-emerald-300" aria-hidden="true" />
    <CircleAlert v-else-if="toast.status === 'error'" class="size-5 shrink-0 text-destructive dark:text-red-300" aria-hidden="true" />
    <div class="min-w-0">
      <ToastTitle class="text-sm leading-5 font-semibold">{{ toast.title }}</ToastTitle>
      <ToastDescription v-if="toast.description" class="mt-1 text-xs leading-5 text-muted-foreground">{{ toast.description }}</ToastDescription>
    </div>
  </ToastRoot>
</template>

<!-- Adapted from https://registry.inspira-ui.com/animated-modal.json. See LICENSE. -->
<script setup lang="ts">
import type { ComponentPublicInstance } from "vue";
import { cn } from "@inspira-ui/plugins";
import { useEventListener, useScrollLock } from "@vueuse/core";
import { AnimatePresence, Motion } from "motion-v";
import { FocusScope } from "reka-ui";
import { inject, nextTick, onBeforeUnmount, ref, watch } from "vue";
import { ANIMATED_MODAL_KEY } from "./AnimatedModalContext";

defineOptions({ inheritAttrs: false });

interface Props {
  class?: string;
  overlayClass?: string;
  contentClass?: string;
  showClose?: boolean;
  closeLabel?: string;
  closeOnOutside?: boolean;
  lockScroll?: boolean;
  zIndex?: number;
  teleportTo?: string | HTMLElement;
}

const props = withDefaults(defineProps<Props>(), {
  class: "",
  overlayClass: "",
  contentClass: "",
  showClose: true,
  closeLabel: "Close",
  closeOnOutside: true,
  lockScroll: true,
  zIndex: 10000,
  teleportTo: "body",
});

const modal = inject(ANIMATED_MODAL_KEY, null);
if (!modal) {
  throw new Error("AnimatedModalBody must be used within <AnimatedModal>");
}

const panelRef = ref<HTMLElement | ComponentPublicInstance | null>(null);
const previousActive = ref<HTMLElement | null>(null);

const getPanelEl = (): HTMLElement | null => {
  const raw = panelRef.value;
  if (!raw) return null;
  if (raw instanceof HTMLElement) return raw;
  if (raw.$el instanceof HTMLElement) return raw.$el;
  return null;
};

const focusPanel = async () => {
  if (!import.meta.client) return;
  await nextTick();
  getPanelEl()?.focus?.();
};

const closeIfOutside = (event: Event) => {
  if (!props.closeOnOutside) return;
  const el = getPanelEl();
  if (!el) return;
  const target = event.target as Node | null;
  if (!target) return;
  if (el.contains(target)) return;
  if (target instanceof Element && target.closest('[data-slot="select-content"], [data-slot="popover-content"]')) return;
  modal.closeModal();
};

const scrollLock = useScrollLock(import.meta.client ? document.body : null);

function restorePage() {
  scrollLock.value = false;
  const trigger = previousActive.value;
  previousActive.value = null;
  if (trigger?.isConnected) trigger.focus({ preventScroll: true });
}

function afterExit() {
  if (!modal?.open.value) restorePage();
}

watch(
  () => modal.open.value,
  async (value) => {
    if (!import.meta.client || !value) return;
    const activeElement = document.activeElement;
    if (!previousActive.value && activeElement instanceof HTMLElement) previousActive.value = activeElement;
    if (props.lockScroll) scrollLock.value = true;
    await focusPanel();
  },
  { immediate: true },
);

if (import.meta.client) {
  useEventListener(document, "mousedown", (e) => {
    if (!modal.open.value) return;
    closeIfOutside(e);
  });
  useEventListener(document, "touchstart", (e) => {
    if (!modal.open.value) return;
    closeIfOutside(e);
  });
}

onBeforeUnmount(restorePage);
</script>

<template>
  <Teleport :to="props.teleportTo">
    <AnimatePresence @exit-complete="afterExit">
      <Motion
        v-if="modal.open.value"
        key="animated-modal"
        as="div"
        :style="{ zIndex: props.zIndex }"
        class="fixed inset-0 z-50 flex h-full w-full items-center justify-center perspective-midrange transform-3d"
        :animate="{
          backdropFilter: 'blur(10px)',
        }"
        :exit="{
          opacity: 0,
          backdropFilter: 'blur(0px)',
        }"
      >
        <Motion
          as="div"
          :initial="{ opacity: 0 }"
          :animate="{
            opacity: 1,
            backdropFilter: 'blur(10px)',
          }"
          :exit="{
            opacity: 0,
            backdropFilter: 'blur(0px)',
          }"
          :class="cn(`fixed inset-0 h-full w-full bg-black/50`, props.overlayClass)"
        />

        <FocusScope
          as-child
          loop
          :trapped="modal.open.value"
          @mount-auto-focus.prevent
          @unmount-auto-focus.prevent
        >
          <Motion
            ref="panelRef"
            as="div"
            v-bind="$attrs"
            role="dialog"
            aria-modal="true"
            tabindex="-1"
            :initial="{
              opacity: 0,
              scale: 0.5,
              rotateX: 80,
              y: 40,
            }"
            :animate="{
              opacity: 1,
              scale: 1,
              rotateX: 0,
              y: 0,
            }"
            :exit="{
              opacity: 0,
              scale: 0.8,
              rotateX: 10,
            }"
            :transition="{
              opacity: { duration: 0.2, ease: 'easeOut' },
              scale: { type: 'spring', stiffness: 260, damping: 15 },
              rotateX: { type: 'spring', stiffness: 260, damping: 15 },
              y: { type: 'spring', stiffness: 260, damping: 15 },
            }"
            :class="
              cn(
                `relative z-50 flex max-h-[85vh] w-[min(720px,calc(100vw-32px))] flex-col overflow-hidden rounded-2xl border border-transparent bg-white dark:border-neutral-800 dark:bg-neutral-950`,
                props.class,
              )
            "
          >
            <button
              v-if="props.showClose"
              type="button"
              class="group absolute top-[var(--modal-close-top,0.625rem)] right-3 z-10 grid size-8 place-items-center rounded-md text-foreground hover:bg-muted"
              :aria-label="props.closeLabel"
              @click="modal.closeModal()"
            >
              <svg
                xmlns="http://www.w3.org/2000/svg"
                width="24"
                height="24"
                viewBox="0 0 24 24"
                fill="none"
                stroke="currentColor"
                stroke-width="2"
                stroke-linecap="round"
                stroke-linejoin="round"
                class="h-4 w-4 transition duration-200 group-hover:scale-125 group-hover:rotate-3"
              >
                <path
                  stroke="none"
                  d="M0 0h24v24H0z"
                  fill="none"
                />
                <path d="M18 6l-12 12" />
                <path d="M6 6l12 12" />
              </svg>
            </button>

            <div :class="cn(`flex flex-1 flex-col`, props.contentClass)">
              <slot />
            </div>
          </Motion>
        </FocusScope>
      </Motion>
    </AnimatePresence>
  </Teleport>
</template>

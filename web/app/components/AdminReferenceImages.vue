<script setup lang="ts">
import { Image as ImageIcon } from '@lucide/vue'
import type { ReferenceImage } from '~/types/reference'

const props = defineProps<{ images: ReferenceImage[]; title: string; editing?: boolean }>()
const active = defineModel<number>({ default: 0 })
const current = computed(() => props.images[active.value])
const failed = ref(false)
watch(() => current.value?.url, () => { failed.value = false })

function previewUrl(url?: string | null) {
  return url && /^(https?:\/\/|\/(?!\/))/i.test(url) ? url : undefined
}
</script>

<template>
  <div class="reference-visual">
    <figure class="reference-frame">
      <img v-if="current && previewUrl(current.url) && !failed" :src="current.url"
           :alt="current.alt || title + ' ' + referenceImageLabel(current)" referrerpolicy="no-referrer" @error="failed = true">
      <div v-else class="grid justify-items-center gap-3 text-sm text-muted-foreground">
        <ImageIcon class="size-8" aria-hidden="true" />
        {{ editing && !current?.url ? '在「参考图片」中填写图片地址' : '暂无可用预览' }}
      </div>
    </figure>
    <p v-if="current" class="flex flex-wrap justify-between gap-1 text-sm text-muted-foreground" aria-live="polite">
      <span>{{ active === 0 ? '封面' : '图片 ' + (active + 1) }} · {{ referenceImageLabel(current) }}</span>
      <span v-if="current.width && current.height">{{ current.width }} × {{ current.height }}</span>
    </p>
    <div v-if="images.length > 1" class="reference-views" role="group" aria-label="切换参考图片">
      <button v-for="(image, index) in images" :key="index" type="button" :aria-pressed="index === active"
              :aria-label="'图片 ' + (index + 1) + ' ' + referenceImageLabel(image)" @click="active = index">
        <img v-if="previewUrl(image.thumbnailUrl || image.url)" :src="image.thumbnailUrl || image.url"
             alt="" loading="lazy" referrerpolicy="no-referrer">
        <ImageIcon v-else class="size-6" aria-hidden="true" />
        {{ image.variant === 'depth' ? '深度图' : image.view ? referenceViewNames[image.view] : index === 0 ? '封面' : '图片 ' + (index + 1) }}
      </button>
    </div>
  </div>
</template>

<style scoped>
.reference-visual { display: grid; gap: .8rem; min-width: 0; }
.reference-frame {
  display: grid;
  place-items: center;
  grid-template: minmax(0, 1fr) / minmax(0, 1fr);
  aspect-ratio: 1;
  width: 100%;
  max-height: 52dvh;
  border-radius: 12px;
  background: var(--muted);
  overflow: hidden;
}
.reference-frame img { width: 100%; height: 100%; min-height: 0; object-fit: contain; }
.reference-views {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(min(100%, 7.4rem), 1fr));
  gap: .5rem;
  padding: .12rem;
  max-height: 10rem;
  overflow: auto;
}
.reference-views button {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: .5rem;
  padding: .35rem;
  border: 1px solid var(--border);
  border-radius: .6rem;
  font-size: .85rem;
}
.reference-views button:is(:hover, [aria-pressed=true]) { color: var(--primary); border-color: currentColor; }
.reference-views button[aria-pressed=true] { background: color-mix(in srgb, var(--primary) 6%, transparent); }
.reference-views img { width: 2.6rem; height: 2.6rem; object-fit: contain; border-radius: .35rem; background: var(--muted); }
@media (width < 810px) {
  .reference-frame { aspect-ratio: 16 / 9; max-height: 28dvh; }
}
</style>

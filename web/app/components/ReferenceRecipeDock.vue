<script setup lang="ts">
/** 参考图库底部悬浮角色配方栏，展示已选人像/服装/姿势槽位并支持跳转合成台。 */
import { Layers3, PersonStanding, Shirt, UserRound } from '@lucide/vue'

const { slots } = useReferenceRecipe()
const route = useRoute()
const adminStudio = computed(() => route.query.studio === 'admin')
const entries = [
  { key: 'portrait', label: '人像', icon: UserRound },
  { key: 'costume', label: '服装', icon: Shirt },
  { key: 'pose', label: '姿势', icon: PersonStanding },
] as const
</script>

<template>
  <div class="reference-dock">
    <UiCard class="reference-dock-surface" role="group" :aria-label="referenceStudioLink.label + '素材选择'">
      <div class="reference-dock-slots">
        <UiButton v-for="entry in entries" :key="entry.key"
                  :to="{ path: '/references/' + entry.key, query: adminStudio ? { studio: 'admin' } : undefined }" size="sm"
                  variant="ghost" class="reference-filter-choice" :data-selected="Boolean(slots[entry.key])"
                  :aria-label="entry.label + (slots[entry.key] ? '已选' : '未选')">
          <img v-if="slots[entry.key]" :src="slots[entry.key]?.imageUrl" alt="" referrerpolicy="no-referrer">
          <component :is="entry.icon" v-else aria-hidden="true" />
          {{ entry.label }}
        </UiButton>
      </div>
      <div class="reference-nav-actions">
        <UiButton :to="adminStudio ? '/admin/studio' : referenceStudioLink.to" size="sm">
          <Layers3 aria-hidden="true" /> {{ adminStudio ? '返回后台合成台' : referenceStudioLink.label }}
        </UiButton>
      </div>
    </UiCard>
  </div>
</template>

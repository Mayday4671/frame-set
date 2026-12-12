<script setup lang="ts">
const props = defineProps<{ days: { date: string; count: number }[] }>()
const gradient = useId()
const active = ref<number>()
const peak = computed(() => Math.max(0, ...props.days.map(day => day.count)))
const interval = computed(() => Math.max(1, Math.ceil(peak.value / 4)))
const points = computed(() => props.days.map(({ date, count }, index) => ({
  date,
  label: date.slice(5).replace('-', '/'),
  count,
  x: props.days.length > 1 ? 100 * index / (props.days.length - 1) : 50,
  y: 100 - count / interval.value * 25,
})))
const selected = computed(() => {
  const index = active.value ?? points.value.findIndex(point => point.count === peak.value)
  return points.value[index]
})
const ticks = computed(() => {
  const count = Math.min(8, points.value.length)
  return Array.from({ length: count }, (_, i) =>
    points.value[Math.round(i * (points.value.length - 1) / Math.max(1, count - 1))]!)
})
// Keep both control points within each data interval so the curve never overshoots a real count.
const line = computed(() => points.value.map(({ x, y }, i) => {
  const previous = points.value[i - 1]
  if (!previous) return `M${x},${y}`
  const dx = (x - previous.x) * .39
  return `C${previous.x + dx},${previous.y} ${x - dx},${y} ${x},${y}`
}).join(' '))
watch(() => props.days, () => { active.value = undefined })
</script>

<template>
  <div class="trend-chart">
    <div v-for="i in 5" :key="i" class="grid-line" :style="{ top: (i - 1) * 25 + '%' }" aria-hidden="true">
      <span>{{ (5 - i) * interval }}</span>
    </div>
    <svg v-if="points.length > 1" viewBox="0 0 100 100" preserveAspectRatio="none" aria-hidden="true">
      <defs>
        <linearGradient :id="gradient" x1="0" y1="0" x2="0" y2="1">
          <stop stop-color="currentColor" stop-opacity=".18" />
          <stop offset="100%" stop-color="currentColor" stop-opacity=".01" />
        </linearGradient>
      </defs>
      <path :d="line + ' L100 100 H0 Z'" :fill="`url(#${gradient})`" />
      <path :d="line" stroke="currentColor" stroke-width="2.6" vector-effect="non-scaling-stroke" fill="none" />
    </svg>
    <span v-for="tick in ticks" :key="tick.date" aria-hidden="true" class="tick" :style="{ left: tick.x + '%' }">{{ tick.label }}</span>
    <div v-if="selected" class="marker" aria-hidden="true" :style="{ left: selected.x + '%', top: selected.y + '%' }">
      <div class="tip" :class="{ 'tip-right': selected.x < 50 }">{{ selected.label }} <strong>{{ selected.count }} 条</strong></div>
    </div>
    <ul aria-label="每日收录量" @pointerleave="active = undefined" @focusout="active = undefined">
      <li v-for="(point, i) in points" :key="point.date" tabindex="0"
          :style="{ left: point.x + '%', width: 100 / Math.max(1, points.length - 1) + '%' }"
          @pointerenter="active = i" @focus="active = i">
        <span class="sr-only">{{ point.date }}，{{ point.count }} 条</span>
      </li>
    </ul>
  </div>
</template>

<style scoped>
.trend-chart {
  position: relative;
  flex: 1;
  min-height: 125px;
  margin: 2.9em 1.6em 2.25em 3.1em;
  color: var(--muted-foreground);
  font-size: var(--admin-small);
}
.grid-line { position: absolute; inset-inline: 0; border-top: 1px dashed var(--border); }
.grid-line span { position: absolute; right: calc(100% + 1em); translate: 0 -50%; }
.tick { position: absolute; top: calc(100% + .85em); translate: -50% 0; }
svg { position: absolute; inset: 0; width: 100%; height: 100%; color: var(--primary); }
.marker { position: absolute; bottom: 0; border-inline-start: 1px dashed var(--primary); }
.marker::before {
  content: "";
  position: absolute;
  width: .92em;
  height: .92em;
  background: var(--primary);
  border: 2px solid var(--card);
  border-radius: 50%;
  box-shadow: 0 0 0 .32em color-mix(in srgb, var(--primary) 12%, transparent);
  translate: -55% -50%;
}
.tip { position: absolute; right: 1.15em; top: -1.7em; padding: .48em .86em; border-radius: 7px; color: white; background: #202735; white-space: nowrap; }
.tip strong { margin-left: .6em; }
.tip-right { right: auto; left: 1.15em; }
ul { position: absolute; inset: 0; overflow: clip; }
li { position: absolute; top: 0; bottom: 0; translate: -50% 0; outline-offset: -2px; }
@media (max-width: 600px) { .tick:nth-of-type(even) { display: none; } }
</style>

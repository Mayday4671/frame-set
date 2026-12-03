<!-- Adapted from https://inspira-ui.com/r/flickering-grid.json. See LICENSE. -->
<script lang="ts" setup>
import { cn } from "@inspira-ui/plugins";
import { usePreferredReducedMotion } from "@vueuse/core";
import { computed, onBeforeUnmount, onMounted, ref, toRefs, watch } from "vue";

interface FlickeringGridProps {
  squareSize?: number;
  gridGap?: number;
  flickerChance?: number;
  color?: string;
  width?: number;
  height?: number;
  class?: string;
  maxOpacity?: number;
  density?: number;
  gridLineOpacity?: number;
}

const props = withDefaults(defineProps<FlickeringGridProps>(), {
  squareSize: 4,
  gridGap: 6,
  flickerChance: 0.3,
  color: "#000000",
  maxOpacity: 0.3,
  density: 1,
  gridLineOpacity: 0,
});

const { squareSize, gridGap, flickerChance, color, maxOpacity, width, height } = toRefs(props);

const containerRef = ref<HTMLDivElement>();
const canvasRef = ref<HTMLCanvasElement>();
const context = ref<CanvasRenderingContext2D>();

const isInView = ref(false);
const reducedMotion = usePreferredReducedMotion();

const computedColor = computed(() => {
  if (!context.value) return "rgba(255, 0, 0,";

  const hex = color.value.replace(/^#/, "");
  const bigint = Number.parseInt(hex, 16);
  const r = (bigint >> 16) & 255;
  const g = (bigint >> 8) & 255;
  const b = bigint & 255;
  return `rgba(${r}, ${g}, ${b},`;
});

function setupCanvas(
  canvas: HTMLCanvasElement,
  width: number,
  height: number,
): {
  cols: number;
  rows: number;
  squares: Float32Array;
  dpr: number;
} {
  const dpr = Math.min(window.devicePixelRatio || 1, 2);
  canvas.width = width * dpr;
  canvas.height = height * dpr;
  canvas.style.width = `${width}px`;
  canvas.style.height = `${height}px`;

  const cols = Math.ceil(width / (squareSize.value + gridGap.value));
  const rows = Math.ceil(height / (squareSize.value + gridGap.value));

  const squares = new Float32Array(cols * rows);
  for (let i = 0; i < squares.length; i++) {
    squares[i] = randomOpacity();
  }
  return { cols, rows, squares, dpr };
}

function randomOpacity() {
  return Math.random() < props.density ? Math.random() * maxOpacity.value : 0;
}

function updateSquares(squares: Float32Array, deltaTime: number) {
  for (let i = 0; i < squares.length; i++) {
    if (Math.random() < flickerChance.value * deltaTime) {
      squares[i] = randomOpacity();
    }
  }
}

function drawGrid(
  ctx: CanvasRenderingContext2D,
  width: number,
  height: number,
  cols: number,
  rows: number,
  squares: Float32Array,
  dpr: number,
) {
  ctx.clearRect(0, 0, width, height);
  const step = (squareSize.value + gridGap.value) * dpr;
  if (props.gridLineOpacity > 0) {
    ctx.strokeStyle = `${computedColor.value}${props.gridLineOpacity})`;
    ctx.lineWidth = dpr;
    ctx.beginPath();
    for (let x = step; x < width; x += step) {
      ctx.moveTo(x, 0);
      ctx.lineTo(x, height);
    }
    for (let y = step; y < height; y += step) {
      ctx.moveTo(0, y);
      ctx.lineTo(width, y);
    }
    ctx.stroke();
  }
  for (let i = 0; i < cols; i++) {
    for (let j = 0; j < rows; j++) {
      const opacity = squares[i * rows + j] ?? 0;
      if (!opacity) continue;
      ctx.fillStyle = `${computedColor.value}${opacity})`;
      ctx.fillRect(
        i * step,
        j * step,
        squareSize.value * dpr,
        squareSize.value * dpr,
      );
    }
  }
}

const gridParams = ref<ReturnType<typeof setupCanvas>>();

function updateCanvasSize() {
  const newWidth = width.value || containerRef.value!.clientWidth;
  const newHeight = height.value || containerRef.value!.clientHeight;

  gridParams.value = setupCanvas(canvasRef.value!, newWidth, newHeight);
  renderGrid();
}

let animationFrameId: number | undefined;
let resizeObserver: ResizeObserver | undefined;
let intersectionObserver: IntersectionObserver | undefined;
let lastTime = 0;

function renderGrid() {
  if (!context.value || !canvasRef.value || !gridParams.value) return;
  drawGrid(
    context.value!,
    canvasRef.value!.width,
    canvasRef.value!.height,
    gridParams.value!.cols,
    gridParams.value!.rows,
    gridParams.value!.squares,
    gridParams.value!.dpr,
  );
}

function animate(time: number) {
  animationFrameId = undefined;
  if (!isInView.value || reducedMotion.value === 'reduce') return;
  if (!lastTime) lastTime = time;
  const elapsed = time - lastTime;
  if (elapsed >= 100 && gridParams.value) {
    updateSquares(gridParams.value.squares, elapsed / 1000);
    renderGrid();
    lastTime = time;
  }
  animationFrameId = requestAnimationFrame(animate);
}

function syncAnimation() {
  if (animationFrameId !== undefined) cancelAnimationFrame(animationFrameId);
  animationFrameId = undefined;
  lastTime = 0;
  if (isInView.value && reducedMotion.value !== 'reduce') {
    animationFrameId = requestAnimationFrame(animate);
  }
}

watch(computedColor, renderGrid);
watch(reducedMotion, syncAnimation);

onMounted(() => {
  if (!canvasRef.value || !containerRef.value) return;
  context.value = canvasRef.value.getContext("2d")!;
  if (!context.value) return;

  updateCanvasSize();

  resizeObserver = new ResizeObserver(() => {
    updateCanvasSize();
  });
  intersectionObserver = new IntersectionObserver(
    ([entry]) => {
      isInView.value = entry?.isIntersecting ?? false;
      syncAnimation();
    },
    { threshold: 0 },
  );

  resizeObserver.observe(containerRef.value);
  intersectionObserver.observe(canvasRef.value);
});

onBeforeUnmount(() => {
  if (animationFrameId) {
    cancelAnimationFrame(animationFrameId);
  }
  resizeObserver?.disconnect();
  intersectionObserver?.disconnect();
});
</script>

<template>
  <div
    ref="containerRef"
    :class="cn(`h-full w-full`, props.class)"
  >
    <canvas
      ref="canvasRef"
      class="pointer-events-none"
    />
  </div>
</template>

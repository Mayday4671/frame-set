<script setup lang="ts">
import { Bookmark, Heart, ArrowUpRight } from 'lucide-vue-next'
defineProps<{item:any;saved:boolean}>()
const emit=defineEmits<{save:[id:string]}>()
</script>
<template>
 <article class="gallery-card">
  <div class="gallery-art"><NuxtLink :to="'/p/'+item.id"><img :src="item.img" :width="item.width" :height="item.height" :alt="item.title" loading="lazy"/></NuxtLink><span class="placeholder-tag">示例素材</span><div class="corner-actions"><button class="corner-button" :class="{saved}" :aria-label="saved?'取消收藏':'收藏'" @click="emit('save',item.id)"><Bookmark :fill="saved?'currentColor':'none'"/></button><NuxtLink class="corner-button" :to="'/p/'+item.id" aria-label="打开详情"><ArrowUpRight/></NuxtLink></div></div>
  <div class="card-info"><NuxtLink class="card-content" :to="'/p/'+item.id"><h3 class="card-title">{{item.title}}</h3><div class="card-meta">{{item.model}} <span class="meta-dot"/> {{item.category}}</div></NuxtLink><span class="card-count"><Heart/>{{item.likes}}</span></div>
 </article>
</template>

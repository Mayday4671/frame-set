<script setup lang="ts">
import { Aperture, Bookmark, Compass, Images, Info, UserRound } from '@lucide/vue'
import { NuxtLink } from '#components'

const route = useRoute()
const { user } = useUserAuth()
const { show: showAccount } = useAccountDialog()
const { problem, busy, sync } = useFavorites()
onMounted(sync)
const navigation = [
  { label: '发现作品', to: '/', icon: Compass },
  { label: '探索图库', to: '/explore', icon: Images },
  { label: '我的收藏', to: '/favorites', icon: Bookmark },
  { label: '关于', to: '/about', icon: Info },
]

const galleryPage = computed(() => isFilterableGalleryPath(route.path))
</script>

<template>
  <div class="app-shell">
    <a class="skip-link" href="#main-content">跳转至内容</a>
    <aside class="site-sidebar">
      <NuxtLink to="/" class="brand">
        <span class="brand-mark"><Aperture :size="19" aria-hidden="true" /></span>
        <span>帧集 <small>FRAME SET</small></span>
      </NuxtLink>
      <nav aria-label="主导航" class="site-nav">
        <InspiraRippleButton v-for="entry in navigation" :key="entry.to" :as="NuxtLink" :to="entry.to" class="nav-link"
                             ripple-color="#9389f6" unstyled>
          <component :is="entry.icon" :size="17" aria-hidden="true" />
          {{ entry.label }}
          <InspiraGlowBorder class="nav-link-glow" :border-radius="8" :border-width="1.5" :duration="2.6" randomize />
        </InspiraRippleButton>
      </nav>
      <footer class="site-account">
        <UiButton v-if="user" type="button" variant="outline" class="h-11 w-full min-w-0 justify-start bg-card px-2"
                  aria-label="我的账号" aria-haspopup="dialog" @click="showAccount()">
          <AccountAvatar :name="user.displayName" :src="user.avatarUrl" class="size-8 shrink-0" />
          <span class="truncate">{{ user.displayName }}</span>
        </UiButton>
        <UiButton v-else type="button" variant="outline" class="w-full justify-start bg-card" aria-haspopup="dialog" @click="showAccount()">
          <UserRound aria-hidden="true" /> 登录 / 注册
        </UiButton>
      </footer>
    </aside>
    <div class="site-body">
      <header v-if="!galleryPage" class="site-header">
        <NuxtLink to="/" class="mobile-brand" aria-label="帧集首页">
          <Aperture :size="22" aria-hidden="true" />
        </NuxtLink>
        <GallerySearch />
      </header>
      <main id="main-content" class="site-content" :class="{ 'site-content-gallery': galleryPage }" tabindex="-1">
        <div v-if="problem && route.path !== '/favorites'" class="inline-status" role="alert">
          {{ problem }} <UiButton type="button" variant="outline" size="sm" :disabled="busy" @click="sync()">刷新收藏</UiButton>
        </div>
        <slot />
      </main>
    </div>
    <nav class="mobile-nav" aria-label="主导航">
      <NuxtLink v-for="entry in navigation" :key="entry.to" :to="entry.to">
        <component :is="entry.icon" :size="20" aria-hidden="true" />
        {{ entry.label }}
      </NuxtLink>
    </nav>
    <ClientOnly>
      <UserAccountDialog />
      <GalleryDetailDialog />
    </ClientOnly>
  </div>
</template>
